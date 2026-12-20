package com.example.ui.overlay

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.prefs.ALL_UBOL_RULESETS
import com.example.data.prefs.AppSettingsState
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShieldsDrawerSheet(
    visible: Boolean,
    isBrowsingWebApp: Boolean,
    blockedCount: Int,
    loadedRuleCount: Int,
    settings: AppSettingsState,
    isUpdatingFilters: Boolean,
    statusMessage: String?,
    onDismiss: () -> Unit,
    onReturnToLauncher: () -> Unit,
    onPinCurrentApp: () -> Unit,
    onToggleRuleset: (id: String, enabled: Boolean) -> Unit,
    onToggleTextLock: (Boolean) -> Unit,
    onToggleSensorFullscreen: (Boolean) -> Unit,
    onTogglePip: (Boolean) -> Unit,
    onUpdateFiltersFromGitHub: () -> Unit,
    onClearPageCache: () -> Unit
) {
    if (!visible) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SdsBgDefault,
        contentColor = SdsTextPrimary,
        scrimColor = SdsCanvas.copy(alpha = 0.72f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = SdsSlateAccent.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, SdsSlateAccent.copy(alpha = 0.4f))
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_shield),
                            contentDescription = stringResource(R.string.cd_shield_status),
                            tint = SdsSlateAccent,
                            modifier = Modifier
                                .padding(10.dp)
                                .size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.shields_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = SdsTextPrimary
                        )
                        Text(
                            text = stringResource(R.string.shields_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SdsTextSecondary
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("shields_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_close_shields),
                        tint = SdsTextSecondary
                    )
                }
            }

            if (isBrowsingWebApp) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onReturnToLauncher,
                        border = BorderStroke(1.dp, SdsBorderDefault),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("shields_return_launcher_button")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_launcher_grid),
                            contentDescription = null,
                            tint = SdsTextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_launcher),
                            style = MaterialTheme.typography.labelLarge,
                            color = SdsTextPrimary
                        )
                    }

                    OutlinedButton(
                        onClick = onPinCurrentApp,
                        border = BorderStroke(1.dp, SdsBorderDefault),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("shields_pin_shortcut_button")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_pin),
                            contentDescription = null,
                            tint = SdsSlateAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Pin Shortcut",
                            style = MaterialTheme.typography.labelLarge,
                            color = SdsTextPrimary
                        )
                    }
                }
            }

            // Live Blocked Counter Card (Figma SDS secondary surface)
            Surface(
                color = SdsBgSecondary,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, SdsBorderDefault.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(16.dp)
                ) {
                    Column {
                        Text(
                            text = blockedCount.toString(),
                            style = MaterialTheme.typography.headlineSmall,
                            color = SdsTextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.shields_blocked_label),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SdsTextSecondary
                        )
                    }
                    Surface(
                        color = SdsCanvas,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, SdsBorderDefault)
                    ) {
                        Text(
                            text = "$loadedRuleCount rules active",
                            style = MaterialTheme.typography.labelSmall,
                            color = SdsTextPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Action Buttons: GitHub Filter Update + Clear Page Cache
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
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
                        .weight(1f)
                        .height(48.dp)
                        .testTag("shields_update_filters_button")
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
                        text = stringResource(
                            if (isUpdatingFilters) R.string.shields_updating_filters else R.string.shields_update_filters
                        ),
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                OutlinedButton(
                    onClick = onClearPageCache,
                    border = BorderStroke(1.dp, SdsBorderDefault),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("shields_clear_cache_button")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_trash),
                        contentDescription = null,
                        tint = SdsTextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.shields_clear_cache),
                        style = MaterialTheme.typography.labelLarge,
                        color = SdsTextPrimary
                    )
                }
            }

            if (!statusMessage.isNullOrBlank()) {
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = SdsSlateAccent
                )
            }

            HorizontalDivider(color = SdsBorderDefault.copy(alpha = 0.5f))

            Text(
                text = "App & Player Experience",
                style = MaterialTheme.typography.titleMedium,
                color = SdsTextPrimary
            )

            ShieldToggleRow(
                iconRes = R.drawable.ic_lock,
                title = "Text-Selection & Menu Lock",
                subtitle = "Blocks accidental highlighting and browser menus outside inputs",
                checked = settings.textSelectionLockEnabled,
                onCheckedChange = onToggleTextLock,
                testTag = "toggle_text_selection_lock"
            )

            ShieldToggleRow(
                iconRes = R.drawable.ic_rotate,
                title = "Sensor Auto-Fullscreen",
                subtitle = "Rotates /watch/ video players into immersive landscape automatically",
                checked = settings.sensorFullscreenEnabled,
                onCheckedChange = onToggleSensorFullscreen,
                testTag = "toggle_sensor_fullscreen"
            )

            ShieldToggleRow(
                iconRes = R.drawable.ic_pip,
                title = "Picture-in-Picture",
                subtitle = "Keeps fullscreen video playing in a floating window on Home",
                checked = settings.pipEnabled,
                onCheckedChange = onTogglePip,
                testTag = "toggle_pip_mode"
            )

            HorizontalDivider(color = SdsBorderDefault.copy(alpha = 0.5f))

            Text(
                text = "uBlock Origin Lite Filter Lists",
                style = MaterialTheme.typography.titleMedium,
                color = SdsTextPrimary
            )

            ALL_UBOL_RULESETS.forEach { descriptor ->
                ShieldToggleRow(
                    iconRes = null,
                    title = descriptor.title,
                    subtitle = descriptor.description,
                    checked = settings.enabledRulesets[descriptor.id] == true,
                    onCheckedChange = { checked -> onToggleRuleset(descriptor.id, checked) },
                    testTag = "toggle_ruleset_${descriptor.id}"
                )
            }
        }
    }
}

@Composable
private fun ShieldToggleRow(
    iconRes: Int?,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = SdsTextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = SdsTextPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SdsTextTertiary
                )
            }
        }

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = SdsBrandOnPrimary,
                checkedTrackColor = SdsBrandPrimary,
                uncheckedThumbColor = SdsTextSecondary,
                uncheckedTrackColor = SdsCanvas,
                uncheckedBorderColor = SdsBorderDefault
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}
