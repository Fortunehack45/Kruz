package com.kruz.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.model.CampusInfo
import com.kruz.app.ui.theme.LocalKruzPalette

/** Clean searchable Nigerian universities directory (Federal, State, and Private) with zero bottom dead space. */
@Composable
fun CampusPickerSheet(
    campuses: List<CampusInfo>,
    activeCampus: String,
    onSelect: (String) -> Unit,
    onClose: () -> Unit,
) {
    val p = LocalKruzPalette.current
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("All") }

    val counts = remember(campuses) {
        mapOf(
            "All" to campuses.count { !it.code.equals("ALL", ignoreCase = true) },
            "Federal" to campuses.count { it.category == "Federal" },
            "State" to campuses.count { it.category == "State" },
            "Private" to campuses.count { it.category == "Private" },
        )
    }

    val filtered = remember(campuses, query, category) {
        campuses.filter { c ->
            val catOk = category == "All" || c.category == category
            val qOk = query.isBlank() ||
                c.code.contains(query, ignoreCase = true) ||
                c.fullName.contains(query, ignoreCase = true) ||
                c.city.contains(query, ignoreCase = true) ||
                c.category.contains(query, ignoreCase = true)
            catOk && qOk
        }
    }

    KruzDraggableSheet(
        defaultHeightFraction = 0.80f,
        maxDefaultHeightDp = 720.dp,
        expandedHeightFraction = 0.94f,
        allowExpand = true,
        sheetBg = p.bgCanvas,
        topCornerRadius = 22.dp,
        onDismiss = onClose,
        headerContent = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(KruzIcons.MapPin, contentDescription = null, tint = p.inkPrimary, modifier = Modifier.size(17.dp))
                    Text("Switch campus", color = p.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "${counts["All"] ?: campuses.size}",
                        color = p.inkMuted,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.bgSubtle)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(18.dp).clickable(onClick = onClose))
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(CircleShape)
                    .background(p.bgSubtle)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(KruzIcons.MagnifyingGlassBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(15.dp))
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                    cursorBrush = SolidColor(p.brand),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (query.isEmpty()) Text("Search university, acronym, or state...", color = p.inkMuted, fontSize = 13.5.sp)
                        inner()
                    },
                )
                if (query.isNotEmpty()) {
                    Icon(KruzIcons.XBold, contentDescription = "Clear", tint = p.inkMuted, modifier = Modifier.size(13.dp).clickable { query = "" })
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("All", "Federal", "State", "Private").forEach { cat ->
                    val active = category == cat
                    val label = if (cat == "All") "All (${counts[cat] ?: 0})" else "$cat (${counts[cat] ?: 0})"
                    Text(
                        label,
                        color = if (active) p.btnSolidInk else p.inkSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (active) p.btnSolidBg else p.bgSubtle)
                            .clickable { category = cat }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 10.dp),
        ) {
            items(filtered, key = { it.code }) { c ->
                val selected = c.code == activeCampus
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(c.code); onClose() }
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(c.code, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                if (c.studentsCount.isNotBlank()) {
                                    Text(c.studentsCount, color = p.inkMuted, fontSize = 11.5.sp)
                                }
                                if (c.category != "All") {
                                    Text(
                                        c.category,
                                        color = if (c.category == "Private") p.brand else p.inkSecondary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (c.category == "Private") p.brand.copy(alpha = 0.12f) else p.bgSubtle)
                                            .padding(horizontal = 6.dp, vertical = 1.5.dp),
                                    )
                                }
                            }
                            Text(
                                "${c.fullName} · ${c.city}",
                                color = p.inkSecondary,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (selected) {
                            Icon(KruzIcons.CheckBold, contentDescription = "Selected", tint = p.brand, modifier = Modifier.size(17.dp))
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                }
            }
            if (filtered.isEmpty()) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text("No universities match \"$query\".", color = p.inkMuted, fontSize = 13.5.sp)
                    }
                }
            }
        }
    }
}
