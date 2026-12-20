package com.example

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.data.model.WebAppEntry
import com.example.data.prefs.AppSettingsState
import com.example.data.prefs.GoogleAccountState
import com.example.ui.launcher.AddOrEditWebAppSheet
import com.example.ui.launcher.GoogleAccountSheet
import com.example.ui.launcher.PalladiumLauncherScreen
import com.example.ui.launcher.WebAppOptionsSheet
import com.example.ui.overlay.ShieldsDrawerSheet
import com.example.ui.overlay.UbolDashboardDialog
import com.example.ui.theme.AniSugeTheme
import com.example.util.ShortcutHelper
import kotlinx.coroutines.launch

/**
 * Dedicated Palladium Launcher activity.
 * Launches each web app into its own independent [WebAppActivity] document task
 * so multiple apps remain alive side-by-side in Android Recents.
 */
class MainActivity : ComponentActivity() {

    companion object {
        private const val GOOGLE_SIGN_IN_URL =
            "https://accounts.google.com/ServiceLogin?continue=https://myaccount.google.com/"
        private const val GOOGLE_ACCOUNT_URL = "https://myaccount.google.com/"
        private const val UBOL_GITHUB_URL = "https://github.com/uBlockOrigin/uBOL-home"
    }

    private lateinit var container: AppContainer

    private var settingsState by mutableStateOf(AppSettingsState())
    private var isShieldsOpen by mutableStateOf(false)
    private var isUbolDashboardOpen by mutableStateOf(false)
    private var isAccountSheetOpen by mutableStateOf(false)
    private var isAddEditSheetOpen by mutableStateOf(false)
    private var editingApp by mutableStateOf<WebAppEntry?>(null)
    private var optionsTargetApp by mutableStateOf<WebAppEntry?>(null)
    private var shieldsStatusMessage by mutableStateOf<String?>(null)
    private var cacheStatsLabel by mutableStateOf("Empty")

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        container = (application as AniSugeApplication).container

