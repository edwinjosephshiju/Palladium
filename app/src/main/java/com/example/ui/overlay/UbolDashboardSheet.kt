package com.example.ui.overlay

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.prefs.ALL_UBOL_RULESETS
import com.example.data.prefs.AppSettingsState
import com.example.data.prefs.UbolFilteringMode
import com.example.ui.theme.SdsBgDefault
import com.example.ui.theme.SdsBgSecondary
import com.example.ui.theme.SdsBorderDefault
import com.example.ui.theme.SdsBrandOnPrimary
import com.example.ui.theme.SdsBrandPrimary
import com.example.ui.theme.SdsCanvas
import com.example.ui.theme.SdsSlateAccent
import com.example.ui.theme.SdsTextPrimary
import com.example.ui.theme.SdsTextSecondary
import com.example.ui.theme.SdsTextTertiary
import java.text.DateFormat
import java.util.Date

private enum class UbolDashboardTab(val label: String) {
    SETTINGS("Settings"),
    FILTER_LISTS("Filter lists"),
    TRUSTED_SITES("Trusted sites"),
    CUSTOM_FILTERS("My filters"),
    ABOUT("About")
}

/**
 * Full-screen built-in dashboard modeled after uBlock Origin Lite's extension dashboard.
 * Android WebView cannot load chrome-extension:// pages directly, so every control here
 * is wired straight to Palladium's live declarative filter engine.
 */
