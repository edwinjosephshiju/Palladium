package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "anisuge_prefs")

data class RulesetDescriptor(
    val id: String,
    val title: String,
    val description: String,
    val isBuiltInCustom: Boolean = false
)

val ALL_UBOL_RULESETS: List<RulesetDescriptor> = listOf(
    RulesetDescriptor(
        id = "default",
        title = "uBlock Core & EasyList",
        description = "uBlock Origin filters, EasyList, EasyPrivacy & Peter Lowe's list"
    ),
    RulesetDescriptor(
        id = "ublock-badware",
        title = "Badware & Malware Risks",
        description = "Blocks known malware, phishing & malicious script hosts"
    ),
    RulesetDescriptor(
        id = "adguard-mobile",
        title = "AdGuard Mobile Ads",
        description = "Mobile ad networks, redirects & popunder trackers"
    ),
    RulesetDescriptor(
        id = "annoyances-cookies",
        title = "Cookie Notices",
        description = "Suppresses intrusive cookie consent banners"
    ),
    RulesetDescriptor(
        id = "annoyances-overlays",
        title = "Page Overlays & Traps",
        description = "Blocks full-screen modal traps & click-hijack overlays"
    ),
    RulesetDescriptor(
        id = "annoyances-widgets",
        title = "Social & Tracking Widgets",
        description = "Blocks ShareThis and embedded third-party social trackers"
    ),
    RulesetDescriptor(
        id = "annoyances-others",
        title = "Other Annoyances",
        description = "Suppresses miscellaneous web popups and nag prompts"
    ),
    RulesetDescriptor(
        id = "anisuge-custom",
        title = "AniSuge Site Shield",
        description = "Blocks nekostream, statlytic, cloudflareinsights & player popunders",
        isBuiltInCustom = true
    )
)

data class AppSettingsState(
    val enabledRulesets: Map<String, Boolean> = ALL_UBOL_RULESETS.associate { it.id to true },
    val textSelectionLockEnabled: Boolean = true,
    val sensorFullscreenEnabled: Boolean = true,
    val pipEnabled: Boolean = true,
    val lastRulesetUpdateEpochMs: Long = 0L
)

class AppPreferences(private val context: Context) {

    private object Keys {
        val TEXT_SELECTION_LOCK = booleanPreferencesKey("text_selection_lock")
        val SENSOR_FULLSCREEN = booleanPreferencesKey("sensor_fullscreen")
        val PIP_ENABLED = booleanPreferencesKey("pip_enabled")
        val LAST_RULESET_UPDATE = longPreferencesKey("last_ruleset_update_ms")

        fun rulesetKey(id: String) = booleanPreferencesKey("ubol_ruleset_$id")
    }

    val settingsFlow: Flow<AppSettingsState> = context.dataStore.data.map { prefs ->
        val rulesetMap = ALL_UBOL_RULESETS.associate { descriptor ->
            descriptor.id to (prefs[Keys.rulesetKey(descriptor.id)] ?: true)
        }
        AppSettingsState(
            enabledRulesets = rulesetMap,
            textSelectionLockEnabled = prefs[Keys.TEXT_SELECTION_LOCK] ?: true,
            sensorFullscreenEnabled = prefs[Keys.SENSOR_FULLSCREEN] ?: true,
            pipEnabled = prefs[Keys.PIP_ENABLED] ?: true,
            lastRulesetUpdateEpochMs = prefs[Keys.LAST_RULESET_UPDATE] ?: 0L
        )
    }

    suspend fun setRulesetEnabled(rulesetId: String, enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.rulesetKey(rulesetId)] = enabled
        }
    }

    suspend fun setTextSelectionLock(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.TEXT_SELECTION_LOCK] = enabled
        }
    }

    suspend fun setSensorFullscreen(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SENSOR_FULLSCREEN] = enabled
        }
    }

    suspend fun setPipEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PIP_ENABLED] = enabled
        }
    }

    suspend fun setLastRulesetUpdate(epochMs: Long) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_RULESET_UPDATE] = epochMs
        }
    }
}
