package com.example

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Bundle
import android.os.Message
import android.provider.Settings
import android.util.Rational
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.OrientationEventListener
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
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
import com.example.ui.overlay.ExternalLinkDialog
import com.example.ui.overlay.OfflineBanner
import com.example.ui.overlay.ShieldsDrawerSheet
import com.example.ui.overlay.TopProgressBar
import com.example.ui.theme.AniSugeTheme
import com.example.ui.webview.AniSugeJsBridge
import com.example.ui.webview.AniSugeWebViewClient
import com.example.ui.webview.AppShellInjector
import com.example.ui.webview.AppWebView
import com.example.ui.webview.FullscreenWebChromeClient
import com.example.util.ShortcutHelper
import kotlinx.coroutines.launch
import kotlin.math.sqrt

class MainActivity : ComponentActivity() {

    companion object {
        private const val SHAKE_G_THRESHOLD = 2.45f
        private const val SHAKE_COOLDOWN_MS = 1200L
        private const val SENSOR_ANTI_SNAPBACK_MS = 4500L
        private const val GOOGLE_SIGN_IN_URL = "https://accounts.google.com/ServiceLogin?continue=https://myaccount.google.com/"
        private const val GOOGLE_ACCOUNT_URL = "https://myaccount.google.com/"
    }