@Composable
fun UbolDashboardDialog(
    visible: Boolean,
    blockedCount: Int,
    loadedRuleCount: Int,
    cacheStatsLabel: String,
    settings: AppSettingsState,
    isUpdatingFilters: Boolean,
    statusMessage: String?,
    onDismiss: () -> Unit,
    onSelectFilteringMode: (UbolFilteringMode) -> Unit,
    onToggleRuleset: (id: String, enabled: Boolean) -> Unit,
    onUpdateFiltersFromGitHub: () -> Unit,
    onAddTrustedHost: (String) -> Unit,
    onRemoveTrustedHost: (String) -> Unit,
    onSaveCustomFilters: (String) -> Unit,
    onOpenUpstreamRepo: () -> Unit
) {
    if (!visible) return

    var activeTab by remember { mutableStateOf(UbolDashboardTab.SETTINGS) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(SdsCanvas)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Dashboard Top Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SdsBgDefault)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = SdsSlateAccent.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, SdsSlateAccent.copy(alpha = 0.45f))
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_shield),
                            contentDescription = "uBlock Origin Lite Dashboard",
                            tint = SdsSlateAccent,
                            modifier = Modifier
                                .padding(9.dp)
                                .size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "uBlock Origin Lite",
                            style = MaterialTheme.typography.titleMedium,
                            color = SdsTextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Dashboard • $loadedRuleCount rules active",
                            style = MaterialTheme.typography.labelSmall,
                            color = SdsTextSecondary
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("ubol_dashboard_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close dashboard",
                        tint = SdsTextSecondary
                    )
                }
            }

            // Tab Strip mirroring uBOL Dashboard
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SdsBgDefault)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp)
            ) {
                UbolDashboardTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clickable { activeTab = tab }
                            .padding(horizontal = 12.dp)
                            .testTag("ubol_tab_${tab.name.lowercase()}")
                    ) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) SdsSlateAccent else SdsTextSecondary,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                        Box(
                            modifier = Modifier
                                .width(36.dp)
                                .height(2.5.dp)
                                .background(
                                    color = if (selected) SdsSlateAccent else androidx.compose.ui.graphics.Color.Transparent,
                                    shape = RoundedCornerShape(2.dp)
                                )
                        )
                    }
                }
            }
            HorizontalDivider(color = SdsBorderDefault.copy(alpha = 0.6f))

            // Active Tab Body
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                when (activeTab) {
                    UbolDashboardTab.SETTINGS -> SettingsTabContent(
                        blockedCount = blockedCount,
                        loadedRuleCount = loadedRuleCount,
                        cacheStatsLabel = cacheStatsLabel,
                        settings = settings,
                        onSelectFilteringMode = onSelectFilteringMode
                    )
                    UbolDashboardTab.FILTER_LISTS -> FilterListsTabContent(
                        settings = settings,
                        isUpdatingFilters = isUpdatingFilters,
                        statusMessage = statusMessage,
                        onToggleRuleset = onToggleRuleset,
                        onUpdateFiltersFromGitHub = onUpdateFiltersFromGitHub
                    )
                    UbolDashboardTab.TRUSTED_SITES -> TrustedSitesTabContent(
                        trustedHosts = settings.trustedHosts,
                        onAddTrustedHost = onAddTrustedHost,
                        onRemoveTrustedHost = onRemoveTrustedHost
                    )
                    UbolDashboardTab.CUSTOM_FILTERS -> CustomFiltersTabContent(
                        initialRules = settings.customFilterRules,
                        onSaveCustomFilters = onSaveCustomFilters
                    )
                    UbolDashboardTab.ABOUT -> AboutTabContent(
                        loadedRuleCount = loadedRuleCount,
                        lastUpdateMs = settings.lastRulesetUpdateEpochMs,
                        onOpenUpstreamRepo = onOpenUpstreamRepo
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsTabContent(
    blockedCount: Int,
    loadedRuleCount: Int,
    cacheStatsLabel: String,
    settings: AppSettingsState,
    onSelectFilteringMode: (UbolFilteringMode) -> Unit
) {
    Surface(
        color = SdsBgSecondary,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, SdsBorderDefault.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            StatColumn(value = blockedCount.toString(), label = "Blocked")
            StatColumn(value = loadedRuleCount.toString(), label = "Active rules")
            StatColumn(value = cacheStatsLabel.substringBefore(" cached"), label = "App cache")
        }
    }

    Text(
        text = "Default filtering mode",
        style = MaterialTheme.typography.titleMedium,
        color = SdsTextPrimary
    )
    Text(
        text = "Choose how aggressively uBlock Origin Lite filters web app requests and page elements.",
        style = MaterialTheme.typography.bodyMedium,
        color = SdsTextSecondary
    )

    UbolFilteringMode.entries.forEach { mode ->
        val selected = settings.filteringMode == mode
        Surface(
            color = if (selected) SdsSlateAccent.copy(alpha = 0.12f) else SdsBgDefault,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(
                1.dp,
                if (selected) SdsSlateAccent.copy(alpha = 0.7f) else SdsBorderDefault.copy(alpha = 0.6f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { onSelectFilteringMode(mode) }
                .testTag("ubol_mode_${mode.name.lowercase()}")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                RadioButton(
                    selected = selected,
                    onClick = { onSelectFilteringMode(mode) },
                    colors = RadioButtonDefaults.colors(
                        selectedColor = SdsSlateAccent,
                        unselectedColor = SdsTextTertiary
                    )
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = mode.title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = SdsTextPrimary,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                    )
                    Text(
                        text = mode.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SdsTextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterListsTabContent(
    settings: AppSettingsState,
    isUpdatingFilters: Boolean,
    statusMessage: String?,
    onToggleRuleset: (id: String, enabled: Boolean) -> Unit,
    onUpdateFiltersFromGitHub: () -> Unit
) {
    Button(
        onClick = onUpdateFiltersFromGitHub,
        enabled = !isUpdatingFilters,
        colors = ButtonDefaults.buttonColors(
            containerColor = SdsBrandPrimary,
            contentColor = SdsBrandOnPrimary
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("ubol_dashboard_update_button")
    ) {
        if (isUpdatingFilters) {
            CircularProgressIndicator(
                color = SdsBrandOnPrimary,
                strokeWidth = 2.dp,
                modifier = Modifier.size(16.dp)
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = if (isUpdatingFilters) "Updating from GitHub..." else "Update filter lists now",
            style = MaterialTheme.typography.labelLarge
        )
    }

    if (!statusMessage.isNullOrBlank()) {
        Text(
            text = statusMessage,
            style = MaterialTheme.typography.labelSmall,
            color = SdsSlateAccent
        )
    }

    val grouped = remember { ALL_UBOL_RULESETS.groupBy { it.category } }
    grouped.forEach { (category, rulesets) ->
        Text(
            text = category,
            style = MaterialTheme.typography.titleSmall,
            color = SdsSlateAccent,
            modifier = Modifier.padding(top = 4.dp)
        )
        rulesets.forEach { descriptor ->
            Surface(
                color = SdsBgDefault,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, SdsBorderDefault.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    ) {
                        Text(
                            text = descriptor.title,
                            style = MaterialTheme.typography.bodyLarge,
                            color = SdsTextPrimary
                        )
                        Text(
                            text = descriptor.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = SdsTextTertiary
                        )
                    }
                    Switch(
                        checked = settings.enabledRulesets[descriptor.id] == true,
                        onCheckedChange = { checked -> onToggleRuleset(descriptor.id, checked) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = SdsBrandOnPrimary,
                            checkedTrackColor = SdsBrandPrimary,
                            uncheckedThumbColor = SdsTextSecondary,
                            uncheckedTrackColor = SdsCanvas,
                            uncheckedBorderColor = SdsBorderDefault
                        ),
                        modifier = Modifier.testTag("toggle_ruleset_${descriptor.id}")
                    )
                }
            }
        }
    }
}

@Composable
private fun TrustedSitesTabContent(
    trustedHosts: Set<String>,
    onAddTrustedHost: (String) -> Unit,
    onRemoveTrustedHost: (String) -> Unit
) {
    var inputHost by remember { mutableStateOf("") }

    Text(
        text = "Filtering is disabled on every hostname listed below.",
        style = MaterialTheme.typography.bodyMedium,
        color = SdsTextSecondary
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = inputHost,
            onValueChange = { inputHost = it },
            placeholder = { Text("example.com", color = SdsTextTertiary) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = SdsSlateAccent,
                unfocusedBorderColor = SdsBorderDefault,
                focusedTextColor = SdsTextPrimary,
                unfocusedTextColor = SdsTextPrimary,
                cursorColor = SdsSlateAccent
            ),
            modifier = Modifier
                .weight(1f)
                .testTag("ubol_trusted_host_input")
        )
        Button(
            onClick = {
                if (inputHost.isNotBlank()) {
                    onAddTrustedHost(inputHost)
                    inputHost = ""
                }
            },
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = SdsBrandPrimary,
                contentColor = SdsBrandOnPrimary
            ),
            modifier = Modifier
                .height(52.dp)
                .testTag("ubol_trusted_host_add_button")
        ) {
            Icon(imageVector = Icons.Rounded.Add, contentDescription = "Add trusted site")
        }
    }

    if (trustedHosts.isEmpty()) {
        Surface(
            color = SdsBgDefault,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, SdsBorderDefault.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "No trusted sites yet. All saved web apps are protected.",
                style = MaterialTheme.typography.bodyMedium,
                color = SdsTextTertiary,
                modifier = Modifier.padding(16.dp)
            )
        }
    } else {
        trustedHosts.sorted().forEach { host ->
            Surface(
                color = SdsBgDefault,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, SdsBorderDefault.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                ) {
                    Text(
                        text = host,
                        style = MaterialTheme.typography.bodyLarge,
                        color = SdsTextPrimary,
                        fontFamily = FontFamily.Monospace
                    )
                    IconButton(
                        onClick = { onRemoveTrustedHost(host) },
                        modifier = Modifier.testTag("ubol_remove_trusted_$host")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Remove $host",
                            tint = SdsTextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomFiltersTabContent(
    initialRules: String,
    onSaveCustomFilters: (String) -> Unit
) {
    var draft by remember(initialRules) { mutableStateOf(initialRules) }
    var savedBanner by remember { mutableStateOf(false) }

    Text(
        text = "Add custom rules (one per line). Supports ||domain.com^ to block, @@||domain.com^ to allow, and ##.selector to hide page elements.",
        style = MaterialTheme.typography.bodyMedium,
        color = SdsTextSecondary
    )

    OutlinedTextField(
        value = draft,
        onValueChange = {
            draft = it
            savedBanner = false
        },
        placeholder = {
            Text(
                "! Example rules\n||ads.example.com^\n##.annoying-banner",
                color = SdsTextTertiary,
                fontFamily = FontFamily.Monospace
            )
        },
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            fontFamily = FontFamily.Monospace,
            color = SdsTextPrimary
        ),
        minLines = 8,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = SdsSlateAccent,
            unfocusedBorderColor = SdsBorderDefault,
            focusedContainerColor = SdsBgDefault,
            unfocusedContainerColor = SdsBgDefault,
            cursorColor = SdsSlateAccent
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ubol_custom_filters_input")
    )

    Button(
        onClick = {
            onSaveCustomFilters(draft)
            savedBanner = true
        },
        colors = ButtonDefaults.buttonColors(
            containerColor = SdsBrandPrimary,
            contentColor = SdsBrandOnPrimary
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("ubol_custom_filters_save_button")
    ) {
        Icon(imageVector = Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = if (savedBanner) "Rules applied" else "Apply custom filters")
    }
}

@Composable
private fun AboutTabContent(
    loadedRuleCount: Int,
    lastUpdateMs: Long,
    onOpenUpstreamRepo: () -> Unit
) {
    val lastUpdatedLabel = remember(lastUpdateMs) {
        if (lastUpdateMs <= 0L) "Bundled rulesets"
        else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(lastUpdateMs))
    }

    Surface(
        color = SdsBgDefault,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, SdsBorderDefault.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "uBlock Origin Lite (Built-in Engine)",
                style = MaterialTheme.typography.titleMedium,
                color = SdsTextPrimary
            )
            Text(
                text = "Rules loaded: $loadedRuleCount",
                style = MaterialTheme.typography.bodyMedium,
                color = SdsTextSecondary
            )
            Text(
                text = "Last list update: $lastUpdatedLabel",
                style = MaterialTheme.typography.bodyMedium,
                color = SdsTextSecondary
            )
            HorizontalDivider(
                color = SdsBorderDefault.copy(alpha = 0.45f),
                modifier = Modifier.padding(vertical = 4.dp)
            )
            Text(
                text = "Android WebView cannot run Chrome extension packages (chrome-extension://) directly, so Palladium integrates this native dashboard connected directly to the live declarative filtering engine.",
                style = MaterialTheme.typography.bodyMedium,
                color = SdsTextTertiary
            )
        }
    }

    OutlinedButton(
        onClick = onOpenUpstreamRepo,
        border = BorderStroke(1.dp, SdsBorderDefault),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("ubol_open_github_button")
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_open_in_new),
            contentDescription = null,
            tint = SdsTextPrimary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "View uBOL on GitHub",
            style = MaterialTheme.typography.labelLarge,
            color = SdsTextPrimary
        )
    }
}

@Composable
private fun StatColumn(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = SdsTextPrimary,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = SdsTextSecondary
        )
    }
}
