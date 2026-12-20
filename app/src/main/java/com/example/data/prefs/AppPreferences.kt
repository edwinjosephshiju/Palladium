package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "anisuge_prefs")

enum class UbolFilteringMode(val level: Int, val title: String, val description: String) {
    NO_FILTERING(0, "No filtering", "Temporarily disables all uBOL request & cosmetic blocking"),
    BASIC(1, "Basic", "Network request blocking only (no cosmetic element hiding)"),
    OPTIMAL(2, "Optimal", "Network blocking plus cosmetic hiding from enabled filter lists"),
    COMPLETE(3, "Complete", "Full network, popup, annoyance & custom filter enforcement");

    companion object {
        fun fromLevel(level: Int): UbolFilteringMode =
            entries.firstOrNull { it.level == level } ?: COMPLETE
    }
}

data class RulesetDescriptor(
    val id: String,
    val title: String,
    val description: String,
    val category: String = "Built-in",
    val isBuiltInCustom: Boolean = false
)

val ALL_UBOL_RULESETS: List<RulesetDescriptor> = listOf(
    RulesetDescriptor(
        id = "default",
        title = "uBlock Core & EasyList",
        description = "uBlock Origin filters, EasyList, EasyPrivacy & Peter Lowe's list",
        category = "Default"
    ),
    RulesetDescriptor(
        id = "ublock-badware",
        title = "Badware & Malware Risks",
        description = "Blocks known malware, phishing & malicious script hosts",
        category = "Default"
    ),
    RulesetDescriptor(
        id = "adguard-mobile",
        title = "AdGuard Mobile Ads",
        description = "Mobile ad networks, redirects & popunder trackers",
        category = "Ads"
    ),
    RulesetDescriptor(
        id = "annoyances-cookies",
        title = "Cookie Notices",
        description = "Suppresses intrusive cookie consent banners",
        category = "Annoyances"
    ),
    RulesetDescriptor(
        id = "annoyances-overlays",
        title = "Page Overlays & Traps",
        description = "Blocks full-screen modal traps & click-hijack overlays",
        category = "Annoyances"
    ),
    RulesetDescriptor(
        id = "annoyances-widgets",
        title = "Social & Tracking Widgets",
        description = "Blocks ShareThis and embedded third-party social trackers",
        category = "Annoyances"
    ),
    RulesetDescriptor(
        id = "annoyances-others",
        title = "Other Annoyances",
        description = "Suppresses miscellaneous web popups and nag prompts",
        category = "Annoyances"
    ),
    RulesetDescriptor(
        id = "anisuge-custom",
        title = "AniSuge Site Shield",
        description = "Blocks nekostream, statlytic, cloudflareinsights & player popunders",
        category = "Site Shield",
        isBuiltInCustom = true
    )
)

data class AppSettingsState(
    val enabledRulesets: Map<String, Boolean> = ALL_UBOL_RULESETS.associate { it.id to true },
    val textSelectionLockEnabled: Boolean = true,
    val sensorFullscreenEnabled: Boolean = true,
    val pipEnabled: Boolean = true,
    val lastRulesetUpdateEpochMs: Long = 0L,
    val filteringMode: UbolFilteringMode = UbolFilteringMode.COMPLETE,
    val trustedHosts: Set<String> = emptySet(),
    val customFilterRules: String = ""
)

class AppPreferences(private val context: Context) {

    private object Keys {
        val TEXT_SELECTION_LOCK = booleanPreferencesKey("text_selection_lock")
        val SENSOR_FULLSCREEN = booleanPreferencesKey("sensor_fullscreen")
        val PIP_ENABLED = booleanPreferencesKey("pip_enabled")
        val LAST_RULESET_UPDATE = longPreferencesKey("last_ruleset_update_ms")
        val FILTERING_MODE = intPreferencesKey("ubol_filtering_mode")
        val TRUSTED_HOSTS = stringSetPreferencesKey("ubol_trusted_hosts")
        val CUSTOM_FILTERS = stringPreferencesKey("ubol_custom_filters")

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
            lastRulesetUpdateEpochMs = prefs[Keys.LAST_RULESET_UPDATE] ?: 0L,
            filteringMode = UbolFilteringMode.fromLevel(prefs[Keys.FILTERING_MODE] ?: UbolFilteringMode.COMPLETE.level),
            trustedHosts = prefs[Keys.TRUSTED_HOSTS] ?: emptySet(),
            customFilterRules = prefs[Keys.CUSTOM_FILTERS] ?: ""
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

    suspend fun setFilteringMode(mode: UbolFilteringMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.FILTERING_MODE] = mode.level
        }
    }

    suspend fun addTrustedHost(rawHost: String) {
        val clean = normalizeHost(rawHost) ?: return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.TRUSTED_HOSTS] ?: emptySet()
            prefs[Keys.TRUSTED_HOSTS] = current + clean
        }
    }

    suspend fun removeTrustedHost(host: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.TRUSTED_HOSTS] ?: emptySet()
            prefs[Keys.TRUSTED_HOSTS] = current - host
        }
    }

    suspend fun setCustomFilterRules(rulesText: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.CUSTOM_FILTERS] = rulesText
        }
    }

    private fun normalizeHost(raw: String): String? {
        val cleaned = raw.trim().lowercase()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore('/')
            .substringBefore('?')
            .removePrefix("www.")
        if (cleaned.isBlank() || !cleaned.contains('.')) return null
        return cleaned
    }
}
