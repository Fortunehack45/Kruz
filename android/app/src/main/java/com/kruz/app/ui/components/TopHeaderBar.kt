package com.kruz.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.R
import com.kruz.app.model.KruzTab
import com.kruz.app.ui.theme.KruzFontFamily
import com.kruz.app.ui.theme.LocalKruzPalette

/** Kruz Breathe 56dp borderless editorial header with exact Phosphor icons. */
@Composable
fun TopHeaderBar(
    activeTab: KruzTab,
    unreadNotifs: Int = 3,
    isSquareAvatar: Boolean = false,
    isScrolled: Boolean = false,
    @DrawableRes userAvatarRes: Int? = null,
    userAvatarUrl: String? = null,
    userInitials: String = "K",
    onOpenDrawer: () -> Unit,
    onCompose: () -> Unit,
    onSearch: () -> Unit = {},
    onRightAction: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val edgeAlpha by animateFloatAsState(
        targetValue = if (isScrolled) 1f else 0f,
        animationSpec = tween(180),
        label = "topBarEdgeFade",
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(p.bgCanvas)
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
            when (activeTab) {
                KruzTab.PULSE -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    KruzLogoMark(size = 22.dp)
                    Text(
                        text = buildAnnotatedString {
                            append("kruz")
                            withStyle(SpanStyle(color = p.brand)) { append(".") }
                        },
                        color = p.inkPrimary,
                        fontFamily = KruzFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 23.sp,
                        letterSpacing = (-1.1).sp,
                    )
                }
                KruzTab.SQUADS -> Text(
                    text = "Squads",
                    color = p.inkPrimary,
                    fontFamily = KruzFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 21.sp,
                    letterSpacing = (-0.6).sp,
                )
                else -> Text(
                    text = "Messages",
                    color = p.inkPrimary,
                    fontFamily = KruzFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 21.sp,
                    letterSpacing = (-0.6).sp,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                when (activeTab) {
                    KruzTab.PULSE -> {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(p.bgCard)
                                .clickable(onClick = onSearch),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                KruzIcons.MagnifyingGlassBold,
                                contentDescription = "Search Kruz",
                                tint = p.inkPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(p.bgCard)
                                .clickable(onClick = onCompose),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                KruzIcons.PlusBold,
                                contentDescription = "Create post",
                                tint = p.inkPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(p.bgCard)
                                .clickable(onClick = onRightAction),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier.size(20.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    KruzIcons.Bell,
                                    contentDescription = "Notifications",
                                    tint = p.inkPrimary,
                                    modifier = Modifier.size(18.dp),
                                )
                                if (unreadNotifs > 0) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .offset(x = 1.dp, y = (-1).dp)
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(p.brand)
                                            .border(1.5.dp, p.bgCard, CircleShape),
                                    )
                                }
                            }
                        }
                    }
                    KruzTab.SQUADS -> {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(p.bgCard)
                                .clickable(onClick = onCompose),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                KruzIcons.PlusBold,
                                contentDescription = "Create thread",
                                tint = p.inkPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(p.bgCard)
                                .clickable(onClick = onRightAction),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                KruzIcons.MagnifyingGlassBold,
                                contentDescription = "Search communities",
                                tint = p.inkPrimary,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(p.bgCard)
                                .clickable(onClick = onCompose),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                KruzIcons.PlusBold,
                                contentDescription = "New post",
                                tint = p.inkPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.clickable(onClick = onOpenDrawer)) {
                    KruzAvatar(
                        initials = userInitials.ifBlank { "K" },
                        colorHex = 0xFF2E323B,
                        drawableRes = userAvatarRes,
                        avatarUrl = userAvatarUrl,
                        isSelfAvatar = true,
                        size = 34.dp,
                        isSquare = isSquareAvatar,
                    )
                }
            }
        }
        }
        // Scroll-only C1-continuous 12-stop non-linear eased 22dp edge scrim (zero step, zero Mach banding)
        if (edgeAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .graphicsLayer { alpha = edgeAlpha }
                    .background(
                        Brush.verticalGradient(
                            0.000f to p.bgCanvas.copy(alpha = 1.000f),
                            0.190f to p.bgCanvas.copy(alpha = 0.738f),
                            0.340f to p.bgCanvas.copy(alpha = 0.541f),
                            0.470f to p.bgCanvas.copy(alpha = 0.382f),
                            0.565f to p.bgCanvas.copy(alpha = 0.278f),
                            0.650f to p.bgCanvas.copy(alpha = 0.194f),
                            0.730f to p.bgCanvas.copy(alpha = 0.126f),
                            0.802f to p.bgCanvas.copy(alpha = 0.075f),
                            0.861f to p.bgCanvas.copy(alpha = 0.042f),
                            0.910f to p.bgCanvas.copy(alpha = 0.021f),
                            0.952f to p.bgCanvas.copy(alpha = 0.008f),
                            0.982f to p.bgCanvas.copy(alpha = 0.002f),
                            1.000f to Color.Transparent,
                        ),
                    ),
            )
        }
    }
}
