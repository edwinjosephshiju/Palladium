package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.adblock.UbolFilterEngine
import com.example.data.cache.PageCacheManager
import com.example.data.prefs.ALL_UBOL_RULESETS
import com.example.ui.webview.AppWebView
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AniSugeCoreTest {

    @Test
    fun `ubol blocks verified trackers and allows anisuge home`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = UbolFilterEngine(context)
        engine.reloadRulesets(ALL_UBOL_RULESETS.associate { it.id to true })

        assertTrue(engine.shouldBlockRequest("https://nekostream.site/ad.js", "anisuge.tv", false, "script"))
        assertTrue(engine.shouldBlockRequest("https://statlytic.net/collect", "anisuge.tv", false, "xmlhttprequest"))
        assertTrue(engine.shouldBlockRequest("https://static.cloudflareinsights.com/beacon.min.js", "anisuge.tv", false, "script"))
        assertTrue(engine.shouldBlockRequest("https://platform-api.sharethis.com/js/sharethis.js", "anisuge.tv", false, "script"))
        assertTrue(engine.shouldBlockPopupOrRedirect("https://popads.net/pop.html"))

        assertFalse(engine.shouldBlockRequest("https://anisuge.tv/home", "anisuge.tv", true, "main_frame"))
        assertFalse(engine.shouldBlockRequest("https://accounts.google.com/o/oauth2/v2/auth", "anisuge.tv", true, "main_frame"))
        assertFalse(engine.shouldBlockRequest("https://challenges.cloudflare.com/turnstile/v0/api.js", "anisuge.tv", false, "script"))
        assertTrue(engine.isInAppAuthHost("https://accounts.google.com/signin"))
        assertTrue(engine.isFirstPartyHost("https://anisuge.tv/watch/solo-leveling"))

        val webView = AppWebView(context)
        assertTrue("WebView must be focusable in touch mode for IME keyboard", webView.isFocusableInTouchMode)
        assertTrue("WebView must be focusable", webView.isFocusable)
    }

    @Test
    fun `page cache skips fake preload shell and persists real per-app snapshots`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = PageCacheManager(context, OkHttpClient())
        cache.clearAll()

        assertTrue(cache.getCachedSnapshotForApp("github", "https://github.com") == null)
        assertTrue(cache.getCacheStats().snapshotCount == 0)

        val fakeLiveHtml = "<!DOCTYPE html><html><head><title>GitHub</title></head><body>" +
            "<div id=\"repos\">" + "x".repeat(700) + "</div></body></html>"
        cache.saveSnapshotForApp("github", "https://github.com", fakeLiveHtml)

        val saved = cache.getCachedSnapshotForApp("github", "https://github.com")
        assertTrue(saved != null && saved.html.contains("id=\"repos\"") && !saved.isStale)
        assertTrue(cache.getCacheStats().snapshotCount == 1)
        assertTrue(cache.isCacheableStaticAsset("https://github.com/assets/app.css", "github.com"))
        assertFalse(cache.isCacheableStaticAsset("https://accounts.google.com/style.css", "accounts.google.com"))

        cache.removeAppCache("github")
        assertTrue(cache.getCachedSnapshotForApp("github", "https://github.com") == null)
        cache.clearAll()
    }

    @Test
    fun `ubol dashboard config enforces modes trusted sites and custom rules`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = UbolFilterEngine(context)
        engine.reloadRulesets(ALL_UBOL_RULESETS.associate { it.id to true })

        engine.applyDashboardConfig(
            mode = com.example.data.prefs.UbolFilteringMode.COMPLETE,
            trusted = setOf("trustedsite.example"),
            customRulesText = "||custom-tracker.example^\n##.my-custom-ad"
        )
        assertTrue(engine.shouldBlockRequest("https://custom-tracker.example/x.js", "news.example", false))
        assertFalse(engine.shouldBlockRequest("https://custom-tracker.example/x.js", "trustedsite.example", false))
        assertTrue(engine.getCosmeticCss().contains(".my-custom-ad"))

        engine.applyDashboardConfig(
            mode = com.example.data.prefs.UbolFilteringMode.BASIC,
            trusted = emptySet(),
            customRulesText = "##.my-custom-ad"
        )
        assertTrue(engine.getCosmeticCss().isEmpty())

        engine.applyDashboardConfig(
            mode = com.example.data.prefs.UbolFilteringMode.NO_FILTERING,
            trusted = emptySet(),
            customRulesText = "||custom-tracker.example^"
        )
        assertFalse(engine.shouldBlockRequest("https://custom-tracker.example/x.js", "news.example", false))
    }

    @Test
    fun `palladium normalizes urls and supports dynamic active host`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertTrue(context.getString(R.string.app_name) == "Palladium")

        assertTrue(com.example.data.model.normalizeWebAppUrl("github.com") == "https://github.com")
        assertTrue(com.example.data.model.normalizeWebAppUrl("https://youtube.com/feed") == "https://youtube.com/feed")
        assertTrue(com.example.data.model.normalizeWebAppUrl("not a url") == null)

        val engine = UbolFilterEngine(context)
        engine.activeAppHost = "github.com"
        assertTrue(engine.isFirstPartyHost("https://github.com/figma/sds"))
        assertTrue(engine.isInAppAuthHost("https://myaccount.google.com/"))
    }

    @Test
    fun `web apps launch as distinct document tasks with isolated hosts`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appA = com.example.data.model.WebAppEntry(
            id = "github",
            name = "GitHub",
            url = "https://github.com",
            accentHex = 0xFF7B93C4L
        )
        val appB = com.example.data.model.WebAppEntry(
            id = "youtube",
            name = "YouTube",
            url = "https://youtube.com",
            accentHex = 0xFFE57373L
        )

        val intentA = WebAppActivity.createLaunchIntent(context, appA)
        val intentB = WebAppActivity.createLaunchIntent(context, appB)

        assertTrue(intentA.component?.className == WebAppActivity::class.java.name)
        assertTrue(intentB.component?.className == WebAppActivity::class.java.name)
        assertTrue((intentA.flags and android.content.Intent.FLAG_ACTIVITY_NEW_DOCUMENT) != 0)
        assertTrue((intentB.flags and android.content.Intent.FLAG_ACTIVITY_NEW_DOCUMENT) != 0)
        assertTrue(intentA.data.toString() == "palladium://webapp/github")
        assertTrue(intentB.data.toString() == "palladium://webapp/youtube")
        assertFalse(intentA.data == intentB.data)

        val parsedA = WebAppActivity.parseEntryFromIntent(intentA)
        assertTrue(parsedA?.id == "github" && parsedA.name == "GitHub" && parsedA.url == "https://github.com")

        // Reject non-http(s) schemes from external intents
        val badIntent = android.content.Intent(context, WebAppActivity::class.java).apply {
            putExtra(com.example.util.ShortcutHelper.EXTRA_SHORTCUT_URL, "javascript:alert(1)")
        }
        assertTrue(WebAppActivity.parseEntryFromIntent(badIntent) == null)

        // Concurrent host isolation without relying on global activeAppHost
        val engine = UbolFilterEngine(context)
        engine.activeAppHost = "github.com"
        assertTrue(engine.isFirstPartyHost("https://m.youtube.com/watch?v=1", "youtube.com"))
        assertFalse(engine.isFirstPartyHost("https://m.youtube.com/watch?v=1", "github.com"))
        assertTrue(engine.isFirstPartyHost("https://github.com/explore", "github.com"))
    }
}
