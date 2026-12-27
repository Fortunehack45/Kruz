package com.kruz.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.ui.theme.LocalKruzPalette

data class KruzMenuAction(
    val label: String,
    val icon: ImageVector,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

/** X/Twitter-style compact floating popover card anchored to the three-dots trigger. */
@Composable
fun KruzMoreMenu(
    items: List<KruzMenuAction>,
    iconSize: Dp = 19.dp,
    tint: Color = LocalKruzPalette.current.inkMuted,
    modifier: Modifier = Modifier,
) {
    val p = LocalKruzPalette.current
    var open by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .clickable { open = true },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                KruzIcons.DotsThreeBold,
                contentDescription = "More options",
                tint = tint,
                modifier = Modifier.size(iconSize),
            )
        }

        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = p.bgSubtle,
            shape = RoundedCornerShape(14.dp),
            border = null,
            tonalElevation = 0.dp,
            shadowElevation = 10.dp,
            modifier = Modifier.widthIn(min = 236.dp),
        ) {
            items.forEachIndexed { idx, action ->
                val color = if (action.destructive) p.crimson else p.inkPrimary
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            open = false
                            action.onClick()
                        }
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    Icon(
                        action.icon,
                        contentDescription = null,
                        tint = color,
                        modifier = Modifier.size(17.dp),
                    )
                    Text(
                        action.label,
                        color = color,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (idx < items.lastIndex) {
                    HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                }
            }
        }
    }
}
