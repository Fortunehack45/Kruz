package com.kruz.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.ui.theme.LocalKruzPalette
import com.kruz.app.update.KruzAppUpdateInfo
import com.kruz.app.update.KruzAppUpdater
import com.kruz.app.update.KruzUpdateState
import kotlin.math.roundToInt

/**
 * Matte Kruz modal sheet for in-app Direct APK updates.
 * Immediately returns on Google Play builds where KruzAppUpdater.isSupported is false.
 */
@Composable
fun KruzAppUpdateSheet(
    state: KruzUpdateState,
    onStartDownload: (KruzAppUpdateInfo) -> Unit,
    onInstallNow: (KruzAppUpdateInfo, String) -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onDismiss: (KruzAppUpdateInfo?) -> Unit,
) {
    if (!KruzAppUpdater.isSupported) return

    val info: KruzAppUpdateInfo? = when (state) {
        is KruzUpdateState.Available -> state.info
        is KruzUpdateState.Downloading -> state.info
        is KruzUpdateState.ReadyToInstall -> state.info
        is KruzUpdateState.NeedsInstallPermission -> state.info
        is KruzUpdateState.Error -> state.info
        else -> null
    }
    if (state !is KruzUpdateState.Error && info == null) return

    val isMandatory = info?.mandatory == true
    val p = LocalKruzPalette.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                if (!isMandatory && state !is KruzUpdateState.Downloading) {
                    onDismiss(info)
                }
            }
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(p.sheetBg)
                .border(1.dp, p.borderHairline, RoundedCornerShape(24.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.bgSubtle)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    KruzLogoMark(size = 24.dp)
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = when (state) {
                            is KruzUpdateState.Downloading -> "Downloading update..."
                            is KruzUpdateState.ReadyToInstall -> "Ready to install"
                            is KruzUpdateState.NeedsInstallPermission -> "Allow app installs"
                            is KruzUpdateState.Error -> "Update couldn't finish"
                            else -> "Update available"
                        },
                        color = p.inkPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.4).sp,
                    )
                    if (info != null) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(p.bgCard)
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                        ) {
                            Text(
                                "v${KruzAppUpdater.currentVersionName}  →  v${info.versionName}",
                                color = p.brand,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            if (info != null && info.releaseNotes.isNotBlank() && state !is KruzUpdateState.Error) {
                Text(
                    info.releaseNotes,
                    color = p.inkSecondary,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.bgSubtle)
                        .padding(12.dp),
                )
            }

            when (state) {
                is KruzUpdateState.Downloading -> {
                    val pct = (state.progress * 100f).roundToInt().coerceIn(0, 100)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape)
                                .background(p.bgCard),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(state.progress.coerceIn(0.03f, 1f))
                                    .clip(CircleShape)
                                    .background(p.brand),
                            )
                        }
                        Text(
                            "$pct% downloaded · Please keep Kruz open",
                            color = p.inkMuted,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                is KruzUpdateState.NeedsInstallPermission -> {
                    Text(
                        "Turn on \"Install unknown apps\" for Kruz so this update can finish installing.",
                        color = p.inkSecondary,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        UpdatePrimaryButton(label = "Allow app installs", onClick = onOpenPermissionSettings)
                        UpdateSecondaryButton(
                            label = "I've allowed it — Install",
                            onClick = { onInstallNow(state.info, state.filePath) },
                        )
                    }
                }

                is KruzUpdateState.ReadyToInstall -> {
                    Text(
                        "The update is downloaded and verified. Tap below to install it.",
                        color = p.inkSecondary,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                    )
                    UpdatePrimaryButton(
                        label = "Install now",
                        onClick = { onInstallNow(state.info, state.filePath) },
                    )
                }

                is KruzUpdateState.Error -> {
                    Text(
                        state.message,
                        color = p.crimson,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                    )
                    if (state.info != null) {
                        UpdatePrimaryButton(
                            label = "Try again",
                            onClick = { onStartDownload(state.info) },
                        )
                    }
                }

                is KruzUpdateState.Available -> {
                    UpdatePrimaryButton(
                        label = "Download & update",
                        onClick = { onStartDownload(state.info) },
                    )
                }

                else -> {}
            }

            if (!isMandatory && state !is KruzUpdateState.Downloading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(CircleShape)
                        .clickable { onDismiss(info) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "Not now",
                        color = p.inkMuted,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdatePrimaryButton(
    label: String,
    onClick: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(CircleShape)
            .background(p.brand)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun UpdateSecondaryButton(
    label: String,
    onClick: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(CircleShape)
            .background(p.bgCard)
            .border(1.dp, p.borderHairline, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}