        val insetsController = WindowInsetsControllerCompat(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = false
        insetsController.isAppearanceLightNavigationBars = false

        observeSettings()
        setupBackChain()

        setContent {
            AniSugeTheme {
                val webApps by container.webAppStore.webAppsFlow
                    .collectAsStateWithLifecycle(initialValue = emptyList())
                val favicons by container.faviconFetcher.iconsMap
                    .collectAsStateWithLifecycle()
                val account by container.accountStore.accountFlow
                    .collectAsStateWithLifecycle(initialValue = GoogleAccountState())
                val googleDp by container.accountStore.avatarBitmap
                    .collectAsStateWithLifecycle()
                val blockedCount by container.filterEngine.blockedCount
                    .collectAsStateWithLifecycle()
                val loadedRules by container.filterEngine.loadedRuleCount
                    .collectAsStateWithLifecycle()
                val isUpdating by container.rulesetUpdater.isUpdating
                    .collectAsStateWithLifecycle()
                val updaterStatus by container.rulesetUpdater.lastStatus
                    .collectAsStateWithLifecycle()

                LaunchedEffect(webApps) {
                    container.faviconFetcher.loadCachedIcons(webApps.map { it.id })
                    webApps.forEach { app ->
                        launch {
                            container.faviconFetcher.fetchFaviconIfMissing(app.id, app.url)
                        }
                    }
                }

                LaunchedEffect(isShieldsOpen, isUbolDashboardOpen) {
                    if (isShieldsOpen || isUbolDashboardOpen) {
                        cacheStatsLabel = container.pageCacheManager.getCacheStats().formatHumanReadable()
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    PalladiumLauncherScreen(
                        webApps = webApps,
                        favicons = favicons,
                        googleAvatarBitmap = googleDp,
                        onOpenAccountSheet = { isAccountSheetOpen = true },
                        onOpenSettingsSheet = {
                            shieldsStatusMessage = null
                            isShieldsOpen = true
                        },
                        onLaunchApp = { entry -> launchWebAppTask(entry) },
                        onLongPressApp = { entry -> optionsTargetApp = entry },
                        onAddAppClick = {
                            editingApp = null
                            isAddEditSheetOpen = true
                        }
                    )

                    AddOrEditWebAppSheet(
                        visible = isAddEditSheetOpen,
                        editingEntry = editingApp,
                        onDismiss = {
                            isAddEditSheetOpen = false
                            editingApp = null
                        },
                        onSave = { name, url, accent, pinToHome ->
                            val existing = editingApp
                            isAddEditSheetOpen = false
                            editingApp = null
                            lifecycleScope.launch {
                                if (existing == null) {
                                    val created = container.webAppStore.addWebApp(name, url, accent)
                                    val fetched = container.faviconFetcher.fetchFaviconIfMissing(
                                        created.id,
                                        created.url
                                    )
                                    if (pinToHome) {
                                        pinEntryToHome(created, fetched)
                                    }
                                } else {
                                    val updated = existing.copy(
                                        name = name,
                                        url = url,
                                        accentHex = accent
                                    )
                                    container.webAppStore.updateWebApp(updated)
                                    if (existing.url != url) {
                                        container.pageCacheManager.removeAppCache(existing.id)
                                        container.faviconFetcher.deleteIcon(existing.id)
                                        container.faviconFetcher.fetchFaviconIfMissing(
                                            updated.id,
                                            updated.url
                                        )
                                    }
                                }
                            }
                        }
                    )

                    WebAppOptionsSheet(
                        entry = optionsTargetApp,
                        favicon = optionsTargetApp?.let { favicons[it.id] },
                        onDismiss = { optionsTargetApp = null },
                        onOpen = { entry ->
                            optionsTargetApp = null
                            launchWebAppTask(entry)
                        },
                        onPinToHome = { entry ->
                            optionsTargetApp = null
                            pinEntryToHome(entry, favicons[entry.id])
                        },
                        onEdit = { entry ->
                            optionsTargetApp = null
                            editingApp = entry
                            isAddEditSheetOpen = true
                        },
                        onRemove = { entry ->
                            optionsTargetApp = null
                            lifecycleScope.launch {
                                container.webAppStore.removeWebApp(entry.id)
                                container.faviconFetcher.deleteIcon(entry.id)
                                container.pageCacheManager.removeAppCache(entry.id)
                            }
                        }
                    )

                    GoogleAccountSheet(
                        visible = isAccountSheetOpen,
                        account = account,
                        avatarBitmap = googleDp,
                        onDismiss = { isAccountSheetOpen = false },
                        onSignInWithGoogle = {
                            isAccountSheetOpen = false
                            launchWebAppTask(
                                WebAppEntry(
                                    id = "google_account",
                                    name = "Google Account",
                                    url = GOOGLE_SIGN_IN_URL,
                                    accentHex = 0xFF7B93C4L
                                )
                            )
                        },
                        onSyncAvatar = {
                            isAccountSheetOpen = false
                            launchWebAppTask(
                                WebAppEntry(
                                    id = "google_account",
                                    name = "Google Account",
                                    url = GOOGLE_ACCOUNT_URL,
                                    accentHex = 0xFF7B93C4L
                                )
                            )
                        },
                        onSignOut = {
                            isAccountSheetOpen = false
                            lifecycleScope.launch {
                                container.accountStore.clearAccount()
                                CookieManager.getInstance().removeAllCookies(null)
                                CookieManager.getInstance().flush()
                            }
                        }
                    )

                    ShieldsDrawerSheet(
                        visible = isShieldsOpen,
                        isBrowsingWebApp = false,
                        blockedCount = blockedCount,
                        loadedRuleCount = loadedRules,
                        cacheStatsLabel = cacheStatsLabel,
                        settings = settingsState,
                        statusMessage = shieldsStatusMessage ?: updaterStatus,
                        onDismiss = { isShieldsOpen = false },
                        onReturnToLauncher = { isShieldsOpen = false },
                        onPinCurrentApp = {},
                        onOpenUbolDashboard = {
                            shieldsStatusMessage = null
                            isUbolDashboardOpen = true
                        },
                        onToggleTextLock = { enabled ->
                            lifecycleScope.launch {
                                container.preferences.setTextSelectionLock(enabled)
                            }
                        },
                        onToggleSensorFullscreen = { enabled ->
                            lifecycleScope.launch {
                                container.preferences.setSensorFullscreen(enabled)
                            }
                        },
                        onTogglePip = { enabled ->
                            lifecycleScope.launch {
                                container.preferences.setPipEnabled(enabled)
                            }
                        },
                        onClearPageCache = {
                            lifecycleScope.launch {
                                container.pageCacheManager.clearAll()
                                cacheStatsLabel = "Empty"
                                shieldsStatusMessage = getString(R.string.shields_cache_cleared)
                            }
                        }
                    )

                    UbolDashboardDialog(
                        visible = isUbolDashboardOpen,
                        blockedCount = blockedCount,
                        loadedRuleCount = loadedRules,
                        cacheStatsLabel = cacheStatsLabel,
                        settings = settingsState,
                        isUpdatingFilters = isUpdating,
                        statusMessage = shieldsStatusMessage ?: updaterStatus,
                        onDismiss = { isUbolDashboardOpen = false },
                        onSelectFilteringMode = { mode ->
                            lifecycleScope.launch {
                                container.preferences.setFilteringMode(mode)
                            }
                        },
                        onToggleRuleset = { id, enabled ->
                            lifecycleScope.launch {
                                container.preferences.setRulesetEnabled(id, enabled)
                            }
                        },
                        onUpdateFiltersFromGitHub = {
                            lifecycleScope.launch {
                                val result = container.rulesetUpdater.updateFromGitHub(
                                    settingsState.enabledRulesets
                                )
                                shieldsStatusMessage = result.message
                            }
                        },
                        onAddTrustedHost = { host ->
                            lifecycleScope.launch {
                                container.preferences.addTrustedHost(host)
                            }
                        },
                        onRemoveTrustedHost = { host ->
                            lifecycleScope.launch {
                                container.preferences.removeTrustedHost(host)
                            }
                        },
                        onSaveCustomFilters = { rules ->
                            lifecycleScope.launch {
                                container.preferences.setCustomFilterRules(rules)
                            }
                        },
                        onOpenUpstreamRepo = {
                            runCatching {
                                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(UBOL_GITHUB_URL)))
                            }
                        }
                    )
                }
            }
        }

        handleLegacyShortcutIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLegacyShortcutIntent(intent)
    }

    private fun handleLegacyShortcutIntent(intent: Intent?) {
        val entry = WebAppActivity.parseEntryFromIntent(intent) ?: return
        launchWebAppTask(entry)
    }

    private fun launchWebAppTask(entry: WebAppEntry) {
        startActivity(WebAppActivity.createLaunchIntent(this, entry))
    }

    private fun pinEntryToHome(entry: WebAppEntry, favicon: Bitmap?) {
        val ok = ShortcutHelper.pinWebAppShortcut(this, entry, favicon)
        val msg = getString(if (ok) R.string.shortcut_requested else R.string.shortcut_unsupported)
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun observeSettings() {
        lifecycleScope.launch {
            container.preferences.settingsFlow.collect { updated ->
                val previousRulesets = settingsState.enabledRulesets
                settingsState = updated
                container.filterEngine.applyDashboardConfig(
                    mode = updated.filteringMode,
                    trusted = updated.trustedHosts,
                    customRulesText = updated.customFilterRules
                )
                if (previousRulesets != updated.enabledRulesets) {
                    container.filterEngine.reloadRulesets(updated.enabledRulesets)
                }
            }
        }
    }

    private fun setupBackChain() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    when {
                        isUbolDashboardOpen -> isUbolDashboardOpen = false
                        optionsTargetApp != null -> optionsTargetApp = null
                        isAddEditSheetOpen -> {
                            isAddEditSheetOpen = false
                            editingApp = null
                        }
                        isAccountSheetOpen -> isAccountSheetOpen = false
                        isShieldsOpen -> isShieldsOpen = false
                        else -> {
                            isEnabled = false
                            onBackPressedDispatcher.onBackPressed()
                        }
                    }
                }
            }
        )
    }
}