    private lateinit var container: AppContainer
    private lateinit var webHostContainer: FrameLayout
    private lateinit var popupContainer: LinearLayout
    private lateinit var popupTitleView: TextView
    private lateinit var popupWebHost: FrameLayout
    private lateinit var fullscreenContainer: FrameLayout
    private var liveWebView: AppWebView? = null
    private var cachedWebView: AppWebView? = null
    private var popupWebView: AppWebView? = null
    private var fullscreenChromeClient: FullscreenWebChromeClient? = null

    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null
    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val cb = pendingFileCallback
        pendingFileCallback = null
        cb?.onReceiveValue(if (uri != null) arrayOf(uri) else emptyArray())
    }

    private var activeWebApp by mutableStateOf<WebAppEntry?>(null)
    private var launchedFromExternalShortcut by mutableStateOf(false)
    private var settingsState by mutableStateOf(AppSettingsState())
    private var loadProgress by mutableStateOf(10)
    private var isLiveLoading by mutableStateOf(false)
    private var isCrossfadeDone by mutableStateOf(false)
    private var isOfflineFallback by mutableStateOf(false)
    private var isShieldsOpen by mutableStateOf(false)
    private var isAccountSheetOpen by mutableStateOf(false)
    private var isAddEditSheetOpen by mutableStateOf(false)
    private var editingApp by mutableStateOf<WebAppEntry?>(null)
    private var optionsTargetApp by mutableStateOf<WebAppEntry?>(null)
    private var pendingExternalUrl by mutableStateOf<String?>(null)
    private var shieldsStatusMessage by mutableStateOf<String?>(null)
    private var currentLiveUrl by mutableStateOf("")

    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null
    private var lastShakeTimestampMs: Long = 0L
    private var orientationListener: OrientationEventListener? = null

    private val shakeListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            val e = event ?: return
            if (fullscreenChromeClient?.isInFullscreen == true) return
            val gx = e.values[0] / SensorManager.GRAVITY_EARTH
            val gy = e.values[1] / SensorManager.GRAVITY_EARTH
            val gz = e.values[2] / SensorManager.GRAVITY_EARTH
            val gForce = sqrt((gx * gx + gy * gy + gz * gz).toDouble()).toFloat()
            if (gForce > SHAKE_G_THRESHOLD) {
                val now = System.currentTimeMillis()
                if (now - lastShakeTimestampMs > SHAKE_COOLDOWN_MS) {
                    lastShakeTimestampMs = now
                    openShieldsDrawer()
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        container = (application as AniSugeApplication).container

        val insetsController = WindowInsetsControllerCompat(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = false
        insetsController.isAppearanceLightNavigationBars = false

        buildShellLayout()
        observeSettings()
        setupGestureAndOrientationSensors()
        setupBackChain()

        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val shortcutUrl = intent?.getStringExtra(ShortcutHelper.EXTRA_SHORTCUT_URL)
        if (!shortcutUrl.isNullOrBlank()) {
            val id = intent.getStringExtra(ShortcutHelper.EXTRA_SHORTCUT_ID) ?: "shortcut_${shortcutUrl.hashCode()}"
            val name = intent.getStringExtra(ShortcutHelper.EXTRA_SHORTCUT_NAME) ?: "Web App"
            launchedFromExternalShortcut = true
            launchWebApp(WebAppEntry(id = id, name = name, url = shortcutUrl))
        }
    }

    private fun buildShellLayout() {
        val root = FrameLayout(this).apply {
            setBackgroundColor(0xFF121215.toInt())
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        webHostContainer = FrameLayout(this).apply {
            setBackgroundColor(0xFF121215.toInt())
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        ViewCompat.setOnApplyWindowInsetsListener(webHostContainer) { view, windowInsets ->
            val bars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            windowInsets
        }

        popupContainer = buildPopupContainer()

        fullscreenContainer = FrameLayout(this).apply {
            setBackgroundColor(0xFF000000.toInt())
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val composeOverlay = ComposeView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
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

                    val isBrowsing = activeWebApp != null

                    Box(modifier = Modifier.fillMaxSize()) {
                        // Palladium Dark Figma SDS Launcher (visible when not browsing a web app)
                        AnimatedVisibility(
                            visible = !isBrowsing,
                            enter = fadeIn(tween(180)),
                            exit = fadeOut(tween(160))
                        ) {
                            PalladiumLauncherScreen(
                                webApps = webApps,
                                favicons = favicons,
                                googleAvatarBitmap = googleDp,
                                onOpenAccountSheet = { isAccountSheetOpen = true },
                                onOpenSettingsSheet = {
                                    shieldsStatusMessage = null
                                    isShieldsOpen = true
                                },
                                onLaunchApp = { entry ->
                                    launchedFromExternalShortcut = false
                                    launchWebApp(entry)
                                },
                                onLongPressApp = { entry -> optionsTargetApp = entry },
                                onAddAppClick = {
                                    editingApp = null
                                    isAddEditSheetOpen = true
                                }
                            )
                        }

                        if (isBrowsing) {
                            TopProgressBar(
                                progress = loadProgress,
                                visible = isLiveLoading && !isOfflineFallback,
                                modifier = Modifier.align(Alignment.TopCenter)
                            )

                            OfflineBanner(
                                visible = isOfflineFallback,
                                onRetry = { retryLiveLoad() },
                                modifier = Modifier.align(Alignment.BottomCenter)
                            )
                        }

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
                                        val fetched = container.faviconFetcher.fetchFaviconIfMissing(created.id, created.url)
                                        if (pinToHome) {
                                            pinEntryToHome(created, fetched)
                                        }
                                    } else {
                                        val updated = existing.copy(name = name, url = url, accentHex = accent)
                                        container.webAppStore.updateWebApp(updated)
                                        if (existing.url != url) {
                                            container.faviconFetcher.deleteIcon(existing.id)
                                            container.faviconFetcher.fetchFaviconIfMissing(updated.id, updated.url)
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
                                launchedFromExternalShortcut = false
                                launchWebApp(entry)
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
                                launchedFromExternalShortcut = false
                                launchWebApp(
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
                                launchedFromExternalShortcut = false
                                launchWebApp(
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

                        ExternalLinkDialog(
                            url = pendingExternalUrl,
                            onConfirmOpen = { targetUrl ->
                                pendingExternalUrl = null
                                runCatching {
                                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                                }
                            },
                            onDismiss = { pendingExternalUrl = null }
                        )

                        ShieldsDrawerSheet(
                            visible = isShieldsOpen,
                            isBrowsingWebApp = isBrowsing,
                            blockedCount = blockedCount,
                            loadedRuleCount = loadedRules,
                            settings = settingsState,
                            isUpdatingFilters = isUpdating,
                            statusMessage = shieldsStatusMessage ?: updaterStatus,
                            onDismiss = { isShieldsOpen = false },
                            onReturnToLauncher = {
                                isShieldsOpen = false
                                returnToLauncher()
                            },
                            onPinCurrentApp = {
                                isShieldsOpen = false
                                activeWebApp?.let { app ->
                                    pinEntryToHome(app, favicons[app.id] ?: container.faviconFetcher.getCachedIconSync(app.id))
                                }
                            },
                            onToggleRuleset = { id, enabled ->
                                lifecycleScope.launch {
                                    container.preferences.setRulesetEnabled(id, enabled)
                                }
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
                            onUpdateFiltersFromGitHub = {
                                lifecycleScope.launch {
                                    val result = container.rulesetUpdater.updateFromGitHub(
                                        settingsState.enabledRulesets
                                    )
                                    shieldsStatusMessage = result.message
                                    reinjectCurrentPages()
                                }
                            },
                            onClearPageCache = {
                                lifecycleScope.launch {
                                    container.pageCacheManager.clearAll()
                                    liveWebView?.clearCache(true)
                                    shieldsStatusMessage = getString(R.string.shields_cache_cleared)
                                }
                            }
                        )
                    }
                }
            }
        }

        root.addView(webHostContainer)
        root.addView(popupContainer)
        root.addView(fullscreenContainer)
        root.addView(composeOverlay)
        setContentView(root)
    }

    private fun pinEntryToHome(entry: WebAppEntry, favicon: android.graphics.Bitmap?) {
        val ok = ShortcutHelper.pinWebAppShortcut(this, entry, favicon)
        val msg = getString(if (ok) R.string.shortcut_requested else R.string.shortcut_unsupported)
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun launchWebApp(entry: WebAppEntry) {
        tearDownWebViews()

        activeWebApp = entry
        currentLiveUrl = entry.url
        container.filterEngine.activeAppHost = entry.host
        isOfflineFallback = false
        isCrossfadeDone = false
        isLiveLoading = true
        loadProgress = 10

        val live = createConfiguredWebView(isCachePreview = false, app = entry).apply {
            alpha = 0f
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val cache = createConfiguredWebView(isCachePreview = true, app = entry).apply {
            alpha = 1f
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val chromeClient = FullscreenWebChromeClient(
            activity = this,
            mainWebView = live,
            fullscreenContainer = fullscreenContainer,
            filterEngine = container.filterEngine,
            onProgressChangedCallback = { progress ->
                loadProgress = progress
                if (progress >= 100) isLiveLoading = false
            },
            onFullscreenChanged = { active ->
                if (active) isShieldsOpen = false
            },
            onLaunchFileChooser = { acceptTypes, callback ->
                pendingFileCallback?.onReceiveValue(emptyArray())
                pendingFileCallback = callback
                filePickerLauncher.launch(acceptTypes)
            },
            onCreatePopupWindow = { isUserGesture, resultMsg ->
                handlePopupWindowRequest(isUserGesture, resultMsg)
            },
            onPromptExternalLink = { url ->
                runOnUiThread { pendingExternalUrl = url }
            }
        )
        live.webChromeClient = chromeClient

        liveWebView = live
        cachedWebView = cache
        fullscreenChromeClient = chromeClient

        webHostContainer.removeAllViews()
        webHostContainer.addView(live)
        webHostContainer.addView(cache)
        webHostContainer.visibility = View.VISIBLE

        lifecycleScope.launch {
            val (html, _) = container.pageCacheManager.getInitialHtmlForApp(entry.id, entry.url)
            if (activeWebApp?.id == entry.id) {
                cachedWebView?.loadDataWithBaseURL(entry.url, html, "text/html", "UTF-8", null)
                liveWebView?.loadUrl(entry.url)
            }
        }
    }

    private fun returnToLauncher() {
        fullscreenChromeClient?.exitFullscreen(fromManualBack = true)
        closePopupWindow()
        tearDownWebViews()
        webHostContainer.visibility = View.GONE
        isOfflineFallback = false
        isLiveLoading = false
        isCrossfadeDone = false
        activeWebApp = null
        currentLiveUrl = ""
    }

    private fun tearDownWebViews() {
        cachedWebView?.let {
            it.stopLoading()
            it.destroy()
        }
        cachedWebView = null
        liveWebView?.let {
            it.stopLoading()
            it.destroy()
        }
        liveWebView = null
        fullscreenChromeClient = null
        webHostContainer.removeAllViews()
    }

    private fun buildPopupContainer(): LinearLayout {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF121215.toInt())
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        ViewCompat.setOnApplyWindowInsetsListener(wrapper) { view, windowInsets ->
            val bars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            windowInsets
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xFF1E1E1E.toInt())
            val padH = (16 * resources.displayMetrics.density).toInt()
            val minTouch = (48 * resources.displayMetrics.density).toInt()
            setPadding(padH, 0, padH / 2, 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                minTouch
            )
        }

        popupTitleView = TextView(this).apply {
            text = "Sign In"
            setTextColor(0xFFF5F5F5.toInt())
            textSize = 15f
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val closeSize = (48 * resources.displayMetrics.density).toInt()
        val closeButton = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setBackgroundColor(0x00000000)
            setColorFilter(0xFFF5F5F5.toInt())
            contentDescription = getString(R.string.cd_close_shields)
            layoutParams = LinearLayout.LayoutParams(closeSize, closeSize)
            setOnClickListener { closePopupWindow() }
        }

        header.addView(popupTitleView)
        header.addView(closeButton)

        popupWebHost = FrameLayout(this).apply {
            setBackgroundColor(0xFF121215.toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        wrapper.addView(header)
        wrapper.addView(popupWebHost)
        return wrapper
    }

    private fun handlePopupWindowRequest(isUserGesture: Boolean, resultMsg: Message): Boolean {
        val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
        closePopupWindow()

        val popup = AppWebView(this).apply {
            configureDefaults()
            textSelectionLockEnabled = settingsState.textSelectionLockEnabled
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            addJavascriptInterface(
                AniSugeJsBridge(
                    onEditableFocusedChanged = { focused ->
                        runOnUiThread { this.isEditableInputFocused = focused }
                    },
                    onSnapshotCaptured = {},
                    onGoogleAccountDetected = { name, email, avatarUrl ->
                        lifecycleScope.launch {
                            container.accountStore.updateFromWebView(name, email, avatarUrl)
                        }
                    }
                ),
                "AniSugeBridge"
            )
            webChromeClient = object : WebChromeClient() {
                override fun onCloseWindow(window: WebView?) {
                    runOnUiThread { closePopupWindow() }
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank()) {
                        popupTitleView.text = title
                    }
                }
            }
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val req = request ?: return null
                    val url = req.url?.toString() ?: return null
                    if (container.filterEngine.shouldBlockRequest(url, activeWebApp?.host, req.isForMainFrame)) {
                        container.filterEngine.recordBlocked()
                        return container.filterEngine.createEmptyBlockedResponse()
                    }
                    return null
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val url = request?.url?.toString() ?: return true
                    if (container.filterEngine.shouldBlockPopupOrRedirect(url)) {
                        container.filterEngine.recordBlocked()
                        runOnUiThread { closePopupWindow() }
                        return true
                    }
                    if (container.filterEngine.isFirstPartyHost(url) ||
                        container.filterEngine.isInAppAuthHost(url)
                    ) {
                        runOnUiThread {
                            popupContainer.visibility = View.VISIBLE
                            view?.requestFocus()
                        }
                        return false
                    }
                    runOnUiThread {
                        closePopupWindow()
                        if (isUserGesture) {
                            pendingExternalUrl = url
                        } else {
                            container.filterEngine.recordBlocked()
                        }
                    }
                    return true
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    if (url != null &&
                        (container.filterEngine.isFirstPartyHost(url) ||
                            container.filterEngine.isInAppAuthHost(url))
                    ) {
                        popupContainer.visibility = View.VISIBLE
                        popupTitleView.text = Uri.parse(url).host ?: "Sign In"
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (view != null && url != null &&
                        (url.contains("accounts.google.com") || url.contains("myaccount.google.com"))
                    ) {
                        AppShellInjector.extractGoogleAccountProfile(view)
                    }
                }
            }
        }

        popupWebView = popup
        popupWebHost.removeAllViews()
        popupWebHost.addView(popup)
        if (isUserGesture) {
            popupContainer.visibility = View.VISIBLE
        }
        transport.webView = popup
        resultMsg.sendToTarget()
        return true
    }

    private fun closePopupWindow() {
        val activePopup = popupWebView ?: return
        popupWebView = null
        popupWebHost.removeAllViews()
        popupContainer.visibility = View.GONE
        activePopup.stopLoading()
        activePopup.destroy()
        liveWebView?.requestFocus()
    }

    private fun createConfiguredWebView(isCachePreview: Boolean, app: WebAppEntry): AppWebView {
        return AppWebView(this).apply {
            configureDefaults()
            textSelectionLockEnabled = settingsState.textSelectionLockEnabled
            onTwoFingerTap = {
                if (fullscreenChromeClient?.isInFullscreen != true) {
                    openShieldsDrawer()
                }
            }
            addJavascriptInterface(
                AniSugeJsBridge(
                    onEditableFocusedChanged = { focused ->
                        runOnUiThread { this.isEditableInputFocused = focused }
                    },
                    onSnapshotCaptured = { html ->
                        lifecycleScope.launch {
                            container.pageCacheManager.saveSnapshotForApp(app.id, app.url, html)
                        }
                    },
                    onGoogleAccountDetected = { name, email, avatarUrl ->
                        lifecycleScope.launch {
                            container.accountStore.updateFromWebView(name, email, avatarUrl)
                        }
                    }
                ),
                "AniSugeBridge"
            )
            webViewClient = AniSugeWebViewClient(
                isCachePreview = isCachePreview,
                filterEngine = container.filterEngine,
                pageCacheManager = container.pageCacheManager,
                isTextLockEnabled = { settingsState.textSelectionLockEnabled },
                onProgressOrLoadStart = {
                    if (!isCachePreview) {
                        isLiveLoading = true
                    }
                },
                onLivePageReady = { url, webView ->
                    onLivePageReady(app, url, webView)
                },
                onMainFrameError = {
                    if (!isCrossfadeDone) {
                        isOfflineFallback = true
                        isLiveLoading = false
                    }
                },
                onPromptExternalLink = { url ->
                    runOnUiThread { pendingExternalUrl = url }
                },
                onUrlChanged = { url ->
                    if (!isCachePreview) {
                        currentLiveUrl = url
                    }
                }
            )
        }
    }

    private fun retryLiveLoad() {
        val target = currentLiveUrl.ifBlank { activeWebApp?.url ?: return }
        isOfflineFallback = false
        isLiveLoading = true
        loadProgress = 12
        liveWebView?.loadUrl(target)
    }

    private fun onLivePageReady(app: WebAppEntry, url: String, webView: WebView) {
        isOfflineFallback = false
        isLiveLoading = false

        if (!isCrossfadeDone) {
            isCrossfadeDone = true
            val cacheView = cachedWebView
            val scrollY = cacheView?.scrollY ?: 0
            if (scrollY > 0) {
                liveWebView?.scrollTo(0, scrollY)
            }
            liveWebView?.animate()
                ?.alpha(1f)
                ?.setDuration(240L)
                ?.withEndAction {
                    cacheView?.let { old ->
                        webHostContainer.removeView(old)
                        old.stopLoading()
                        old.destroy()
                    }
                    cachedWebView = null
                    liveWebView?.requestFocus()
                }
                ?.start()
        }

        val normalizedPath = Uri.parse(url).path?.trimEnd('/') ?: ""
        val appPath = Uri.parse(app.url).path?.trimEnd('/') ?: ""
        if (normalizedPath == appPath || (app.isAniSuge && (normalizedPath == "" || normalizedPath == "/home"))) {
            AppShellInjector.captureHomeSnapshot(webView)
        }
    }

    private fun observeSettings() {
        lifecycleScope.launch {
            container.preferences.settingsFlow.collect { updated ->
                val previousRulesets = settingsState.enabledRulesets
                val previousLock = settingsState.textSelectionLockEnabled
                settingsState = updated

                liveWebView?.textSelectionLockEnabled = updated.textSelectionLockEnabled
                cachedWebView?.textSelectionLockEnabled = updated.textSelectionLockEnabled

                if (previousRulesets != updated.enabledRulesets) {
                    container.filterEngine.reloadRulesets(updated.enabledRulesets)
                    reinjectCurrentPages()
                } else if (previousLock != updated.textSelectionLockEnabled) {
                    reinjectCurrentPages()
                }
            }
        }
    }

    private fun reinjectCurrentPages() {
        val cosmetic = container.filterEngine.getCosmeticCss()
        liveWebView?.let { AppShellInjector.injectHardening(it, settingsState.textSelectionLockEnabled, cosmetic) }
        cachedWebView?.let { AppShellInjector.injectHardening(it, settingsState.textSelectionLockEnabled, cosmetic) }
    }

    private fun openShieldsDrawer() {
        runOnUiThread {
            if (!isShieldsOpen && fullscreenChromeClient?.isInFullscreen != true) {
                shieldsStatusMessage = null
                window.decorView.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                isShieldsOpen = true
            }
        }
    }

    private fun setupGestureAndOrientationSensors() {
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        orientationListener = object : OrientationEventListener(this) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                if (!settingsState.sensorFullscreenEnabled) return
                val chrome = fullscreenChromeClient ?: return
                if (chrome.isInFullscreen) return
                if (!currentLiveUrl.contains("/watch/", ignoreCase = true)) return

                val autoRotateEnabled = runCatching {
                    Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
                }.getOrDefault(false)
                if (!autoRotateEnabled) return

                val sinceManualExit = System.currentTimeMillis() - chrome.lastManualFullscreenExitMs
                if (sinceManualExit < SENSOR_ANTI_SNAPBACK_MS) return

                val isLandscapeAngle = orientation in 65..115 || orientation in 245..295
                if (isLandscapeAngle) {
                    liveWebView?.let { AppShellInjector.requestVideoFullscreenJs(it) }
                }
            }
        }
    }

    private fun setupBackChain() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    val activePopup = popupWebView
                    val live = liveWebView
                    when {
                        fullscreenChromeClient?.isInFullscreen == true -> {
                            fullscreenChromeClient?.exitFullscreen(fromManualBack = true)
                        }
                        activePopup != null -> {
                            if (activePopup.canGoBack()) {
                                activePopup.goBack()
                            } else {
                                closePopupWindow()
                            }
                        }
                        pendingExternalUrl != null -> pendingExternalUrl = null
                        optionsTargetApp != null -> optionsTargetApp = null
                        isAddEditSheetOpen -> {
                            isAddEditSheetOpen = false
                            editingApp = null
                        }
                        isAccountSheetOpen -> isAccountSheetOpen = false
                        isShieldsOpen -> isShieldsOpen = false
                        activeWebApp != null && live != null && live.canGoBack() -> live.goBack()
                        activeWebApp != null && !launchedFromExternalShortcut -> returnToLauncher()
                        else -> {
                            isEnabled = false
                            onBackPressedDispatcher.onBackPressed()
                        }
                    }
                }
            }
        )
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (settingsState.pipEnabled && fullscreenChromeClient?.isInFullscreen == true) {
            val pipParams = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(pipParams)
        }
    }

    override fun onResume() {
        super.onResume()
        liveWebView?.onResume()
        accelerometer?.let { sensor ->
            sensorManager?.registerListener(shakeListener, sensor, SensorManager.SENSOR_DELAY_UI)
        }
        orientationListener?.enable()
    }

    override fun onPause() {
        super.onPause()
        sensorManager?.unregisterListener(shakeListener)
        orientationListener?.disable()
        if (!isInPictureInPictureMode) {
            liveWebView?.onPause()
        }
    }

    override fun onDestroy() {
        closePopupWindow()
        tearDownWebViews()
        super.onDestroy()
    }
}
