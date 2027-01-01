package com.kruz.app.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Shared form data returned by Create/Edit Community & Create/Edit Group Chat screens.
 */
data class EntityFormResult(
    val name: String,
    val slug: String,
    val description: String,
    val rules: List<String>,
    val isPrivateOrHidden: Boolean,
    val campus: String,
    val avatarBitmap: ImageBitmap?,
    val avatarBytes: ByteArray?,
    val bannerBitmap: ImageBitmap?,
    val bannerBytes: ByteArray?,
)

/**
 * Full-screen Kruz-styled Create / Edit Editor for both Communities (Squads) and Group Chats.
 * Includes interactive 3:1 Banner + 1:1 Avatar selection opening the X-style crop/adjust editor,
 * live k/ slug availability check for new communities, description, and numbered rules builder.
 */
@Composable
fun KruzEntityEditorScreen(
    modeTitle: String,
    ctaLabel: String,
    isCommunity: Boolean,
    isEdit: Boolean,
    initialName: String = "",
    initialSlug: String = "",
    initialDescription: String = "",
    initialRules: List<String> = emptyList(),
    initialAvatarUrl: String? = null,
    initialBannerUrl: String? = null,
    initialToggleValue: Boolean = false,
    initialCampus: String = "ALL",
    toggleLabel: String = if (isCommunity) "Private community" else "Public group",
    toggleSubtitle: String = if (isCommunity) "Only approved members can post" else "Discoverable in Join Groups",
    saving: Boolean = false,
    onPickCampusClick: (() -> Unit)? = null,
    onCancel: () -> Unit,
    onSubmit: (EntityFormResult) -> Unit,
) {
    val p = LocalKruzPalette.current
    var name by remember(initialName) { mutableStateOf(initialName) }
    var slugRaw by remember(initialSlug) { mutableStateOf(initialSlug.removePrefix("k/")) }
    var description by remember(initialDescription) { mutableStateOf(initialDescription) }
    var rules by remember(initialRules) { mutableStateOf(initialRules) }
    var ruleDraft by remember { mutableStateOf("") }
    var toggleValue by remember(initialToggleValue) { mutableStateOf(initialToggleValue) }
    var slugState by remember { mutableStateOf("idle") } // idle | checking | available | taken | invalid

    var avatarBmp by remember { mutableStateOf<ImageBitmap?>(null) }
    var avatarBytes by remember { mutableStateOf<ByteArray?>(null) }
    var bannerBmp by remember { mutableStateOf<ImageBitmap?>(null) }
    var bannerBytes by remember { mutableStateOf<ByteArray?>(null) }

    var pendingCropUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCropAspect by remember { mutableStateOf<KruzCropAspect?>(null) }

    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            pendingCropUri = uri
            pendingCropAspect = if (isCommunity) KruzCropAspect.AVATAR_CIRCLE else KruzCropAspect.AVATAR_SQUARE
        }
    }
    val bannerPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            pendingCropUri = uri
            pendingCropAspect = KruzCropAspect.BANNER_3_1
        }
    }

    val cleanSlug = slugRaw.lowercase().replace(Regex("[^a-z0-9_-]"), "").take(24)

    LaunchedEffect(cleanSlug, isCommunity, isEdit) {
        if (!isCommunity || isEdit) {
            slugState = "idle"
            return@LaunchedEffect
        }
        if (cleanSlug.isEmpty()) {
            slugState = "idle"
            return@LaunchedEffect
        }
        if (cleanSlug.length < 3) {
            slugState = "invalid"
            return@LaunchedEffect
        }
        slugState = "checking"
        delay(380)
        if (!KruzSupabaseClient.isSignedIn) {
            slugState = "available"
            return@LaunchedEffect
        }
        slugState = KruzSupabaseClient.checkCommunitySlugAvailable(cleanSlug)
            .fold(onSuccess = { if (it) "available" else "taken" }, onFailure = { "idle" })
    }

    val nameValid = name.trim().length >= 2
    val slugValid = !isCommunity || isEdit || (cleanSlug.length in 3..24 && slugState != "taken" && slugState != "checking")
    val canSubmit = nameValid && slugValid && !saving

    if (pendingCropUri != null && pendingCropAspect != null) {
        KruzImageCropperOverlay(
            sourceUri = pendingCropUri,
            aspect = pendingCropAspect!!,
            title = if (pendingCropAspect == KruzCropAspect.BANNER_3_1) "Adjust banner" else "Adjust photo",
            onCancel = {
                pendingCropUri = null
                pendingCropAspect = null
            },
            onApply = { result ->
                if (pendingCropAspect == KruzCropAspect.BANNER_3_1) {
                    bannerBmp = result.bitmap
                    bannerBytes = result.jpegBytes
                } else {
                    avatarBmp = result.bitmap
                    avatarBytes = result.jpegBytes
                }
                pendingCropUri = null
                pendingCropAspect = null
            },
        )
        return
    }

    Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
    KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize(), maxWidth = 680.dp) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgCanvas)
            .navigationBarsPadding(),
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(56.dp)
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Cancel",
                color = p.inkSecondary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.clickable(enabled = !saving, onClick = onCancel),
            )
            Text(
                modeTitle,
                color = p.inkPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.2).sp,
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (canSubmit) p.btnSolidBg else p.bgCard)
                    .clickable(enabled = canSubmit) {
                        val finalRules = rules.map { it.trim() }.filter { it.isNotEmpty() }.take(10)
                        onSubmit(
                            EntityFormResult(
                                name = name.trim(),
                                slug = if (isCommunity) "k/$cleanSlug" else "",
                                description = description.trim(),
                                rules = finalRules,
                                isPrivateOrHidden = toggleValue,
                                campus = initialCampus,
                                avatarBitmap = avatarBmp,
                                avatarBytes = avatarBytes,
                                bannerBitmap = bannerBmp,
                                bannerBytes = bannerBytes,
                            ),
                        )
                    }
                    .padding(horizontal = 16.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (saving) "Saving..." else ctaLabel,
                    color = if (canSubmit) p.btnSolidInk else p.inkMuted,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        val scrollState = rememberScrollState()
        val editorScope = rememberCoroutineScope()
        Column(
            modifier = Modifier
                .weight(1f)
                .kruzImeNavPadding()
                .verticalScroll(scrollState)
                .padding(bottom = 32.dp),
        ) {
            // Interactive 3:1 Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
                    .background(p.bgSubtle)
                    .clickable {
                        bannerPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
            ) {
                if (bannerBmp != null) {
                    Image(
                        bitmap = bannerBmp!!,
                        contentDescription = "Banner preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (!initialBannerUrl.isNullOrBlank()) {
                    KruzMediaImage(
                        resId = null,
                        url = initialBannerUrl,
                        contentDescription = "Banner preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    modifier = Modifier.fillMaxSize().background(Color(0x4D000000)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            modifier = Modifier.size(40.dp).clip(CircleShape).background(Color(0xB80C0C0E)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.CameraBold, contentDescription = "Pick banner", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        Text("Tap to add banner", color = Color.White.copy(alpha = 0.9f), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Overlapping 1:1 Avatar / Icon
            val iconShape = if (isCommunity) CircleShape else RoundedCornerShape(22.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .offset(y = (-38).dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier = Modifier
                        .size(78.dp)
                        .border(4.dp, p.bgCanvas, iconShape)
                        .clip(iconShape)
                        .background(p.bgCard)
                        .clickable {
                            avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                ) {
                    if (avatarBmp != null) {
                        Image(bitmap = avatarBmp!!, contentDescription = "Icon preview", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else if (!initialAvatarUrl.isNullOrBlank()) {
                        KruzMediaImage(resId = null, url = initialAvatarUrl, contentDescription = "Icon preview", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize().background(p.bgCard),
                        )
                    }
                    Box(
                        modifier = Modifier.fillMaxSize().background(Color(0x4A000000)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier.size(30.dp).clip(CircleShape).background(Color(0xB80C0C0E)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.CameraBold, contentDescription = "Pick photo", tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                    }
                }
                Text(
                    "Pinch & drag to adjust",
                    color = p.inkMuted,
                    fontSize = 11.5.sp,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
            }

            Column(
                modifier = Modifier.padding(horizontal = 16.dp).offset(y = (-20).dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Name field
                EntityInputCard(
                    label = if (isCommunity) "Community name" else "Group name",
                    counter = "${name.length}/${if (isCommunity) 36 else 40}",
                    value = name,
                    placeholder = if (isCommunity) "e.g. Lagos Rust Builders" else "e.g. Final Year Project",
                    onValueChange = { if (it.length <= if (isCommunity) 36 else 40) name = it },
                )

                // Slug field (Communities only, editable on create)
                if (isCommunity) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(p.bgSubtle)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Community handle", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            val statusText = when {
                                isEdit -> "Fixed"
                                slugState == "checking" -> "Checking..."
                                slugState == "available" -> "Available"
                                slugState == "taken" -> "Already taken"
                                slugState == "invalid" -> "Min 3 chars"
                                else -> "${cleanSlug.length}/24"
                            }
                            val statusColor = when (slugState) {
                                "available" -> p.emerald
                                "taken", "invalid" -> p.crimson
                                else -> p.inkMuted
                            }
                            Text(statusText, color = statusColor, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("k/", color = p.brand, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                            if (isEdit) {
                                Text(cleanSlug, color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            } else {
                                BasicTextField(
                                    value = slugRaw,
                                    onValueChange = { raw -> slugRaw = raw.lowercase().replace(Regex("[^a-z0-9_-]"), "").take(24) },
                                    singleLine = true,
                                    textStyle = TextStyle(color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                                    cursorBrush = SolidColor(p.brand),
                                    modifier = Modifier.weight(1f),
                                    decorationBox = { inner ->
                                        if (slugRaw.isEmpty()) Text("your-squad", color = p.inkMuted, fontSize = 15.sp)
                                        inner()
                                    },
                                )
                            }
                        }
                    }
                }

                // Description
                EntityInputCard(
                    label = "Description",
                    counter = "${description.length}/${if (isCommunity) 300 else 240}",
                    value = description,
                    placeholder = if (isCommunity) "What is this community about?" else "What is this group for?",
                    minLines = 3,
                    onValueChange = { if (it.length <= if (isCommunity) 300 else 240) description = it },
                )

                // Optional Campus scope selector
                if (isCommunity && onPickCampusClick != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(p.bgSubtle)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                            .clickable(onClick = onPickCampusClick)
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Campus scope", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(if (initialCampus == "ALL") "All Nigeria" else initialCampus, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Icon(KruzIcons.CaretRightBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(14.dp))
                    }
                }

                // Privacy / Visibility switch
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.bgSubtle)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(toggleLabel, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                        Text(toggleSubtitle, color = p.inkMuted, fontSize = 12.sp)
                    }
                    KruzSwitch(checked = toggleValue, onCheckedChange = { toggleValue = it })
                }

                // Rules Builder
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.bgSubtle)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (isCommunity) "Community rules" else "Group rules", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("${rules.size}/10", color = p.inkMuted, fontSize = 11.5.sp)
                    }
                    rules.forEachIndexed { idx, r ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(p.bgCard)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("${idx + 1}.", color = p.brand, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                            Text(r, color = p.inkPrimary, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                            Icon(
                                KruzIcons.XBold,
                                contentDescription = "Remove rule",
                                tint = p.inkMuted,
                                modifier = Modifier.size(14.dp).clickable {
                                    rules = rules.filterIndexed { i, _ -> i != idx }
                                },
                            )
                        }
                    }
                    if (rules.size < 10) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(p.bgCanvas)
                                .border(1.dp, p.borderHairline, RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BasicTextField(
                                value = ruleDraft,
                                onValueChange = { if (it.length <= 120) ruleDraft = it },
                                textStyle = TextStyle(color = p.inkPrimary, fontSize = 13.5.sp),
                                cursorBrush = SolidColor(p.brand),
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .onFocusChanged { f ->
                                        if (f.isFocused) {
                                            editorScope.launch {
                                                delay(220)
                                                scrollState.animateScrollTo(scrollState.maxValue)
                                            }
                                        }
                                    },
                                decorationBox = { inner ->
                                    if (ruleDraft.isEmpty()) Text("Add a rule (e.g. Stay respectful)", color = p.inkMuted, fontSize = 13.5.sp)
                                    inner()
                                },
                            )
                            Text(
                                "Add",
                                color = if (ruleDraft.trim().isNotEmpty()) p.brand else p.inkMuted,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.clickable(enabled = ruleDraft.trim().isNotEmpty()) {
                                    rules = rules + ruleDraft.trim()
                                    ruleDraft = ""
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(28.dp))
            }
        }
    }
    }
    }
}

@Composable
private fun EntityInputCard(
    label: String,
    counter: String = "",
    value: String,
    placeholder: String,
    minLines: Int = 1,
    onValueChange: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(p.bgSubtle)
            .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            if (counter.isNotEmpty()) Text(counter, color = p.inkMuted, fontSize = 11.5.sp)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = TextStyle(color = p.inkPrimary, fontSize = 15.sp, lineHeight = 20.sp),
            cursorBrush = SolidColor(p.brand),
            minLines = minLines,
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (value.isEmpty()) Text(placeholder, color = p.inkMuted, fontSize = 15.sp)
                inner()
            },
        )
    }
}
