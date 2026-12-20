package com.example.data.cache

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest

class PageCacheManager(
    private val context: Context,
    private val okHttpClient: OkHttpClient
) {
    private val cacheRoot = File(context.filesDir, "page_cache").apply { mkdirs() }
    private val assetsCacheDir = File(cacheRoot, "assets").apply { mkdirs() }
    private val snapshotFile = File(cacheRoot, "home_snapshot.html")
    private val metaFile = File(cacheRoot, "meta.json")

    companion object {
        private const val MAX_ASSETS_BYTES = 50L * 1024L * 1024L
        private val CACHEABLE_EXTENSIONS = setOf("css", "woff2", "woff", "ttf", "svg", "png", "jpg", "jpeg", "webp", "ico")
    }

    suspend fun getInitialHomeHtml(): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        if (snapshotFile.exists() && snapshotFile.length() > 256L) {
            val cached = runCatching { snapshotFile.readText(Charsets.UTF_8) }.getOrNull()
            if (!cached.isNullOrBlank() && cached.contains("<body", ignoreCase = true)) {
                return@withContext cached to true
            }
        }
        val bundled = context.assets.open("preload/home_shell.html").bufferedReader().use { it.readText() }
        bundled to false
    }

    suspend fun getInitialHtmlForApp(appId: String, url: String): Pair<String, Boolean> =
        withContext(Dispatchers.IO) {
            if (appId == "anisuge" || url.contains("anisuge.tv", ignoreCase = true)) {
                return@withContext getInitialHomeHtml()
            }
            val file = File(cacheRoot, "snapshot_${sha256(appId).take(16)}.html")
            if (file.exists() && file.length() > 256L) {
                val cached = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
                if (!cached.isNullOrBlank() && cached.contains("<body", ignoreCase = true)) {
                    return@withContext cached to true
                }
            }
            buildMinimalDarkShell(url) to false
        }

    suspend fun saveHomeSnapshot(url: String, html: String) = withContext(Dispatchers.IO) {
        if (html.length < 300 || !html.contains("<body", ignoreCase = true)) return@withContext
        runCatching {
            val tmpHtml = File(cacheRoot, "home_snapshot.html.tmp")
            tmpHtml.writeText(html, Charsets.UTF_8)
            if (snapshotFile.exists()) snapshotFile.delete()
            tmpHtml.renameTo(snapshotFile)

            val meta = JSONObject().apply {
                put("url", url)
                put("savedAtEpochMs", System.currentTimeMillis())
            }
            val tmpMeta = File(cacheRoot, "meta.json.tmp")
            tmpMeta.writeText(meta.toString(), Charsets.UTF_8)
            if (metaFile.exists()) metaFile.delete()
            tmpMeta.renameTo(metaFile)
        }
    }

    suspend fun saveSnapshotForApp(appId: String, url: String, html: String) = withContext(Dispatchers.IO) {
        if (appId == "anisuge" || url.contains("anisuge.tv", ignoreCase = true)) {
            saveHomeSnapshot(url, html)
            return@withContext
        }
        if (html.length < 300 || !html.contains("<body", ignoreCase = true)) return@withContext
        runCatching {
            val target = File(cacheRoot, "snapshot_${sha256(appId).take(16)}.html")
            val tmp = File(cacheRoot, "${target.name}.tmp")
            tmp.writeText(html, Charsets.UTF_8)
            if (target.exists()) target.delete()
            tmp.renameTo(target)
        }
    }

    fun isCacheableStaticAsset(url: String): Boolean {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        if (host != "anisuge.tv" && !host.endsWith(".anisuge.tv")) return false
        val path = uri.path?.lowercase() ?: return false
        val ext = path.substringAfterLast('.', "")
        return ext in CACHEABLE_EXTENSIONS
    }

    fun serveCachedAssetIfPresent(url: String): WebResourceResponse? {
        val key = sha256(url)
        val dataFile = File(assetsCacheDir, "$key.bin")
        val infoFile = File(assetsCacheDir, "$key.meta")
        if (!dataFile.exists() || !infoFile.exists() || dataFile.length() == 0L) return null

        return runCatching {
            val mime = infoFile.readText(Charsets.UTF_8).trim().ifBlank { guessMime(url) }
            dataFile.setLastModified(System.currentTimeMillis())
            val bytes = dataFile.readBytes()
            WebResourceResponse(mime, "UTF-8", ByteArrayInputStream(bytes))
        }.getOrNull()
    }

    fun fetchAndCacheStaticAsset(url: String, headers: Map<String, String>): WebResourceResponse? {
        if (!isCacheableStaticAsset(url)) return null
        val key = sha256(url)
        val dataFile = File(assetsCacheDir, "$key.bin")
        val infoFile = File(assetsCacheDir, "$key.meta")

        return runCatching {
            val reqBuilder = Request.Builder().url(url)
            headers["User-Agent"]?.let { reqBuilder.header("User-Agent", it) }
            headers["Referer"]?.let { reqBuilder.header("Referer", it) }

            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body ?: return null
                val bytes = body.bytes()
                if (bytes.isEmpty() || bytes.size > 5 * 1024 * 1024) {
                    val mime = resp.header("Content-Type")?.substringBefore(';')?.trim() ?: guessMime(url)
                    return WebResourceResponse(mime, "UTF-8", ByteArrayInputStream(bytes))
                }
                val mime = resp.header("Content-Type")?.substringBefore(';')?.trim() ?: guessMime(url)
                val tmpBin = File(assetsCacheDir, "$key.bin.tmp")
                tmpBin.writeBytes(bytes)
                if (dataFile.exists()) dataFile.delete()
                tmpBin.renameTo(dataFile)
                infoFile.writeText(mime, Charsets.UTF_8)
                trimAssetsLruIfNeeded()
                WebResourceResponse(mime, "UTF-8", ByteArrayInputStream(bytes))
            }
        }.getOrNull()
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        runCatching {
            cacheRoot.listFiles()?.forEach { f ->
                if (f.isFile && (f.name.endsWith(".html") || f.name == "meta.json")) {
                    f.delete()
                }
            }
            assetsCacheDir.listFiles()?.forEach { it.delete() }
        }
    }

    private fun buildMinimalDarkShell(url: String): String {
        val host = runCatching { Uri.parse(url).host?.removePrefix("www.") }.getOrNull() ?: "Loading"
        val safeHost = host.replace("<", "").replace(">", "")
        return """
            <!DOCTYPE html>
            <html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <style>
              html,body{margin:0;height:100%;background:#121215;color:#F5F5F5;font-family:-apple-system,sans-serif;display:flex;align-items:center;justify-content:center}
              .wrap{text-align:center;opacity:0.85}
              .dot{width:8px;height:8px;border-radius:50%;background:#7B93C4;margin:0 auto 14px;animation:p 1.2s ease-in-out infinite}
              .label{font-size:14px;letter-spacing:0.2px;color:rgba(255,255,255,0.7)}
              @keyframes p{0%,100%{opacity:.3;transform:scale(.85)}50%{opacity:1;transform:scale(1.15)}}
            </style></head>
            <body><div class="wrap"><div class="dot"></div><div class="label">$safeHost</div></div></body></html>
        """.trimIndent()
    }

    private fun trimAssetsLruIfNeeded() {
        val files = assetsCacheDir.listFiles()?.filter { it.name.endsWith(".bin") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_ASSETS_BYTES) return

        val sorted = files.sortedBy { it.lastModified() }
        for (binFile in sorted) {
            if (total <= (MAX_ASSETS_BYTES * 0.8).toLong()) break
            val len = binFile.length()
            val base = binFile.name.removeSuffix(".bin")
            val meta = File(assetsCacheDir, "$base.meta")
            if (binFile.delete()) {
                total -= len
            }
            meta.delete()
        }
    }

    private fun guessMime(url: String): String {
        val path = url.substringBefore('?').lowercase()
        return when {
            path.endsWith(".css") -> "text/css"
            path.endsWith(".woff2") -> "font/woff2"
            path.endsWith(".woff") -> "font/woff"
            path.endsWith(".ttf") -> "font/ttf"
            path.endsWith(".svg") -> "image/svg+xml"
            path.endsWith(".png") -> "image/png"
            path.endsWith(".jpg") || path.endsWith(".jpeg") -> "image/jpeg"
            path.endsWith(".webp") -> "image/webp"
            path.endsWith(".ico") -> "image/x-icon"
            else -> "application/octet-stream"
        }
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
