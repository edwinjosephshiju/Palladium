package com.example

import android.app.ActivityManager
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.data.model.WebAppEntry
import com.example.data.model.normalizeWebAppUrl
import com.example.data.prefs.AppSettingsState
import com.example.ui.overlay.ExternalLinkDialog
import com.example.ui.overlay.OfflineBanner
import com.example.ui.overlay.ShieldsDrawerSheet
import com.example.ui.overlay.TopProgressBar
import com.example.ui.overlay.UbolDashboardDialog
import com.example.ui.theme.AniSugeTheme
import com.example.ui.webview.AniSugeJsBridge
import com.example.ui.webview.AniSugeWebViewClient
import com.example.ui.webview.AppShellInjector
import com.example.ui.webview.AppWebView
import com.example.ui.webview.FullscreenWebChromeClient
import com.example.util.ShortcutHelper
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Independent document-mode WebApp task activity.
 * Each distinct [WebAppEntry] launches in its own Android Recents card
 * (documentLaunchMode="intoExisting" + FLAG_ACTIVITY_NEW_DOCUMENT + unique data URI)
 * so multiple web apps stay alive concurrently without affecting one another.
 */
class WebAppActivity : ComponentActivity() {

    companion object {
        private const val SHAKE_G_THRESHOLD = 2.45f
        private const val SHAKE_COOLDOWN_MS = 1200L
        private const val SENSOR_ANTI_SNAPBACK_MS = 4500L
        private const val RECENTS_BG_COLOR = 0xFF1E1E1E.toInt()
        private const val DOCUMENT_SCHEME = "palladium"
        private const val DOCUMENT_HOST = "webapp"

        fun createLaunchIntent(context: Context, entry: WebAppEntry): Intent {
            val safeId = Uri.encode(entry.id.ifBlank { "app_${entry.url.hashCode()}" })
            return Intent(context, WebAppActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = Uri.parse("$DOCUMENT_SCHEME://$DOCUMENT_HOST/$safeId")
                putExtra(ShortcutHelper.EXTRA_SHORTCUT_URL, entry.url)
                putExtra(ShortcutHelper.EXTRA_SHORTCUT_ID, entry.id)
                putExtra(ShortcutHelper.EXTRA_SHORTCUT_NAME, entry.name)
                putExtra(ShortcutHelper.EXTRA_ACCENT_HEX, entry.accentHex)
                addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
            }
        }

        fun parseEntryFromIntent(intent: Intent?): WebAppEntry? {
            if (intent == null) return null
            val rawUrl = intent.getStringExtra(ShortcutHelper.EXTRA_SHORTCUT_URL)?.trim()
                ?: return null
            if (!rawUrl.startsWith("https://", ignoreCase = true) &&
                !rawUrl.startsWith("http://", ignoreCase = true)
            ) {
                return null
            }
            val safeUrl = normalizeWebAppUrl(rawUrl) ?: return null
            val rawId = intent.getStringExtra(ShortcutHelper.EXTRA_SHORTCUT_ID)
                ?.takeIf { it.isNotBlank() }
                ?: "shortcut_${safeUrl.hashCode()}"
            val rawName = intent.getStringExtra(ShortcutHelper.EXTRA_SHORTCUT_NAME)
                ?.takeIf { it.isNotBlank() }
                ?: runCatching { Uri.parse(safeUrl).host?.removePrefix("www.") }.getOrNull()
                ?: "Web App"
            val accent = intent.getLongExtra(ShortcutHelper.EXTRA_ACCENT_HEX, 0xFF7B93C4L)
            return WebAppEntry(
                id = rawId,
                name = rawName,
                url = safeUrl,
                accentHex = accent
            )
        }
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
    private var settingsState by mutableStateOf(AppSettingsState())
    private var loadProgress by mutableStateOf(10)
    private var isLiveLoading by mutableStateOf(false)
    private var isCrossfadeDone by mutableStateOf(false)
    private var isOfflineFallback by mutableStateOf(false)
    private var isShieldsOpen by mutableStateOf(false)
    private var isUbolDashboardOpen by mutableStateOf(false)
    private var cacheStatsLabel by mutableStateOf("Empty")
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
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        container = (application as AniSugeApplication).container

        val insetsController = WindowInsetsControllerCompat(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = false
        insetsController.isAppearanceLightNavigationBars = false

        val initialEntry = parseEntryFromIntent(intent)
        if (initialEntry == null) {
            finish()
            return
        }

        buildShellLayout()
        observeSettings()
        setupGestureAndOrientationSensors()
        setupBackChain()

        launchWebApp(initialEntry)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val incoming = parseEntryFromIntent(intent) ?: return
        val current = activeWebApp
        if (current != null && current.id == incoming.id) {
            // Resume existing live session without reloading or resetting scroll/state
            if (current.name != incoming.name || current.accentHex != incoming.accentHex) {
                activeWebApp = current.copy(name = incoming.name, accentHex = incoming.accentHex)
                updateTaskAppearance(activeWebApp!!)
            }
            return
        }
        launchWebApp(incoming)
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
                    val blockedCount by container.filterEngine.blockedCount
                        .collectAsStateWithLifecycle()
                    val loadedRules by container.filterEngine.loadedRuleCount
                        .collectAsStateWithLifecycle()
                    val isUpdating by container.rulesetUpdater.isUpdating
                        .collectAsStateWithLifecycle()
                    val updaterStatus by container.rulesetUpdater.lastStatus
                        .collectAsStateWithLifecycle()

                    Box(modifier = Modifier.fillMaxSize()) {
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

                        androidx.compose.runtime.LaunchedEffect(isShieldsOpen, isUbolDashboardOpen) {
                            if (isShieldsOpen || isUbolDashboardOpen) {
                                cacheStatsLabel = container.pageCacheManager.getCacheStats().formatHumanReadable()
                            }
                        }

                        ShieldsDrawerSheet(
                            visible = isShieldsOpen,
                            isBrowsingWebApp = true,
                            blockedCount = blockedCount,
                            loadedRuleCount = loadedRules,
                            cacheStatsLabel = cacheStatsLabel,
                            settings = settingsState,
                            statusMessage = shieldsStatusMessage ?: updaterStatus,
                            onDismiss = { isShieldsOpen = false },
                            onReturnToLauncher = {
                                isShieldsOpen = false
                                openLauncherInBackgroundSafeMode()
                            },
                            onPinCurrentApp = {
                                isShieldsOpen = false
                                activeWebApp?.let { app ->
                                    val icon = container.faviconFetcher.getCachedIconSync(app.id)
                                    val ok = ShortcutHelper.pinWebAppShortcut(this@WebAppActivity, app, icon)
                                    val msg = getString(if (ok) R.string.shortcut_requested else R.string.shortcut_unsupported)
                                    Toast.makeText(this@WebAppActivity, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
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
                                    liveWebView?.clearCache(true)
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
                                    reinjectCurrentPages()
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
                                    startActivity(
                                        Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("https://github.com/uBlockOrigin/uBOL-home")
                                        )
                                    )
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

    /**
     * Brings the Palladium Launcher to the front WITHOUT finishing this WebAppActivity,
     * so this app remains live and accessible in Android Recents.
     */
    private fun openLauncherInBackgroundSafeMode() {
        val launcherIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
        startActivity(launcherIntent)
    }

    private fun updateTaskAppearance(entry: WebAppEntry) {
        val cachedIcon = container.faviconFetcher.getCachedIconSync(entry.id)
        applyTaskDescription(entry.name, cachedIcon)
        if (cachedIcon == null) {
            lifecycleScope.launch {
                val fetched = container.faviconFetcher.fetchFaviconIfMissing(entry.id, entry.url)
                if (fetched != null && activeWebApp?.id == entry.id) {
                    applyTaskDescription(entry.name, fetched)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun applyTaskDescription(label: String, iconBitmap: Bitmap?) {
        // TaskDescription.Builder.setIcon(Icon) is unavailable before Android 17;
        // the (String, Bitmap?, Int) constructor works across all supported API levels.
        setTaskDescription(ActivityManager.TaskDescription(label, iconBitmap, RECENTS_BG_COLOR))
    }

    private fun launchWebApp(entry: WebAppEntry) {
        tearDownWebViews()

        activeWebApp = entry
        currentLiveUrl = entry.url
        isOfflineFallback = false
        isCrossfadeDone = false
        isLiveLoading = true
        loadProgress = 10

        updateTaskAppearance(entry)

        val live = createConfiguredWebView(isCachePreview = false, app = entry).apply {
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
            appHost = entry.host,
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
                handlePopupWindowRequest(entry.host, isUserGesture, resultMsg)
            },
            onPromptExternalLink = { url ->
                runOnUiThread { pendingExternalUrl = url }
            }
        )
        live.webChromeClient = chromeClient

        liveWebView = live
        fullscreenChromeClient = chromeClient

        webHostContainer.removeAllViews()
        webHostContainer.addView(live)
        webHostContainer.visibility = View.VISIBLE

        lifecycleScope.launch {
            val snapshot = runCatching {
                container.pageCacheManager.getCachedSnapshotForApp(entry.id, entry.url)
            }.getOrNull()
            if (activeWebApp?.id != entry.id) return@launch

            if (snapshot != null && !isCrossfadeDone) {
                // Keep liveWebView at alpha = 1f ALWAYS so Chromium never defers frame commits;
                // fade out the cached overlay instead.
                val cache = createConfiguredWebView(isCachePreview = true, app = entry).apply {
                    alpha = 1f
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
                cachedWebView = cache
                webHostContainer.addView(cache)
                cache.loadDataWithBaseURL(snapshot.url, snapshot.html, "text/html", "UTF-8", null)

                // Safety fallback: never let a stale preview block the live page past 3 seconds
                lifecycleScope.launch {
                    kotlinx.coroutines.delay(3000L)
                    if (!isCrossfadeDone && activeWebApp?.id == entry.id) {
                        dismissCacheOverlay()
                    }
                }
            } else {
                isCrossfadeDone = true
            }
            live.alpha = 1f
            live.loadUrl(entry.url)
        }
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

    private fun handlePopupWindowRequest(
        appHost: String,
        isUserGesture: Boolean,
        resultMsg: Message
    ): Boolean {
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
                    if (container.filterEngine.shouldBlockRequest(url, appHost, req.isForMainFrame, null, appHost)) {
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
                    if (container.filterEngine.shouldBlockPopupOrRedirect(url, appHost)) {
                        container.filterEngine.recordBlocked()
                        runOnUiThread { closePopupWindow() }
                        return true
                    }
                    if (container.filterEngine.isFirstPartyHost(url, appHost) ||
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

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    if (url != null &&
                        (container.filterEngine.isFirstPartyHost(url, appHost) ||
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
                appHost = app.host,
                onProgressOrLoadStart = {
                    if (!isCachePreview) {
                        isLiveLoading = true
                    }
                },
                onLivePageReady = { url, webView ->
                    onLivePageReady(app, url, webView)
                },
                onMainFrameError = {
                    if (!isCachePreview) {
                        isOfflineFallback = true
                        isLiveLoading = false
                        dismissCacheOverlay()
                    }
                },
                onPromptExternalLink = { url ->
                    runOnUiThread { pendingExternalUrl = url }
                },
                onUrlChanged = { url ->
                    if (!isCachePreview) {
                        currentLiveUrl = url
                    }
                },
                onPageFinishedForSnapshot = { url, webView ->
                    maybeCaptureSnapshot(app, url, webView)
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
            dismissCacheOverlay()
        }
    }

    private fun dismissCacheOverlay() {
        isCrossfadeDone = true
        val cacheView = cachedWebView ?: run {
            liveWebView?.alpha = 1f
            liveWebView?.requestFocus()
            return
        }
        val scrollY = cacheView.scrollY
        if (scrollY > 0) {
            liveWebView?.scrollTo(0, scrollY)
        }
        liveWebView?.alpha = 1f
        cachedWebView = null
        cacheView.animate()
            .alpha(0f)
            .setDuration(180L)
            .withEndAction {
                webHostContainer.removeView(cacheView)
                cacheView.stopLoading()
                cacheView.destroy()
                liveWebView?.requestFocus()
            }
            .start()
    }

    private fun maybeCaptureSnapshot(app: WebAppEntry, url: String, webView: WebView) {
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
                val previousMode = settingsState.filteringMode
                val previousTrusted = settingsState.trustedHosts
                val previousCustom = settingsState.customFilterRules
                settingsState = updated

                container.filterEngine.applyDashboardConfig(
                    mode = updated.filteringMode,
                    trusted = updated.trustedHosts,
                    customRulesText = updated.customFilterRules
                )

                liveWebView?.textSelectionLockEnabled = updated.textSelectionLockEnabled
                cachedWebView?.textSelectionLockEnabled = updated.textSelectionLockEnabled

                if (previousRulesets != updated.enabledRulesets) {
                    container.filterEngine.reloadRulesets(updated.enabledRulesets)
                    reinjectCurrentPages()
                } else if (previousLock != updated.textSelectionLockEnabled ||
                    previousMode != updated.filteringMode ||
                    previousTrusted != updated.trustedHosts ||
                    previousCustom != updated.customFilterRules
                ) {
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
                        isUbolDashboardOpen -> isUbolDashboardOpen = false
                        isShieldsOpen -> isShieldsOpen = false
                        live != null && live.canGoBack() -> live.goBack()
                        else -> moveTaskToBack(true)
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
