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
    private val appHost: String? = null,
    private val onProgressOrLoadStart: (url: String) -> Unit = {},
    private val onLivePageReady: (url: String, webView: WebView) -> Unit = { _, _ -> },
    private val onMainFrameError: () -> Unit = {},
    private val onPromptExternalLink: (url: String) -> Unit = {},
    private val onUrlChanged: (url: String) -> Unit = {},
    private val onPageFinishedForSnapshot: (url: String, webView: WebView) -> Unit = { _, _ -> }
) : WebViewClient() {

    @Volatile
    private var effectiveAppHost: String? = appHost?.takeIf { it.isNotBlank() }

    @Volatile
    private var currentMainFrameHost: String = appHost?.takeIf { it.isNotBlank() } ?: "anisuge.tv"

    @Volatile
    private var hasMainFrameError: Boolean = false

    @Volatile
    private var hasCommittedFirstPage: Boolean = false

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?
    ): WebResourceResponse? {
        val req = request ?: return null
        val url = req.url?.toString() ?: return null
        val activeHost = effectiveAppHost ?: currentMainFrameHost

        val resourceHint = when {
            req.isForMainFrame -> "main_frame"
            url.endsWith(".css", ignoreCase = true) -> "stylesheet"
            url.endsWith(".js", ignoreCase = true) -> "script"
            else -> null
        }

        if (filterEngine.shouldBlockRequest(url, currentMainFrameHost, req.isForMainFrame, resourceHint, activeHost)) {
            filterEngine.recordBlocked()
            return filterEngine.createEmptyBlockedResponse()
        }

        if (isCachePreview) {
            pageCacheManager.serveCachedAssetIfPresent(url)?.let { return it }
            return null
        }

        if (pageCacheManager.isCacheableStaticAsset(url, activeHost)) {
            pageCacheManager.getOrFetchStaticAsset(url, req.requestHeaders, activeHost)
                ?.let { return it }
        }

        return super.shouldInterceptRequest(view, request)
    }

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        val req = request ?: return false
        val url = req.url?.toString() ?: return false
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return true
        val scheme = uri.scheme?.lowercase() ?: return true

        if (scheme != "http" && scheme != "https") {
            filterEngine.recordBlocked()
            return true
        }

        val activeHost = effectiveAppHost ?: currentMainFrameHost
        if (filterEngine.shouldBlockPopupOrRedirect(url, activeHost)) {
            filterEngine.recordBlocked()
            return true
        }

        if (filterEngine.isFirstPartyHost(url, activeHost) || filterEngine.isInAppAuthHost(url)) {
            return false
        }

        // Allow legitimate initial launch redirects (e.g., twitter.com -> x.com, gmail.com -> mail.google.com)
        if (req.isForMainFrame && (!hasCommittedFirstPage || req.isRedirect)) {
            uri.host?.removePrefix("www.")?.takeIf { it.isNotBlank() }?.let { redirectedHost ->
                effectiveAppHost = redirectedHost
                currentMainFrameHost = redirectedHost
            }
            return false
        }

        // Prompt user before opening legitimate external links outside the app host
        if (req.isForMainFrame && req.hasGesture()) {
            onPromptExternalLink(url)
            return true
        }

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
            hasCommittedFirstPage = true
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
            hasCommittedFirstPage = true
            onLivePageReady(url, view)
            onPageFinishedForSnapshot(url, view)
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
