package com.kruz.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.model.CampusInfo
import com.kruz.app.ui.theme.LocalKruzPalette

private val CAMPUS_MONO_COLORS = listOf(
    0xFFFF4F04L, 0xFF0F766EL, 0xFF0369A1L, 0xFFB45309L,
    0xFF4338CAL, 0xFF1D4ED8L, 0xFF7C3AEDL, 0xFF15803DL,
    0xFFC2410CL, 0xFFBE123CL, 0xFF334155L,
)

fun campusMonoColorHex(code: String): Long {
    val hash = kotlin.math.abs(code.hashCode())
    return CAMPUS_MONO_COLORS[hash % CAMPUS_MONO_COLORS.size]
}

fun campusMonogram(code: String, name: String): String {
    val clean = code.trim().uppercase().replace(Regex("[^A-Z0-9]"), "")
    if (clean.length >= 2) return clean.take(2)
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return if (words.size >= 2) "${words[0][0]}${words[1][0]}".uppercase() else clean.ifBlank { "NG" }.take(2)
}

/**
 * Clean rounded-square badge showing a verified official school crest/logo when available,
 * with crisp alphabet monogram fallback rendered seamlessly underneath so nothing ever looks blank.
 */
@Composable
fun KruzCampusLogoBadge(
    code: String,
    name: String,
    logoUrl: String = "",
    colorHex: Long = campusMonoColorHex(code),
    size: Dp = 38.dp,
) {
    val p = LocalKruzPalette.current
    val mono = remember(code, name) { campusMonogram(code, name) }
    val shape = RoundedCornerShape(size * 0.28f)
    val resolvedUrl = remember(code, logoUrl) {
        if (logoUrl.isBlank()) ""
        else if (logoUrl.contains("wikimedia.org", ignoreCase = true) && code.isNotBlank() && code != "ALL") {
            "https://kruz-production.up.railway.app/v1/campus-logo/${code.uppercase()}"
        } else {
            logoUrl
        }
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(if (resolvedUrl.isNotBlank()) Color.White else Color(colorHex))
            .then(
                if (resolvedUrl.isNotBlank()) {
                    Modifier.border(1.dp, p.borderHairline.copy(alpha = 0.7f), shape)
                } else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (resolvedUrl.isNotBlank()) {
            // Monogram stays softly underneath in case logo is loading or offline
            Text(
                text = mono,
                color = Color(0xFF4B5563),
                fontSize = (size.value * 0.31f).sp,
                fontWeight = FontWeight.ExtraBold,
            )
            KruzMediaImage(
                resId = null,
                url = resolvedUrl,
                contentDescription = name,
                contentScale = ContentScale.Fit,
                maxDecodeDim = 128,
                showPlaceholderBackground = false,
                modifier = Modifier.fillMaxSize().padding(3.dp),
            )
        } else {
            Text(
                text = mono,
                color = Color.White,
                fontSize = (size.value * 0.32f).sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
    }
}

/** Complete searchable Nigerian tertiary institutions directory (Universities, Polytechnics & Colleges of Education). */
@Composable
fun CampusPickerSheet(
    campuses: List<CampusInfo>,
    activeCampus: String,
    onSelect: (String) -> Unit,
    onClose: () -> Unit,
) {
    val p = LocalKruzPalette.current
    var query by remember { mutableStateOf("") }
    var instType by remember { mutableStateOf("All") } // "All" | "University" | "Polytechnic" | "College"
    var category by remember { mutableStateOf("All") } // "All" | "Federal" | "State" | "Private"

    val typeCounts = remember(campuses) {
        mapOf(
            "All" to campuses.count { !it.code.equals("ALL", ignoreCase = true) },
            "University" to campuses.count { it.institutionType == "University" },
            "Polytechnic" to campuses.count { it.institutionType == "Polytechnic" },
            "College" to campuses.count { it.institutionType == "College" },
        )
    }

    val filtered = remember(campuses, query, instType, category) {
        campuses.filter { c ->
            if (c.code.equals("ALL", ignoreCase = true)) {
                instType == "All" && category == "All" && query.isBlank()
            } else {
                val typeOk = instType == "All" || c.institutionType == instType
                val catOk = category == "All" || c.category == category
                val qOk = query.isBlank() ||
                    c.code.contains(query, ignoreCase = true) ||
                    c.fullName.contains(query, ignoreCase = true) ||
                    c.city.contains(query, ignoreCase = true) ||
                    c.category.contains(query, ignoreCase = true) ||
                    c.institutionType.contains(query, ignoreCase = true)
                typeOk && catOk && qOk
            }
        }
    }

    KruzDraggableSheet(
        defaultHeightFraction = 0.84f,
        maxDefaultHeightDp = 760.dp,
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
                        "${typeCounts["All"] ?: campuses.size}",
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
            verticalArrangement = Arrangement.spacedBy(8.dp),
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
                        if (query.isEmpty()) {
                            Text(
                                "Search school, acronym, or state...",
                                color = p.inkMuted,
                                fontSize = 13.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        inner()
                    },
                )
                if (query.isNotEmpty()) {
                    Icon(KruzIcons.XBold, contentDescription = "Clear", tint = p.inkMuted, modifier = Modifier.size(13.dp).clickable { query = "" })
                }
            }

            // Institution type chips
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(
                    "All" to "All (${typeCounts["All"] ?: 0})",
                    "University" to "Universities (${typeCounts["University"] ?: 0})",
                    "Polytechnic" to "Polytechnics (${typeCounts["Polytechnic"] ?: 0})",
                    "College" to "Colleges (${typeCounts["College"] ?: 0})",
                ).forEach { (key, label) ->
                    val active = instType == key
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
                            .clickable { instType = key }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            // Ownership chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("All", "Federal", "State", "Private").forEach { cat ->
                    val active = category == cat
                    Text(
                        if (cat == "All") "Any type" else cat,
                        color = if (active) KruzBrandOrange else p.inkMuted,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (active) KruzBrandOrange.copy(alpha = 0.14f) else p.bgSubtle)
                            .clickable { category = cat }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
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
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        KruzCampusLogoBadge(
                            code = c.code,
                            name = c.fullName,
                            logoUrl = c.logoUrl,
                            size = 38.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(c.code, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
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
                                if (c.institutionType != "All" && c.institutionType != "University") {
                                    Text(
                                        c.institutionType,
                                        color = p.inkMuted,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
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
                        Text("No institutions match \"$query\".", color = p.inkMuted, fontSize = 13.5.sp)
                    }
                }
            }
        }
    }
}
