package com.example.data.prefs

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

private val Context.accountDataStore: DataStore<Preferences> by preferencesDataStore(name = "palladium_account")

data class GoogleAccountState(
    val displayName: String? = null,
    val email: String? = null,
    val avatarUrl: String? = null,
    val updatedAtMs: Long = 0L
) {
    val isSignedIn: Boolean
        get() = !email.isNullOrBlank() || !avatarUrl.isNullOrBlank() || !displayName.isNullOrBlank()
}

class AccountStore(
    private val context: Context,
    private val okHttpClient: OkHttpClient
) {
    private object Keys {
        val DISPLAY_NAME = stringPreferencesKey("google_display_name")
        val EMAIL = stringPreferencesKey("google_email")
        val AVATAR_URL = stringPreferencesKey("google_avatar_url")
        val UPDATED_AT = longPreferencesKey("google_updated_at")
    }

    private val accountDir = File(context.filesDir, "account").apply { mkdirs() }
    private val avatarFile = File(accountDir, "google_dp.png")

    private val _avatarBitmap = MutableStateFlow<Bitmap?>(loadCachedBitmap())
    val avatarBitmap: StateFlow<Bitmap?> = _avatarBitmap.asStateFlow()

    val accountFlow: Flow<GoogleAccountState> = context.accountDataStore.data.map { prefs ->
        GoogleAccountState(
            displayName = prefs[Keys.DISPLAY_NAME],
            email = prefs[Keys.EMAIL],
            avatarUrl = prefs[Keys.AVATAR_URL],
            updatedAtMs = prefs[Keys.UPDATED_AT] ?: 0L
        )
    }

    suspend fun updateFromWebView(
        displayName: String?,
        email: String?,
        avatarUrl: String?
    ) = withContext(Dispatchers.IO) {
        val cleanName = displayName?.trim()?.takeIf { it.isNotEmpty() }
        val cleanEmail = email?.trim()?.takeIf { it.contains('@') }
        val cleanAvatar = avatarUrl?.trim()
            ?.takeIf { it.startsWith("https://") && it.contains("googleusercontent.com") }
            ?.let { upgradeAvatarResolution(it) }

        if (cleanName == null && cleanEmail == null && cleanAvatar == null) return@withContext

        context.accountDataStore.edit { prefs ->
            if (cleanName != null) prefs[Keys.DISPLAY_NAME] = cleanName
            if (cleanEmail != null) prefs[Keys.EMAIL] = cleanEmail
            if (cleanAvatar != null) prefs[Keys.AVATAR_URL] = cleanAvatar
            prefs[Keys.UPDATED_AT] = System.currentTimeMillis()
        }

        if (cleanAvatar != null) {
            downloadAndCacheAvatar(cleanAvatar)
        }
    }

    suspend fun clearAccount() = withContext(Dispatchers.IO) {
        context.accountDataStore.edit { it.clear() }
        if (avatarFile.exists()) avatarFile.delete()
        _avatarBitmap.value = null
    }

    private fun upgradeAvatarResolution(url: String): String {
        // Request a crisp 192px DP instead of tiny 32px thumbnail
        return url
            .replace(Regex("=s\\d+(-c)?"), "=s192-c")
            .replace(Regex("/s\\d+-c/"), "/s192-c/")
    }

    private fun downloadAndCacheAvatar(url: String) {
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return
                val bytes = resp.body?.bytes() ?: return
                if (bytes.isEmpty() || bytes.size > 2 * 1024 * 1024) return
                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return
                val tmp = File(accountDir, "google_dp.png.tmp")
                FileOutputStream(tmp).use { out ->
                    decoded.compress(Bitmap.CompressFormat.PNG, 95, out)
                }
                if (avatarFile.exists()) avatarFile.delete()
                tmp.renameTo(avatarFile)
                _avatarBitmap.value = decoded
            }
        }
    }

    private fun loadCachedBitmap(): Bitmap? {
        if (!avatarFile.exists() || avatarFile.length() == 0L) return null
        return runCatching { BitmapFactory.decodeFile(avatarFile.absolutePath) }.getOrNull()
    }
}
