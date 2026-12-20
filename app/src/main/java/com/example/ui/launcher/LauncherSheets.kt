package com.example.ui.launcher

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.WebAppEntry
import com.example.data.model.normalizeWebAppUrl
import com.example.data.prefs.GoogleAccountState
import com.example.ui.theme.SdsBgDefault
import com.example.ui.theme.SdsBgSecondary
import com.example.ui.theme.SdsBorderDefault
import com.example.ui.theme.SdsBorderSubtle
import com.example.ui.theme.SdsBrandOnPrimary
import com.example.ui.theme.SdsBrandPrimary
import com.example.ui.theme.SdsCanvas
import com.example.ui.theme.SdsDanger
import com.example.ui.theme.SdsSlateAccent
import com.example.ui.theme.SdsTextPrimary
import com.example.ui.theme.SdsTextSecondary
import com.example.ui.theme.SdsTextTertiary

private val ACCENT_SWATCHES = listOf(
    0xFF7B93C4L,
    0xFFE50914L,
    0xFF14AE5CL,
    0xFF359FEDL,
    0xFF9747FFL,
    0xFFF2994AL
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddOrEditWebAppSheet(
    visible: Boolean,
    editingEntry: WebAppEntry?,
    onDismiss: () -> Unit,
    onSave: (name: String, normalizedUrl: String, accentHex: Long, pinToHome: Boolean) -> Unit
) {
    if (!visible) return

    var name by remember(editingEntry) { mutableStateOf(editingEntry?.name.orEmpty()) }
    var urlInput by remember(editingEntry) { mutableStateOf(editingEntry?.url.orEmpty()) }
    var selectedAccent by remember(editingEntry) {
        mutableStateOf(editingEntry?.accentHex ?: ACCENT_SWATCHES.first())
    }
    var pinToHome by remember(editingEntry) { mutableStateOf(editingEntry == null) }
    var errorText by remember(editingEntry) { mutableStateOf<String?>(null) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val invalidUrlMsg = stringResource(R.string.error_invalid_url)
    val emptyNameMsg = stringResource(R.string.error_empty_name)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SdsBgDefault,
        contentColor = SdsTextPrimary,
        scrimColor = SdsCanvas.copy(alpha = 0.72f)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = stringResource(
                    if (editingEntry == null) R.string.add_app_title else R.string.edit_app_title
                ),
                style = MaterialTheme.typography.titleLarge,
                color = SdsTextPrimary
            )

            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    errorText = null
                },
                label = { Text(stringResource(R.string.field_app_name)) },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SdsBrandPrimary,
                    unfocusedBorderColor = SdsBorderDefault,
                    focusedTextColor = SdsTextPrimary,
                    unfocusedTextColor = SdsTextPrimary,
                    focusedLabelColor = SdsTextPrimary,
                    unfocusedLabelColor = SdsTextSecondary,
                    focusedContainerColor = SdsBgSecondary,
                    unfocusedContainerColor = SdsBgSecondary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("add_app_name_input")
            )

            OutlinedTextField(
                value = urlInput,
                onValueChange = {
                    urlInput = it
                    errorText = null
                },
                label = { Text(stringResource(R.string.field_app_url)) },
                placeholder = { Text("https://example.com", color = SdsTextTertiary) },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SdsBrandPrimary,
                    unfocusedBorderColor = SdsBorderDefault,
                    focusedTextColor = SdsTextPrimary,
                    unfocusedTextColor = SdsTextPrimary,
                    focusedLabelColor = SdsTextPrimary,
                    unfocusedLabelColor = SdsTextSecondary,
                    focusedContainerColor = SdsBgSecondary,
                    unfocusedContainerColor = SdsBgSecondary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("add_app_url_input")
            )

            // Fallback monogram accent picker
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ACCENT_SWATCHES.forEach { hex ->
                    val isSelected = hex == selectedAccent
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable { selectedAccent = hex },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (isSelected) 2.5.dp else 1.dp,
                                    color = if (isSelected) SdsTextPrimary else SdsBorderSubtle,
                                    shape = CircleShape
                                )
                        )
                    }
                }
            }

            if (editingEntry == null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.field_pin_shortcut),
                        style = MaterialTheme.typography.bodyLarge,
                        color = SdsTextPrimary
                    )
                    Switch(
                        checked = pinToHome,
                        onCheckedChange = { pinToHome = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = SdsBrandOnPrimary,
                            checkedTrackColor = SdsBrandPrimary,
                            uncheckedThumbColor = SdsTextSecondary,
                            uncheckedTrackColor = SdsBgSecondary,
                            uncheckedBorderColor = SdsBorderDefault
                        ),
                        modifier = Modifier.testTag("add_app_pin_toggle")
                    )
                }
            }

            if (errorText != null) {
                Text(
                    text = errorText!!,
                    style = MaterialTheme.typography.labelSmall,
                    color = SdsDanger
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    border = BorderStroke(1.dp, SdsBorderDefault),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text(stringResource(R.string.action_cancel), color = SdsTextPrimary)
                }

                Button(
                    onClick = {
                        val trimmedName = name.trim()
                        val normalized = normalizeWebAppUrl(urlInput)
                        when {
                            trimmedName.isEmpty() -> errorText = emptyNameMsg
                            normalized == null -> errorText = invalidUrlMsg
                            else -> onSave(trimmedName, normalized, selectedAccent, pinToHome)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SdsBrandPrimary,
                        contentColor = SdsBrandOnPrimary
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("add_app_save_button")
                ) {
                    Text(
                        stringResource(
                            if (editingEntry == null) R.string.action_add else R.string.action_save
                        )
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebAppOptionsSheet(
    entry: WebAppEntry?,
    favicon: Bitmap?,
    onDismiss: () -> Unit,
    onOpen: (WebAppEntry) -> Unit,
    onPinToHome: (WebAppEntry) -> Unit,
    onEdit: (WebAppEntry) -> Unit,
    onRemove: (WebAppEntry) -> Unit
) {
    if (entry == null) return

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SdsBgDefault,
        contentColor = SdsTextPrimary,
        scrimColor = SdsCanvas.copy(alpha = 0.72f)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(bottom = 12.dp)
            ) {
                Surface(
                    color = SdsBgSecondary,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, SdsBorderSubtle),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (favicon != null) {
                            Image(
                                bitmap = favicon.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(26.dp)
                            )
                        } else {
                            Text(
                                text = entry.monogram,
                                style = MaterialTheme.typography.titleMedium,
                                color = SdsTextPrimary
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = SdsTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = entry.host,
                        style = MaterialTheme.typography.bodyMedium,
                        color = SdsTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(color = SdsBorderDefault.copy(alpha = 0.5f))

            OptionRow(
                label = stringResource(R.string.action_open),
                iconRes = R.drawable.ic_open_in_new,
                tint = SdsTextPrimary,
                onClick = { onOpen(entry) }
            )
            OptionRow(
                label = stringResource(R.string.action_pin_shortcut),
                iconRes = R.drawable.ic_pin,
                tint = SdsSlateAccent,
                onClick = { onPinToHome(entry) }
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onEdit(entry) }
                    .padding(horizontal = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = null,
                    tint = SdsTextPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.action_edit),
                    style = MaterialTheme.typography.bodyLarge,
                    color = SdsTextPrimary
                )
            }
            OptionRow(
                label = stringResource(R.string.action_remove),
                iconRes = R.drawable.ic_trash,
                tint = SdsDanger,
                onClick = { onRemove(entry) }
            )
        }
    }
}

@Composable
private fun OptionRow(
    label: String,
    iconRes: Int,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp)
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = tint
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoogleAccountSheet(
    visible: Boolean,
    account: GoogleAccountState,
    avatarBitmap: Bitmap?,
    onDismiss: () -> Unit,
    onSignInWithGoogle: () -> Unit,
    onSyncAvatar: () -> Unit,
    onSignOut: () -> Unit
) {
    if (!visible) return

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SdsBgDefault,
        contentColor = SdsTextPrimary,
        scrimColor = SdsCanvas.copy(alpha = 0.72f)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(SdsBgSecondary)
                        .border(1.dp, SdsBorderSubtle, CircleShape)
                ) {
                    if (avatarBitmap != null) {
                        Image(
                            bitmap = avatarBitmap.asImageBitmap(),
                            contentDescription = stringResource(R.string.cd_google_account),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_user),
                            contentDescription = null,
                            tint = SdsTextSecondary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = account.displayName ?: stringResource(R.string.account_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = SdsTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = account.email ?: stringResource(R.string.account_subtitle_signed_out),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SdsTextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (account.isSignedIn) {
                OutlinedButton(
                    onClick = onSyncAvatar,
                    border = BorderStroke(1.dp, SdsBorderDefault),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("account_sync_dp_button")
                ) {
                    Text(stringResource(R.string.account_sync_dp), color = SdsTextPrimary)
                }

                TextButton(
                    onClick = onSignOut,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .testTag("account_sign_out_button")
                ) {
                    Text(stringResource(R.string.account_sign_out), color = SdsDanger)
                }
            } else {
                Button(
                    onClick = onSignInWithGoogle,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SdsBrandPrimary,
                        contentColor = SdsBrandOnPrimary
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("account_sign_in_button")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_globe),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.account_sign_in))
                }
            }
        }
    }
}
