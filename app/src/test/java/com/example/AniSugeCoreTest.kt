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
    fun `page cache serves preload shell then saves and clears snapshot`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = PageCacheManager(context, OkHttpClient())
        cache.clearAll()

        val (initialHtml, isFromSnapshot) = cache.getInitialHomeHtml()
        assertFalse(isFromSnapshot)
        assertTrue(initialHtml.contains("Ani<span>Suge</span>"))

        val fakeLiveHtml = "<!DOCTYPE html><html><head><title>AniSuge</title></head><body>" +
            "<div id=\"recent\">" + "x".repeat(400) + "</div></body></html>"
        cache.saveHomeSnapshot("https://anisuge.tv/home", fakeLiveHtml)

        val (savedHtml, nowFromSnapshot) = cache.getInitialHomeHtml()
        assertTrue(nowFromSnapshot)
        assertTrue(savedHtml.contains("id=\"recent\""))

        cache.clearAll()
        val (_, afterClear) = cache.getInitialHomeHtml()
        assertFalse(afterClear)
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
}
