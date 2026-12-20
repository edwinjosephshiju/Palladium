package com.example

import android.app.Application
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AniSugeApplication : Application() {

    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(applicationContext)

        // Hook ServiceWorker requests through uBOL engine so background fetches cannot bypass ad blocking
        runCatching {
            val swController = ServiceWorkerController.getInstance()
            swController.setServiceWorkerClient(object : ServiceWorkerClient() {
                override fun shouldInterceptRequest(request: WebResourceRequest?): WebResourceResponse? {
                    val req = request ?: return null
                    val url = req.url?.toString() ?: return null
                    val reqHost = req.url?.host?.removePrefix("www.") ?: "anisuge.tv"
                    if (container.filterEngine.shouldBlockRequest(url, reqHost, req.isForMainFrame, null, reqHost)) {
                        container.filterEngine.recordBlocked()
                        return container.filterEngine.createEmptyBlockedResponse()
                    }
                    return null
                }
            })
        }

        // Seed default launcher shortcuts and load uBOL rulesets immediately, then auto-update from GitHub
        appScope.launch {
            container.webAppStore.ensureSeeded()
            val settings = container.preferences.settingsFlow.first()
            container.filterEngine.reloadRulesets(settings.enabledRulesets)
            val refreshIntervalMs = 24L * 60L * 60L * 1000L
            if (System.currentTimeMillis() - settings.lastRulesetUpdateEpochMs > refreshIntervalMs) {
                container.rulesetUpdater.updateFromGitHub(settings.enabledRulesets)
            }
        }
    }
}
