package com.example.data.cache

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

data class CachedSnapshot(
    val html: String,
    val url: String,
    val savedAtEpochMs: Long,
    val isStale: Boolean
)

data class CacheStats(
    val snapshotCount: Int = 0,
    val assetCount: Int = 0,
    val totalBytes: Long = 0L
) {
    fun formatHumanReadable(): String {
        val mb = totalBytes / (1024.0 * 1024.0)
        return when {
            totalBytes <= 0L -> "Empty"
            mb >= 1.0 -> "%.1f MB cached".format(mb)
            else -> "${maxOf(1L, totalBytes / 1024L)} KB cached"
        }
    }
}

/**
 * Non-blocking per-app disk cache with binary-safe, CORS-compliant responses and
 * script-stripped HTML snapshots so saved apps render quickly on high-latency networks
 * without breaking stylesheets, fonts, images, or blocking Chromium's IO thread.
 */
class PageCacheManager(
    context: Context,
    private val okHttpClient: OkHttpClient
) {
    private val cacheRoot = File(context.filesDir, "page_cache").apply { mkdirs() }
    private val snapshotsDir = File(cacheRoot, "snapshots").apply { mkdirs() }
    private val assetsCacheDir = File(cacheRoot, "assets").apply { mkdirs() }
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlightFetches = ConcurrentHashMap.newKeySet<String>()

    companion object {
        private const val MAX_ASSETS_BYTES = 48L * 1024L * 1024L
        private const val MAX_SINGLE_ASSET_BYTES = 4L * 1024L * 1024L
        private const val SNAPSHOT_SOFT_TTL_MS = 12L * 60L * 60L * 1000L
        private const val SNAPSHOT_MAX_AGE_MS = 7L * 24L * 60L * 60L * 1000L
        private const val ASSET_REVALIDATE_MS = 6L * 60L * 60L * 1000L
        private const val MIN_VALID_SNAPSHOT_LEN = 600

        private val CACHEABLE_EXTENSIONS = setOf(
            "css", "woff2", "woff", "ttf", "otf", "svg", "png", "jpg", "jpeg", "webp", "avif", "ico"
        )
        private val EXCLUDED_HOSTS = setOf(
            "accounts.google.com",
            "myaccount.google.com",
            "oauth2.googleapis.com",
            "challenges.cloudflare.com",
            "hcaptcha.com"
        )
        private val DYNAMIC_QUERY_HINTS = listOf("token=", "signature=", "nonce=", "captcha", "nocache")
    }

    suspend fun getCachedSnapshotForApp(appId: String, url: String): CachedSnapshot? =
        withContext(Dispatchers.IO) {
            val baseKey = snapshotKey(appId)
            val htmlFile = File(snapshotsDir, "$baseKey.html")
            val metaFile = File(snapshotsDir, "$baseKey.json")
            if (!htmlFile.exists() || htmlFile.length() < MIN_VALID_SNAPSHOT_LEN) {
                return@withContext null
            }
            val now = System.currentTimeMillis()
            val metaJson = runCatching {
                if (metaFile.exists()) JSONObject(metaFile.readText(Charsets.UTF_8)) else null
            }.getOrNull()

            val savedAt = metaJson?.optLong("savedAtEpochMs", htmlFile.lastModified())
                ?: htmlFile.lastModified()
            val ageMs = now - savedAt
            if (ageMs > SNAPSHOT_MAX_AGE_MS) {
                htmlFile.delete()
                metaFile.delete()
                return@withContext null
            }

            val html = runCatching { htmlFile.readText(Charsets.UTF_8) }.getOrNull()
                ?: return@withContext null
            if (!html.contains("<body", ignoreCase = true) || looksLikeErrorOrChallenge(html)) {
                htmlFile.delete()
                metaFile.delete()
                return@withContext null
            }

            val storedUrl = metaJson?.optString("url", url).orEmpty().ifBlank { url }
            CachedSnapshot(
                html = html,
                url = storedUrl,
                savedAtEpochMs = savedAt,
                isStale = ageMs > SNAPSHOT_SOFT_TTL_MS
            )
        }

    suspend fun saveSnapshotForApp(appId: String, url: String, html: String) =
        withContext(Dispatchers.IO) {
            if (html.length < MIN_VALID_SNAPSHOT_LEN) return@withContext
            if (!html.contains("<body", ignoreCase = true)) return@withContext
            if (looksLikeErrorOrChallenge(html)) return@withContext

            val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull().orEmpty()
            if (host in EXCLUDED_HOSTS) return@withContext

            runCatching {
                val baseKey = snapshotKey(appId)
                val targetHtml = File(snapshotsDir, "$baseKey.html")
                val tmpHtml = File(snapshotsDir, "$baseKey.html.tmp")
                tmpHtml.writeText(html, Charsets.UTF_8)
                if (targetHtml.exists()) targetHtml.delete()
                tmpHtml.renameTo(targetHtml)

                val meta = JSONObject().apply {
                    put("appId", appId)
                    put("url", url)
                    put("host", host)
                    put("savedAtEpochMs", System.currentTimeMillis())
                }
                val targetMeta = File(snapshotsDir, "$baseKey.json")
                val tmpMeta = File(snapshotsDir, "$baseKey.json.tmp")
                tmpMeta.writeText(meta.toString(), Charsets.UTF_8)
                if (targetMeta.exists()) targetMeta.delete()
                tmpMeta.renameTo(targetMeta)
            }
        }

    suspend fun removeAppCache(appId: String) = withContext(Dispatchers.IO) {
        runCatching {
            val baseKey = snapshotKey(appId)
            File(snapshotsDir, "$baseKey.html").delete()
            File(snapshotsDir, "$baseKey.json").delete()
        }
    }

    fun isCacheableStaticAsset(url: String, appHost: String? = null): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host?.lowercase() ?: return false
        if (EXCLUDED_HOSTS.any { host == it || host.endsWith(".$it") }) return false

        val query = uri.query?.lowercase().orEmpty()
        if (DYNAMIC_QUERY_HINTS.any { query.contains(it) }) return false

        val path = uri.path?.lowercase() ?: return false
        val ext = path.substringAfterLast('.', "")
        if (ext !in CACHEABLE_EXTENSIONS) return false

        if (!appHost.isNullOrBlank()) {
            val cleanAppHost = appHost.lowercase().removePrefix("www.")
            if (host == cleanAppHost || host.endsWith(".$cleanAppHost")) return true
        }
        return host.contains("cdn") || host.contains("static") || host.contains("assets") ||
            host == "fonts.googleapis.com" || host == "fonts.gstatic.com"
    }

    /**
     * Non-blocking stale-while-revalidate asset lookup:
     * - Cache HIT: returns immediately with proper 200 status, CORS header, and binary-safe encoding.
     * - Cache MISS: returns null so Chromium fetches natively (with cookies/HTTP3/CORS) and warms cache in background.
     */
    fun getOrFetchStaticAsset(
        url: String,
        headers: Map<String, String>,
        appHost: String? = null
    ): WebResourceResponse? {
        if (!isCacheableStaticAsset(url, appHost)) return null
        val key = sha256(url)
        val dataFile = File(assetsCacheDir, "$key.bin")
        val infoFile = File(assetsCacheDir, "$key.meta")

        if (dataFile.exists() && infoFile.exists() && dataFile.length() > 0L) {
            val cached = runCatching {
                val metaText = infoFile.readText(Charsets.UTF_8).trim()
                val mime = metaText.substringBefore('|').ifBlank { guessMime(url) }
                val cachedAt = metaText.substringAfter('|', "0").toLongOrNull() ?: dataFile.lastModified()
                dataFile.setLastModified(System.currentTimeMillis())
                if (System.currentTimeMillis() - cachedAt > ASSET_REVALIDATE_MS) {
                    scheduleBackgroundCache(url, headers, key)
                }
                buildWebResourceResponse(mime, dataFile.readBytes())
            }.getOrNull()
            if (cached != null) return cached
        }

        // Cache miss: let Chromium fetch natively without blocking IO threads, and warm disk cache quietly
        scheduleBackgroundCache(url, headers, key)
        return null
    }

    fun serveCachedAssetIfPresent(url: String): WebResourceResponse? {
        val key = sha256(url)
        val dataFile = File(assetsCacheDir, "$key.bin")
        val infoFile = File(assetsCacheDir, "$key.meta")
        if (!dataFile.exists() || !infoFile.exists() || dataFile.length() == 0L) return null

        return runCatching {
            val mime = infoFile.readText(Charsets.UTF_8).trim().substringBefore('|').ifBlank { guessMime(url) }
            dataFile.setLastModified(System.currentTimeMillis())
            buildWebResourceResponse(mime, dataFile.readBytes())
        }.getOrNull()
    }

    private fun buildWebResourceResponse(mime: String, bytes: ByteArray): WebResourceResponse {
        val normalizedMime = mime.substringBefore(';').trim().lowercase().ifBlank { "application/octet-stream" }
        val isText = normalizedMime.startsWith("text/") ||
            normalizedMime.contains("svg") ||
            normalizedMime.contains("json") ||
            normalizedMime.contains("javascript")
        val encoding = if (isText) "UTF-8" else null
        val headers = mapOf(
            "Access-Control-Allow-Origin" to "*",
            "Cache-Control" to "public, max-age=86400",
            "Content-Type" to normalizedMime
        )
        return WebResourceResponse(
            normalizedMime,
            encoding,
            200,
            "OK",
            headers,
            ByteArrayInputStream(bytes)
        )
    }

    private fun scheduleBackgroundCache(
        url: String,
        headers: Map<String, String>,
        key: String
    ) {
        if (!inFlightFetches.add(key)) return
        bgScope.launch {
            try {
                downloadAndStoreAsset(url, headers, key)
            } finally {
                inFlightFetches.remove(key)
            }
        }
    }

    private fun downloadAndStoreAsset(
        url: String,
        headers: Map<String, String>,
        key: String
    ) {
        val dataFile = File(assetsCacheDir, "$key.bin")
        val infoFile = File(assetsCacheDir, "$key.meta")
        runCatching {
            val reqBuilder = Request.Builder().url(url)
            headers["User-Agent"]?.let { reqBuilder.header("User-Agent", it) }
            headers["Referer"]?.let { reqBuilder.header("Referer", it) }
            headers["Accept"]?.let { reqBuilder.header("Accept", it) }

            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return
                val body = resp.body ?: return
                val bytes = body.bytes()
                if (bytes.isEmpty() || bytes.size > MAX_SINGLE_ASSET_BYTES) return
                val mime = resp.header("Content-Type")?.substringBefore(';')?.trim() ?: guessMime(url)
                if (mime.contains("text/html", ignoreCase = true)) return

                val tmpBin = File(assetsCacheDir, "$key.bin.tmp")
                tmpBin.writeBytes(bytes)
                if (dataFile.exists()) dataFile.delete()
                tmpBin.renameTo(dataFile)
                infoFile.writeText("$mime|${System.currentTimeMillis()}", Charsets.UTF_8)
                trimAssetsLruIfNeeded()
            }
        }
    }

    suspend fun getCacheStats(): CacheStats = withContext(Dispatchers.IO) {
        val snapshotFiles = snapshotsDir.listFiles()?.filter { it.name.endsWith(".html") }.orEmpty()
        val assetFiles = assetsCacheDir.listFiles()?.filter { it.name.endsWith(".bin") }.orEmpty()
        val total = snapshotFiles.sumOf { it.length() } + assetFiles.sumOf { it.length() }
        CacheStats(
            snapshotCount = snapshotFiles.size,
            assetCount = assetFiles.size,
            totalBytes = total
        )
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        runCatching {
            snapshotsDir.listFiles()?.forEach { it.delete() }
            assetsCacheDir.listFiles()?.forEach { it.delete() }
            cacheRoot.listFiles()?.forEach { f ->
                if (f.isFile && (f.name.endsWith(".html") || f.name == "meta.json")) {
                    f.delete()
                }
            }
        }
    }

    private fun looksLikeErrorOrChallenge(html: String): Boolean {
        val lower = html.take(4000).lowercase()
        return lower.contains("cf-challenge") ||
            lower.contains("just a moment...") ||
            lower.contains("err_internet_disconnected") ||
            lower.contains("access denied")
    }

    private fun trimAssetsLruIfNeeded() {
        val files = assetsCacheDir.listFiles()?.filter { it.name.endsWith(".bin") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_ASSETS_BYTES) return

        val sorted = files.sortedBy { it.lastModified() }
        for (binFile in sorted) {
            if (total <= (MAX_ASSETS_BYTES * 0.75).toLong()) break
            val len = binFile.length()
            val base = binFile.name.removeSuffix(".bin")
            val meta = File(assetsCacheDir, "$base.meta")
            if (binFile.delete()) {
                total -= len
            }
            meta.delete()
        }
    }

    private fun snapshotKey(appId: String): String = sha256(appId).take(16)

    private fun guessMime(url: String): String {
        val path = url.substringBefore('?').lowercase()
        return when {
            path.endsWith(".css") -> "text/css"
            path.endsWith(".woff2") -> "font/woff2"
            path.endsWith(".woff") -> "font/woff"
            path.endsWith(".ttf") -> "font/ttf"
            path.endsWith(".otf") -> "font/otf"
            path.endsWith(".svg") -> "image/svg+xml"
            path.endsWith(".png") -> "image/png"
            path.endsWith(".jpg") || path.endsWith(".jpeg") -> "image/jpeg"
            path.endsWith(".webp") -> "image/webp"
            path.endsWith(".avif") -> "image/avif"
            path.endsWith(".ico") -> "image/x-icon"
            else -> "application/octet-stream"
        }
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
