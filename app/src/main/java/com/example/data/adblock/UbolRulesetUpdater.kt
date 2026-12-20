package com.example.data.adblock

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.data.prefs.ALL_UBOL_RULESETS
import com.example.data.prefs.AppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

data class RulesetUpdateResult(
    val updatedCount: Int,
    val failedCount: Int,
    val message: String
)

class UbolRulesetUpdater(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val filterEngine: UbolFilterEngine,
    private val preferences: AppPreferences
) {
    private val _isUpdating = MutableStateFlow(false)
    val isUpdating: StateFlow<Boolean> = _isUpdating.asStateFlow()

    private val _lastStatus = MutableStateFlow<String?>(null)
    val lastStatus: StateFlow<String?> = _lastStatus.asStateFlow()

    companion object {
        private const val BASE_RAW_URL =
            "https://raw.githubusercontent.com/uBlockOrigin/uBOL-home/main/chromium/rulesets"
    }

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
    }

    suspend fun updateFromGitHub(enabledMap: Map<String, Boolean>): RulesetUpdateResult =
        withContext(Dispatchers.IO) {
            if (_isUpdating.value) {
                return@withContext RulesetUpdateResult(0, 0, "Update already in progress")
            }
            if (!isNetworkAvailable()) {
                val msg = "No network connection available"
                _lastStatus.value = msg
                return@withContext RulesetUpdateResult(0, 0, msg)
            }

            _isUpdating.value = true
            try {
                val targetDir = File(context.filesDir, "ubol_rules").apply { mkdirs() }
                var updated = 0
                var failed = 0

                // Sync ruleset-details.json manifest
                downloadToFile("$BASE_RAW_URL/ruleset-details.json", File(targetDir, "ruleset-details.json"))

                // Sync enabled GitHub-hosted uBOL rulesets over Wi-Fi or Mobile Data
                for (descriptor in ALL_UBOL_RULESETS) {
                    if (descriptor.isBuiltInCustom) continue
                    if (enabledMap[descriptor.id] != true) continue
                    val ok = downloadToFile(
                        url = "$BASE_RAW_URL/main/${descriptor.id}.json",
                        destFile = File(targetDir, "${descriptor.id}.json")
                    )
                    if (ok) updated++ else failed++
                }

                if (updated > 0) {
                    val now = System.currentTimeMillis()
                    preferences.setLastRulesetUpdate(now)
                    filterEngine.reloadRulesets(enabledMap)
                }

                val summary = if (updated > 0) {
                    "Updated $updated uBOL rulesets from GitHub"
                } else {
                    "Using bundled uBOL rulesets"
                }
                _lastStatus.value = summary
                RulesetUpdateResult(updated, failed, summary)
            } finally {
                _isUpdating.value = false
            }
        }

    private fun downloadToFile(url: String, destFile: File): Boolean {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "AniSuge-Android/1.0")
            .build()
        return runCatching {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return false
                val body = response.body ?: return false
                val tmp = File(destFile.parentFile, "${destFile.name}.tmp")
                body.byteStream().use { input ->
                    tmp.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                val firstChar = tmp.inputStream().bufferedReader().use { r ->
                    var c: Int
                    do { c = r.read() } while (c != -1 && c.toChar().isWhitespace())
                    c
                }
                if (firstChar != '['.code && firstChar != '{'.code) {
                    tmp.delete()
                    return false
                }
                if (destFile.exists()) destFile.delete()
                tmp.renameTo(destFile)
            }
        }.getOrDefault(false)
    }
}
