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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.CommunityFlairItem
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.launch

val KRUZ_FLAIR_SWATCHES = listOf(
    "#FF4F04", // Kruz brand orange
    "#E11D48", // Crimson (Content Share)
    "#2563EB", // Royal blue (Discussion)
    "#16A34A", // Emerald (Showcase)
    "#7C3AED", // Violet (Question)
    "#D97706", // Amber
    "#0D9488", // Teal
    "#475569", // Slate
    "#FACC15", // Yellow (use dark text)
    "#18181B", // Obsidian
)

@Composable
fun KruzFlairPill(
    name: String,
    bgColorHex: String?,
    textColorHex: String?,
    emoji: String? = null,
    modOnly: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val p = LocalKruzPalette.current
    val bg = parseHexColorOr(bgColorHex, p.bgCard)
    val fg = parseHexColorOr(textColorHex, if (bgColorHex.isNullOrBlank()) p.inkSecondary else Color.White)
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 3.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (!emoji.isNullOrBlank()) {
            Text(emoji, fontSize = 11.sp)
        }
        Text(
            name,
            color = fg,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (modOnly) {
            Icon(KruzIcons.LockSimpleFill, contentDescription = "Mods only", tint = fg.copy(alpha = 0.85f), modifier = Modifier.size(10.dp))
        }
    }
}

