package com.kruz.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.model.KruzTab
import com.kruz.app.ui.theme.LocalKruzPalette

/** Kruz Breathe 60dp borderless bottom bar with exact 1:1 Phosphor icons and soft pill indicator. */
@Composable
fun BottomTabBar(
    activeTab: KruzTab,
    unreadMessages: Int,
    onSelectTab: (KruzTab) -> Unit,
) {
    val p = LocalKruzPalette.current
    val isFullBleedDark = activeTab == KruzTab.REELS || activeTab == KruzTab.VIBE
    val barBg = if (isFullBleedDark) Color.Black else p.bgCanvas

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(barBg)
            .navigationBarsPadding(),
    ) {
        if (isFullBleedDark) {
            HorizontalDivider(thickness = 1.dp, color = Color(0x14FFFFFF))
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(60.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KruzTab.entries.forEach { tab ->
                val active = activeTab == tab
                val icon = when (tab) {
                    KruzTab.PULSE -> if (active) KruzIcons.HouseFill else KruzIcons.House
                    KruzTab.SQUADS -> if (active) KruzIcons.UsersThreeFill else KruzIcons.UsersThree
                    KruzTab.VIBE -> if (active) KruzIcons.VideoCameraFill else KruzIcons.VideoCamera
                    KruzTab.REELS -> if (active) KruzIcons.PlayCircleFill else KruzIcons.PlayCircle
                    KruzTab.CHAT -> if (active) KruzIcons.ChatCircleFill else KruzIcons.ChatCircle
                }
                val tint = when {
                    active && isFullBleedDark -> Color.White
                    active -> p.inkPrimary
                    isFullBleedDark -> Color(0x99FFFFFF)
                    else -> p.inkMuted
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onSelectTab(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier.size(28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            Icon(
                                icon,
                                contentDescription = tab.label,
                                tint = tint,
                                modifier = Modifier.size(22.dp),
                            )
                            if (tab == KruzTab.CHAT && unreadMessages > 0) {
                                Box(
                                    modifier = Modifier
                                        .offset(x = 11.dp, y = (-5).dp)
                                        .clip(CircleShape)
                                        .background(p.brand)
                                        .border(1.5.dp, barBg, CircleShape)
                                        .padding(horizontal = 4.dp, vertical = 0.5.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (unreadMessages > 99) "99+" else "$unreadMessages",
                                        color = Color.White,
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        color = tint,
                        fontSize = 10.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}
