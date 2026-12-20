package com.example.data.cache

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

class FaviconFetcher(
    private val context: Context,
    private val okHttpClient: OkHttpClient
) {
    private val iconDir = File(context.filesDir, "favicons").apply { mkdirs() }
    private val _iconsMap = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    val iconsMap: StateFlow<Map<String, Bitmap>> = _iconsMap.asStateFlow()

    suspend fun loadCachedIcons(appIds: List<String>) = withContext(Dispatchers.IO) {
        val loaded = _iconsMap.value.toMutableMap()
        var changed = false
        for (id in appIds) {
            if (loaded.containsKey(id)) continue
            val file = File(iconDir, "$id.png")
            if (file.exists() && file.length() > 0L) {
                BitmapFactory.decodeFile(file.absolutePath)?.let {
                    loaded[id] = it
                    changed = true
                }
            }
        }
        if (changed) {
            _iconsMap.value = loaded
        }
    }

    suspend fun fetchFaviconIfMissing(appId: String, siteUrl: String): Bitmap? = withContext(Dispatchers.IO) {
        _iconsMap.value[appId]?.let { return@withContext it }
        val file = File(iconDir, "$appId.png")
        if (file.exists() && file.length() > 0L) {
            BitmapFactory.decodeFile(file.absolutePath)?.let { bmp ->
                _iconsMap.value = _iconsMap.value + (appId to bmp)
                return@withContext bmp
            }
        }

        val uri = runCatching { Uri.parse(siteUrl) }.getOrNull() ?: return@withContext null
        val host = uri.host ?: return@withContext null
        val origin = "${uri.scheme ?: "https"}://$host"

        val candidates = listOf(
            "https://www.google.com/s2/favicons?domain=$host&sz=128",
            "$origin/apple-touch-icon.png",
            "$origin/favicon.ico"
        )

        for (candidate in candidates) {
            val decoded = downloadBitmap(candidate)
            if (decoded != null && decoded.width >= 16 && decoded.height >= 16) {
                runCatching {
                    val tmp = File(iconDir, "$appId.png.tmp")
                    FileOutputStream(tmp).use { out ->
                        decoded.compress(Bitmap.CompressFormat.PNG, 95, out)
                    }
                    if (file.exists()) file.delete()
                    tmp.renameTo(file)
                }
                _iconsMap.value = _iconsMap.value + (appId to decoded)
                return@withContext decoded
            }
        }
        null
    }

    suspend fun deleteIcon(appId: String) = withContext(Dispatchers.IO) {
        val file = File(iconDir, "$appId.png")
        if (file.exists()) file.delete()
        _iconsMap.value = _iconsMap.value - appId
    }

    fun getCachedIconSync(appId: String): Bitmap? {
        _iconsMap.value[appId]?.let { return it }
        val file = File(iconDir, "$appId.png")
        if (!file.exists()) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    private fun downloadBitmap(url: String): Bitmap? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val bytes = resp.body?.bytes() ?: return null
                if (bytes.isEmpty() || bytes.size > 1024 * 1024) return null
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }
        }.getOrNull()
    }
}
