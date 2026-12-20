package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.WebAppEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.webAppsDataStore: DataStore<Preferences> by preferencesDataStore(name = "palladium_webapps")

class WebAppStore(private val context: Context) {

    private object Keys {
        val APPS_JSON = stringPreferencesKey("saved_webapps_json")
        val SEEDED = booleanPreferencesKey("seeded_defaults")
    }

    val webAppsFlow: Flow<List<WebAppEntry>> = context.webAppsDataStore.data.map { prefs ->
        val raw = prefs[Keys.APPS_JSON]
        val seeded = prefs[Keys.SEEDED] ?: false
        if (raw == null && !seeded) {
            defaultSeedApps()
        } else if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            parseApps(raw)
        }
    }

    suspend fun ensureSeeded() {
        context.webAppsDataStore.edit { prefs ->
            if (prefs[Keys.SEEDED] != true) {
                prefs[Keys.APPS_JSON] = serializeApps(defaultSeedApps())
                prefs[Keys.SEEDED] = true
            }
        }
    }

    suspend fun addWebApp(name: String, url: String, accentHex: Long = 0xFF7B93C4L): WebAppEntry {
        val entry = WebAppEntry(
            id = UUID.randomUUID().toString().take(8),
            name = name.trim(),
            url = url.trim(),
            accentHex = accentHex,
            createdAtMs = System.currentTimeMillis()
        )
        context.webAppsDataStore.edit { prefs ->
            val current = readCurrent(prefs).toMutableList()
            current.add(entry)
            prefs[Keys.APPS_JSON] = serializeApps(current)
            prefs[Keys.SEEDED] = true
        }
        return entry
    }

    suspend fun updateWebApp(entry: WebAppEntry) {
        context.webAppsDataStore.edit { prefs ->
            val current = readCurrent(prefs).map { existing ->
                if (existing.id == entry.id) entry else existing
            }
            prefs[Keys.APPS_JSON] = serializeApps(current)
            prefs[Keys.SEEDED] = true
        }
    }

    suspend fun removeWebApp(id: String) {
        context.webAppsDataStore.edit { prefs ->
            val current = readCurrent(prefs).filterNot { it.id == id }
            prefs[Keys.APPS_JSON] = serializeApps(current)
            prefs[Keys.SEEDED] = true
        }
    }

    private fun readCurrent(prefs: Preferences): List<WebAppEntry> {
        val raw = prefs[Keys.APPS_JSON]
        val seeded = prefs[Keys.SEEDED] ?: false
        return if (raw == null && !seeded) {
            defaultSeedApps()
        } else if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            parseApps(raw)
        }
    }

    private fun defaultSeedApps(): List<WebAppEntry> = listOf(
        WebAppEntry(
            id = "anisuge",
            name = "AniSuge",
            url = "https://anisuge.tv/home",
            accentHex = 0xFFE50914L,
            createdAtMs = 1L
        )
    )

    private fun serializeApps(apps: List<WebAppEntry>): String {
        val arr = JSONArray()
        for (app in apps) {
            val obj = JSONObject()
                .put("id", app.id)
                .put("name", app.name)
                .put("url", app.url)
                .put("accentHex", app.accentHex)
                .put("createdAtMs", app.createdAtMs)
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun parseApps(raw: String): List<WebAppEntry> {
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = obj.optString("name").takeIf { it.isNotBlank() } ?: continue
                    val url = obj.optString("url").takeIf { it.isNotBlank() } ?: continue
                    add(
                        WebAppEntry(
                            id = id,
                            name = name,
                            url = url,
                            accentHex = obj.optLong("accentHex", 0xFF7B93C4L),
                            createdAtMs = obj.optLong("createdAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
