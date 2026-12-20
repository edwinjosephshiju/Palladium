package com.example.data.model

import android.net.Uri

data class WebAppEntry(
    val id: String,
    val name: String,
    val url: String,
    val accentHex: Long = 0xFF7B93C4L,
    val createdAtMs: Long = System.currentTimeMillis()
) {
    val host: String
        get() = runCatching { Uri.parse(url).host?.removePrefix("www.") }.getOrNull().orEmpty()

    val isAniSuge: Boolean
        get() = host.equals("anisuge.tv", ignoreCase = true) ||
            host.endsWith(".anisuge.tv", ignoreCase = true)

    val monogram: String
        get() = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "W"
}

fun normalizeWebAppUrl(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val withScheme = when {
        trimmed.startsWith("https://", ignoreCase = true) -> trimmed
        trimmed.startsWith("http://", ignoreCase = true) -> trimmed
        else -> "https://$trimmed"
    }
    val uri = runCatching { Uri.parse(withScheme) }.getOrNull() ?: return null
    val host = uri.host ?: return null
    if (!host.contains('.') && !host.equals("localhost", ignoreCase = true)) return null
    return withScheme
}
