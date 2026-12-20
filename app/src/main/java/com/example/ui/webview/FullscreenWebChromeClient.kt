package com.example.ui.webview

import android.app.Activity
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.data.adblock.UbolFilterEngine

class FullscreenWebChromeClient(
    private val activity: Activity,
    private val mainWebView: WebView,
    private val fullscreenContainer: FrameLayout,
    private val filterEngine: UbolFilterEngine,
    private val appHost: String? = null,
    private val onProgressChangedCallback: (Int) -> Unit,
    private val onFullscreenChanged: (Boolean) -> Unit,
    private val onLaunchFileChooser: (acceptTypes: Array<String>, callback: ValueCallback<Array<Uri>>) -> Unit,
    private val onCreatePopupWindow: (isUserGesture: Boolean, resultMsg: Message) -> Boolean,
    private val onPromptExternalLink: (String) -> Unit
) : WebChromeClient() {

    private var customView: View? = null
    private var customViewCallback: CustomViewCallback? = null

    @Volatile
    var lastManualFullscreenExitMs: Long = 0L
        private set

    val isInFullscreen: Boolean
        get() = customView != null

    override fun onProgressChanged(view: WebView?, newProgress: Int) {
        super.onProgressChanged(view, newProgress)
        onProgressChangedCallback(newProgress)
    }

    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
        val targetView = view ?: return
        if (customView != null) {
            callback?.onCustomViewHidden()
            return
        }

        customView = targetView
        customViewCallback = callback

        fullscreenContainer.removeAllViews()
        fullscreenContainer.addView(
            targetView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        fullscreenContainer.visibility = View.VISIBLE
        mainWebView.visibility = View.INVISIBLE

        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyCutoutAndImmersiveMode(enterFullscreen = true)
        onFullscreenChanged(true)
    }

    override fun onHideCustomView() {
        exitFullscreen(fromManualBack = false)
    }

    fun exitFullscreen(fromManualBack: Boolean = true) {
        val activeView = customView ?: return
        if (fromManualBack) {
            lastManualFullscreenExitMs = System.currentTimeMillis()
        }

        fullscreenContainer.removeView(activeView)
        fullscreenContainer.visibility = View.GONE
        mainWebView.visibility = View.VISIBLE

        customView = null
        val cb = customViewCallback
        customViewCallback = null
        cb?.onCustomViewHidden()

        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyCutoutAndImmersiveMode(enterFullscreen = false)
        onFullscreenChanged(false)
    }

    private fun applyCutoutAndImmersiveMode(enterFullscreen: Boolean) {
        val window = activity.window
        val params = window.attributes
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.layoutInDisplayCutoutMode = if (enterFullscreen) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode = if (enterFullscreen) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
            }
        }
        window.attributes = params

        val controller = WindowInsetsControllerCompat(window, window.decorView)
        if (enterFullscreen) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }
    }

    override fun onShowFileChooser(
        webView: WebView?,
        filePathCallback: ValueCallback<Array<Uri>>?,
        fileChooserParams: FileChooserParams?
    ): Boolean {
        val callback = filePathCallback ?: return false
        val acceptTypes = fileChooserParams?.acceptTypes
            ?.filter { it.isNotBlank() }
            ?.toTypedArray()
            ?.takeIf { it.isNotEmpty() }
            ?: arrayOf("application/xml", "text/xml", "application/gzip", "*/*")
        onLaunchFileChooser(acceptTypes, callback)
        return true
    }

    override fun onCreateWindow(
        view: WebView?,
        isDialog: Boolean,
        isUserGesture: Boolean,
        resultMsg: Message?
    ): Boolean {
        val sourceWebView = view ?: return false
        val hit = sourceWebView.hitTestResult
        val candidateUrl = hit.extra

        if (!candidateUrl.isNullOrBlank()) {
            if (filterEngine.shouldBlockPopupOrRedirect(candidateUrl, appHost)) {
                filterEngine.recordBlocked()
                return false
            }
            if (filterEngine.isFirstPartyHost(candidateUrl, appHost) || filterEngine.isInAppAuthHost(candidateUrl)) {
                sourceWebView.loadUrl(candidateUrl)
                return false
            }
            if (isUserGesture) {
                onPromptExternalLink(candidateUrl)
            } else {
                filterEngine.recordBlocked()
            }
            return false
        }

        val msg = resultMsg ?: return false
        return onCreatePopupWindow(isUserGesture, msg)
    }
}
