package com.example.ui.launcher

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.WebAppEntry
import com.example.ui.theme.SdsBorderSubtle
import com.example.ui.theme.SdsCanvas
import com.example.ui.theme.SdsGlowBottomRight
import com.example.ui.theme.SdsGlowTopLeft
import com.example.ui.theme.SdsTextPrimary
import com.example.ui.theme.SdsTextSecondary
import com.example.ui.theme.SdsTileGlass

@Composable
fun PalladiumLauncherScreen(
    webApps: List<WebAppEntry>,
    favicons: Map<String, Bitmap>,
    googleAvatarBitmap: Bitmap?,
    onOpenAccountSheet: () -> Unit,
    onOpenSettingsSheet: () -> Unit,
    onLaunchApp: (WebAppEntry) -> Unit,
    onLongPressApp: (WebAppEntry) -> Unit,
    onAddAppClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SdsCanvas)
    ) {
        // Atmospheric diffused dark slate-indigo glow matching reference launcher UI
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(color = SdsCanvas)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(SdsGlowTopLeft.copy(alpha = 0.62f), Color.Transparent),
                    center = Offset(size.width * 0.24f, size.height * 0.30f),
                    radius = size.width * 0.92f
                ),
                center = Offset(size.width * 0.24f, size.height * 0.30f),
                radius = size.width * 0.92f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(SdsGlowBottomRight.copy(alpha = 0.56f), Color.Transparent),
                    center = Offset(size.width * 0.80f, size.height * 0.66f),
                    radius = size.width * 0.95f
                ),
                center = Offset(size.width * 0.80f, size.height * 0.66f),
                radius = size.width * 0.95f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF1F222E).copy(alpha = 0.35f), Color.Transparent),
                    center = Offset(size.width * 0.50f, size.height * 0.08f),
                    radius = size.width * 0.7f
                ),
                center = Offset(size.width * 0.50f, size.height * 0.08f),
                radius = size.width * 0.7f
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Minimal Top Bar: Google DP Circle (top-left) + Outlined Settings Gear (top-right)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onOpenAccountSheet)
                        .testTag("launcher_account_avatar")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(SdsTileGlass)
                            .border(1.dp, SdsBorderSubtle, CircleShape)
                    ) {
                        if (googleAvatarBitmap != null) {
                            Image(
                                bitmap = googleAvatarBitmap.asImageBitmap(),
                                contentDescription = stringResource(R.string.cd_google_account),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_user),
                                contentDescription = stringResource(R.string.cd_google_account),
                                tint = SdsTextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onOpenSettingsSheet,
                    modifier = Modifier.testTag("launcher_settings_button")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_settings_outline),
                        contentDescription = stringResource(R.string.cd_settings),
                        tint = SdsTextPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            // Open atmospheric space pushing the web app grid into the lower thumb zone (matching reference)
            Spacer(modifier = Modifier.weight(1f))

            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = 12.dp,
                    bottom = 64.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(items = webApps, key = { it.id }) { entry ->
                    WebAppShortcutTile(
                        entry = entry,
                        favicon = favicons[entry.id],
                        onClick = { onLaunchApp(entry) },
                        onLongClick = { onLongPressApp(entry) }
                    )
                }

                item(key = "add_tile") {
                    AddShortcutTile(onClick = onAddAppClick)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WebAppShortcutTile(
    entry: WebAppEntry,
    favicon: Bitmap?,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(vertical = 4.dp)
            .testTag("webapp_tile_${entry.id}")
    ) {
        Surface(
            color = SdsTileGlass,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, SdsBorderSubtle),
            modifier = Modifier.size(58.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                if (favicon != null) {
                    Image(
                        bitmap = favicon.asImageBitmap(),
                        contentDescription = entry.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(entry.accentHex).copy(alpha = 0.22f))
                    ) {
                        Text(
                            text = entry.monogram,
                            style = MaterialTheme.typography.titleMedium,
                            color = SdsTextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(7.dp))

        Text(
            text = entry.name,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
            color = SdsTextPrimary.copy(alpha = 0.90f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun AddShortcutTile(
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
            .testTag("launcher_add_tile")
    ) {
        Surface(
            color = SdsTileGlass,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, SdsBorderSubtle),
            modifier = Modifier.size(58.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.launcher_add),
                    tint = SdsTextPrimary,
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(7.dp))

        Text(
            text = stringResource(R.string.launcher_add),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
            color = SdsTextPrimary.copy(alpha = 0.90f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}
