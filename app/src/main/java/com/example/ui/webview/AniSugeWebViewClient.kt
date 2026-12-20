package com.example.ui.webview

import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.adblock.UbolFilterEngine
import com.example.data.cache.PageCacheManager

class AniSugeWebViewClient(
    private val isCachePreview: Boolean,
    private val filterEngine: UbolFilterEngine,
    private val pageCacheManager: PageCacheManager,
    private val isTextLockEnabled: () -> Boolean,
    private val onProgressOrLoadStart: (url: String) -> Unit = {},
    private val onLivePageReady: (url: String, webView: WebView) -> Unit = { _, _ -> },
    private val onMainFrameError: () -> Unit = {},
    private val onPromptExternalLink: (url: String) -> Unit = {},
    private val onUrlChanged: (url: String) -> Unit = {}
) : WebViewClient() {

    @Volatile
    private var currentMainFrameHost: String = "anisuge.tv"

    @Volatile
    private var hasMainFrameError: Boolean = false

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?
    ): WebResourceResponse? {
        val req = request ?: return null
        val url = req.url?.toString() ?: return null

        val resourceHint = when {
            req.isForMainFrame -> "main_frame"
            url.endsWith(".css", ignoreCase = true) -> "stylesheet"
            url.endsWith(".js", ignoreCase = true) -> "script"
            else -> null
        }

        if (filterEngine.shouldBlockRequest(url, currentMainFrameHost, req.isForMainFrame, resourceHint)) {
            filterEngine.recordBlocked()
            return filterEngine.createEmptyBlockedResponse()
        }

        if (isCachePreview) {
            // Serve cached static CSS/fonts/images locally while previewing cached snapshot
            pageCacheManager.serveCachedAssetIfPresent(url)?.let { return it }
            return null
        }

        if (pageCacheManager.isCacheableStaticAsset(url)) {
            pageCacheManager.fetchAndCacheStaticAsset(url, req.requestHeaders)?.let { return it }
        }

        return super.shouldInterceptRequest(view, request)
    }

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val req = request ?: return false
        val url = req.url?.toString() ?: return false
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return true
        val scheme = uri.scheme?.lowercase() ?: return true

        if (scheme != "http" && scheme != "https") {
            // Drop custom scheme redirects (intent://, market://, etc.) from ad traps
            filterEngine.recordBlocked()
            return true
        }

        if (filterEngine.shouldBlockPopupOrRedirect(url)) {
            filterEngine.recordBlocked()
            return true
        }

        if (filterEngine.isFirstPartyHost(url) || filterEngine.isInAppAuthHost(url)) {
            return false
        }

        // Prompt user before opening legitimate external links outside anisuge.tv
        if (req.isForMainFrame && req.hasGesture()) {
            onPromptExternalLink(url)
            return true
        }

        // Block unrequested background navigation redirects
        filterEngine.recordBlocked()
        return true
    }

    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        hasMainFrameError = false
        if (url != null) {
            runCatching { Uri.parse(url).host }.getOrNull()?.let { currentMainFrameHost = it }
            onUrlChanged(url)
            onProgressOrLoadStart(url)
        }
        if (view != null) {
            AppShellInjector.injectHardening(
                webView = view,
                textLockEnabled = isTextLockEnabled(),
                cosmeticCss = filterEngine.getCosmeticCss()
            )
        }
    }

    override fun onPageCommitVisible(view: WebView?, url: String?) {
        super.onPageCommitVisible(view, url)
        if (!isCachePreview && !hasMainFrameError && view != null && url != null) {
            onLivePageReady(url, view)
        }
    }

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        if (view != null) {
            AppShellInjector.injectHardening(
                webView = view,
                textLockEnabled = isTextLockEnabled(),
                cosmeticCss = filterEngine.getCosmeticCss()
            )
            if (url != null && (url.contains("accounts.google.com") || url.contains("myaccount.google.com"))) {
                AppShellInjector.extractGoogleAccountProfile(view)
            }
        }
        if (!isCachePreview && !hasMainFrameError && view != null && url != null) {
            onLivePageReady(url, view)
        }
    }

    override fun onReceivedError(
        view: WebView?,
        request: WebResourceRequest?,
        error: WebResourceError?
    ) {
        super.onReceivedError(view, request, error)
        if (request?.isForMainFrame == true && !isCachePreview) {
            hasMainFrameError = true
            onMainFrameError()
        }
    }

    override fun onReceivedHttpError(
        view: WebView?,
        request: WebResourceRequest?,
        errorResponse: WebResourceResponse?
    ) {
        super.onReceivedHttpError(view, request, errorResponse)
        val status = errorResponse?.statusCode ?: 0
        if (request?.isForMainFrame == true && status >= 500 && !isCachePreview) {
            hasMainFrameError = true
            onMainFrameError()
        }
    }
}
