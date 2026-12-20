package com.example.ui.overlay

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.SdsBgDefault
import com.example.ui.theme.SdsBrandOnPrimary
import com.example.ui.theme.SdsBrandPrimary
import com.example.ui.theme.SdsSlateAccent
import com.example.ui.theme.SdsTextPrimary
import com.example.ui.theme.SdsTextSecondary

@Composable
fun ExternalLinkDialog(
    url: String?,
    onConfirmOpen: (String) -> Unit,
    onDismiss: () -> Unit
) {
    if (url == null) return

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SdsBgDefault,
        icon = {
            Icon(
                painter = painterResource(R.drawable.ic_open_in_new),
                contentDescription = null,
                tint = SdsSlateAccent,
                modifier = Modifier.size(22.dp)
            )
        },
        title = {
            Text(
                text = stringResource(R.string.external_link_title),
                style = MaterialTheme.typography.titleLarge,
                color = SdsTextPrimary
            )
        },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.external_link_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = SdsTextSecondary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = url,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SdsTextPrimary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmOpen(url) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = SdsBrandPrimary,
                    contentColor = SdsBrandOnPrimary
                ),
                modifier = Modifier.testTag("external_link_confirm_button")
            ) {
                Text(text = stringResource(R.string.external_link_open))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("external_link_cancel_button")
            ) {
                Text(
                    text = stringResource(R.string.external_link_cancel),
                    color = SdsTextSecondary
                )
            }
        }
    )
}