@Composable
fun KruzFlairPickerDialog(
    communitySlug: String,
    flairs: List<CommunityFlairItem>,
    selectedFlairId: String?,
    requirePostFlair: Boolean,
    isAdmin: Boolean,
    onSelect: (CommunityFlairItem?) -> Unit,
    onOpenManage: () -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val selectable = remember(flairs, isAdmin) {
        flairs.filter { !it.modOnly || isAdmin }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(p.bgSubtle)
                    .border(1.dp, p.borderHairline, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .clickable(enabled = false) {}
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("Add tag for $communitySlug", color = p.inkPrimary, fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold)
                        if (requirePostFlair) {
                            Text("Required by community rules", color = p.brand, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (isAdmin) {
                            Text(
                                "+ Manage",
                                color = p.brand,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(p.brand.copy(alpha = 0.14f))
                                    .clickable {
                                        onDismiss()
                                        onOpenManage()
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                        Box(
                            modifier = Modifier.size(30.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onDismiss),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(14.dp))
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline)
                if (selectable.isEmpty()) {
                    Text(
                        if (isAdmin) "No tags yet. Tap + Manage to create post tags for $communitySlug."
                        else "No tags configured for $communitySlug yet.",
                        color = p.inkMuted,
                        fontSize = 13.5.sp,
                        modifier = Modifier.padding(vertical = 18.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!requirePostFlair) {
                            item(key = "none") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (selectedFlairId == null) p.bgCard else Color.Transparent)
                                        .clickable {
                                            onSelect(null)
                                            onDismiss()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("No tag", color = p.inkSecondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    if (selectedFlairId == null) Icon(KruzIcons.CheckBold, contentDescription = null, tint = p.brand, modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                        items(selectable, key = { it.id }) { flair ->
                            val isSel = flair.id == selectedFlairId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isSel) p.bgCard else Color.Transparent)
                                    .clickable {
                                        onSelect(flair)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                KruzFlairPill(
                                    name = flair.name,
                                    bgColorHex = flair.bgColor,
                                    textColorHex = flair.textColor,
                                    emoji = flair.emoji,
                                    modOnly = flair.modOnly,
                                )
                                if (isSel) {
                                    Icon(KruzIcons.CheckBold, contentDescription = "Selected", tint = p.brand, modifier = Modifier.size(15.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun KruzManageFlairsDialog(
    communitySlug: String,
    initialFlairs: List<CommunityFlairItem>,
    initialRequirePostFlair: Boolean,
    onUpdated: (List<CommunityFlairItem>, Boolean) -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    var flairs by remember(communitySlug, initialFlairs) { mutableStateOf(initialFlairs) }
    var requireFlair by remember(communitySlug, initialRequirePostFlair) { mutableStateOf(initialRequirePostFlair) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var nameInput by remember { mutableStateOf("") }
    var selectedBg by remember { mutableStateOf(KRUZ_FLAIR_SWATCHES.first()) }
    var useDarkText by remember { mutableStateOf(false) }
    var modOnly by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    fun resetForm() {
        editingId = null
        nameInput = ""
        selectedBg = KRUZ_FLAIR_SWATCHES.first()
        useDarkText = false
        modOnly = false
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .fillMaxHeight(0.86f)
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(p.bgCanvas)
                    .border(1.dp, p.borderHairline, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .clickable(enabled = false) {}
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("Manage post tags", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                        Text(communitySlug, color = p.inkMuted, fontSize = 12.5.sp)
                    }
                    Box(
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(14.dp))
                    }
                }

                // Require post tag toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.bgSubtle)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Require post tag", color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("Members must pick a tag before posting in $communitySlug.", color = p.inkMuted, fontSize = 12.sp)
                    }
                    KruzSwitch(
                        checked = requireFlair,
                        onCheckedChange = { next ->
                            requireFlair = next
                            scope.launch {
                                KruzSupabaseClient.setCommunityFlairSettings(communitySlug, next)
                                    .onSuccess {
                                        onUpdated(flairs, next)
                                        onToast(if (next) "Post tags are now required" else "Post tags are now optional")
                                    }
                                    .onFailure {
                                        requireFlair = !next
                                        onToast(it.message ?: "Could not update tag setting")
                                    }
                            }
                        },
                    )
                }

                // Create / edit tag form
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(p.bgSubtle)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (editingId == null) "New tag" else "Edit tag", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                        KruzFlairPill(
                            name = nameInput.trim().ifBlank { "Tag preview" },
                            bgColorHex = selectedBg,
                            textColorHex = if (useDarkText) "#111827" else "#FFFFFF",
                            modOnly = modOnly,
                        )
                    }
                    BasicTextField(
                        value = nameInput,
                        onValueChange = { if (it.length <= 32) nameInput = it },
                        singleLine = true,
                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold),
                        cursorBrush = SolidColor(p.brand),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(p.bgCanvas)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        decorationBox = { inner ->
                            if (nameInput.isEmpty()) Text("Tag name (e.g. Showcase, Help, Meme)", color = p.inkMuted, fontSize = 14.sp)
                            inner()
                        },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        KRUZ_FLAIR_SWATCHES.forEach { hex ->
                            val active = selectedBg.equals(hex, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(parseHexColorOr(hex, p.brand))
                                    .border(if (active) 2.5.dp else 1.dp, if (active) p.inkPrimary else Color.Transparent, CircleShape)
                                    .clickable {
                                        selectedBg = hex
                                        useDarkText = hex.equals("#FACC15", ignoreCase = true)
                                    },
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (useDarkText) "Dark text" else "Light text",
                                color = p.inkSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(p.bgCard)
                                    .clickable { useDarkText = !useDarkText }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                            Text(
                                if (modOnly) "Mods only: ON" else "Mods only: OFF",
                                color = if (modOnly) p.brand else p.inkSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (modOnly) p.brand.copy(alpha = 0.14f) else p.bgCard)
                                    .clickable { modOnly = !modOnly }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (editingId != null) {
                                Text("Cancel", color = p.inkMuted, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { resetForm() })
                            }
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (nameInput.trim().isNotEmpty() && !saving) p.brand else p.bgCard)
                                    .clickable(enabled = nameInput.trim().isNotEmpty() && !saving) {
                                        val cleanName = nameInput.trim()
                                        val fg = if (useDarkText) "#111827" else "#FFFFFF"
                                        saving = true
                                        scope.launch {
                                            val curEdit = editingId
                                            val res = if (curEdit == null) {
                                                KruzSupabaseClient.createCommunityFlair(communitySlug, cleanName, selectedBg, fg, null, modOnly)
                                            } else {
                                                KruzSupabaseClient.updateCommunityFlair(curEdit, cleanName, selectedBg, fg, null, modOnly)
                                            }
                                            res.onSuccess { saved ->
                                                flairs = if (curEdit == null) flairs + saved else flairs.map { if (it.id == saved.id) saved else it }
                                                onUpdated(flairs, requireFlair)
                                                resetForm()
                                                onToast(if (curEdit == null) "Tag created" else "Tag updated")
                                            }.onFailure {
                                                onToast(it.message ?: "Could not save tag")
                                            }
                                            saving = false
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                            ) {
                                if (saving) {
                                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                                } else {
                                    Text(if (editingId == null) "Add tag" else "Save", color = if (nameInput.trim().isNotEmpty()) Color.White else p.inkMuted, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // Existing tags list
                Text("CURRENT TAGS (${flairs.size}/30)", color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.5.sp)
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(flairs, key = { it.id }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            KruzFlairPill(
                                name = item.name,
                                bgColorHex = item.bgColor,
                                textColorHex = item.textColor,
                                emoji = item.emoji,
                                modOnly = item.modOnly,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "Edit",
                                    color = p.brand,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable {
                                        editingId = item.id
                                        nameInput = item.name
                                        selectedBg = item.bgColor
                                        useDarkText = item.textColor.equals("#111827", ignoreCase = true) || item.textColor.equals("#000000", ignoreCase = true)
                                        modOnly = item.modOnly
                                    },
                                )
                                Text(
                                    "Delete",
                                    color = p.crimson,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable {
                                        scope.launch {
                                            KruzSupabaseClient.deleteCommunityFlair(item.id)
                                                .onSuccess {
                                                    flairs = flairs.filterNot { it.id == item.id }
                                                    if (editingId == item.id) resetForm()
                                                    onUpdated(flairs, requireFlair)
                                                    onToast("Tag deleted")
                                                }
                                                .onFailure { onToast(it.message ?: "Could not delete tag") }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
