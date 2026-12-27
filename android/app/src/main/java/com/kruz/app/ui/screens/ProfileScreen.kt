package com.kruz.app.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.kruz.app.R
import com.kruz.app.core.KruzRustEngine
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.PostMarketAssetItem
import com.kruz.app.model.PulsePostItem
import com.kruz.app.model.ReelCardItem
import com.kruz.app.model.SquadThreadItem
import com.kruz.app.model.SubscriptionTier
import com.kruz.app.ui.components.CampusPickerSheet
import com.kruz.app.ui.components.KruzAffiliateBadge
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzCropAspect
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzImageCropperOverlay
import com.kruz.app.ui.components.LocalUserAvatarBitmap
import com.kruz.app.ui.components.LocalUserBannerBitmap
import com.kruz.app.ui.components.KruzMarketPill
import com.kruz.app.ui.components.KruzMediaGrid
import com.kruz.app.ui.components.LocalOpenInAppBrowser
import com.kruz.app.ui.components.KruzMenuAction
import com.kruz.app.ui.components.KruzMoreMenu
import com.kruz.app.ui.components.KruzPullToRefreshOverlay
import com.kruz.app.ui.components.KruzRichText
import com.kruz.app.ui.components.KzCoinMark
import com.kruz.app.ui.components.MediaFrame
import com.kruz.app.ui.components.VerifiedAccountSheet
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.components.kruzImeNavPadding
import com.kruz.app.ui.theme.DesignTokens
import com.kruz.app.ui.theme.LocalKruzPalette
import java.util.Locale

private val LEVEL_OPTIONS = listOf("100L", "200L", "300L", "400L", "500L")

/** Kruz Breathe Profile Screen + Full-Screen X-Style Edit Profile Page (exact Phosphor icons). */
@Composable
fun ProfileScreen(
    campus: String,
    posts: List<PulsePostItem>,
    savedPosts: List<PulsePostItem> = emptyList(),
    userName: String = "",
    handle: String = "",
    isSelf: Boolean = true,
    userBio: String = "",
    userDept: String = "",
    userLevel: String = "",
    userLocation: String = "",
    userWebsite: String = "",
    @DrawableRes userBannerRes: Int? = null,
    userBannerUrl: String? = null,
    @DrawableRes userAvatarRes: Int? = null,
    userAvatarUrl: String? = null,
    joinedDate: String = "",
    verifiedSince: String = "",
    followingCount: Int = 0,
    followersCount: Int = 0,
    karmaCount: Int = 0,
    isSquareAvatar: Boolean = false,
    onPickAvatarUri: (Uri) -> Unit = {},
    onPickAvatarCropped: (ImageBitmap, ByteArray) -> Unit = { _, _ -> },
    onPickBannerCropped: (ImageBitmap, ByteArray) -> Unit = { _, _ -> },
    allPosts: List<PulsePostItem> = emptyList(),
    squads: List<SquadThreadItem> = emptyList(),
    reels: List<ReelCardItem> = emptyList(),
    marketAssets: List<PostMarketAssetItem> = emptyList(),
    kzBalance: Double = 0.0,
    pinnedPostId: String? = null,
    subscriptionTier: SubscriptionTier = SubscriptionTier.FREE,
    affiliatedOrg: String? = null,
    initialTab: Int = 0,
    initialEditOpen: Boolean = false,
    onOpenSquad: (String) -> Unit = {},
    onOpenReels: () -> Unit = {},
    initialVerifiedSheetOpen: Boolean = false,
    initialAboutOpen: Boolean = false,
    initialConnectionsTab: String? = null,
    onOpenPremium: () -> Unit = {},
    onOpenMarketAsset: (String) -> Unit = {},
    bottomNavBar: (@Composable () -> Unit)? = null,
    onUpdateProfile: (String, String, String, String, String, String, String, Int?, Int?, Boolean) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onUpdateHandle: (String) -> Unit = {},
    onOpenPost: (String) -> Unit = {},
    onToggleLike: (String) -> Unit = {},
    onToggleRepost: (String) -> Unit = {},
    onToggleBookmark: (String) -> Unit = {},
    onTogglePinPost: (String) -> Unit = {},
    onDeletePost: (String) -> Unit = {},
    onOpenPostMarket: (PulsePostItem) -> Unit = {},
    onOpenRepostMenu: (PulsePostItem) -> Unit = {},
    onMessageUser: () -> Unit = {},
    onToast: (String) -> Unit = {},
    onBack: () -> Unit,
) {
    val p = LocalKruzPalette.current
    var tab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var editOpen by remember(initialEditOpen) { mutableStateOf(initialEditOpen && isSelf) }
    var showVerifiedSheet by remember(initialVerifiedSheetOpen) { mutableStateOf(initialVerifiedSheetOpen) }
    var showAboutAccount by remember(initialAboutOpen) { mutableStateOf(initialAboutOpen) }
    var connectionsTab by remember(initialConnectionsTab) { mutableStateOf(initialConnectionsTab) }
    var followedHandles by remember { mutableStateOf(emptySet<String>()) }
    var isFollowing by remember { mutableStateOf(false) }

    BackHandler(enabled = editOpen || showVerifiedSheet || showAboutAccount || connectionsTab != null) {
        when {
            showVerifiedSheet -> showVerifiedSheet = false
            showAboutAccount -> showAboutAccount = false
            connectionsTab != null -> connectionsTab = null
            else -> editOpen = false
        }
    }

    var editName by remember(userName) { mutableStateOf(userName) }
    var editHandle by remember(handle) { mutableStateOf(handle) }
    var handleState by remember { mutableStateOf("current") } // current | checking | available | taken | invalid
    var editBio by remember(userBio) { mutableStateOf(userBio) }
    var editCampus by remember(campus) { mutableStateOf(campus) }
    var showEditCampusPicker by remember { mutableStateOf(false) }
    var editDept by remember(userDept) { mutableStateOf(userDept) }
    var editLevel by remember(userLevel) { mutableStateOf(userLevel) }
    var editLocation by remember(userLocation) { mutableStateOf(userLocation) }
    var editWebsite by remember(userWebsite) { mutableStateOf(userWebsite) }
    var editBanner by remember(userBannerRes) { mutableStateOf(userBannerRes) }
    var editAvatar by remember(userAvatarRes) { mutableStateOf(userAvatarRes) }
    var editSquare by remember(isSquareAvatar, subscriptionTier) { mutableStateOf(isSquareAvatar && subscriptionTier.isOrg) }

    var pendingCropUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCropAspect by remember { mutableStateOf<KruzCropAspect?>(null) }
    var pendingAvatarBmp by remember { mutableStateOf<ImageBitmap?>(null) }
    var pendingAvatarBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingBannerBmp by remember { mutableStateOf<ImageBitmap?>(null) }
    var pendingBannerBytes by remember { mutableStateOf<ByteArray?>(null) }

    val cleanEditHandle = editHandle.trim().lowercase().replace(Regex("[^a-z0-9_]"), "").take(24)
    LaunchedEffect(cleanEditHandle, handle, editOpen) {
        if (!editOpen) return@LaunchedEffect
        if (cleanEditHandle == handle.lowercase()) {
            handleState = "current"
            return@LaunchedEffect
        }
        if (cleanEditHandle.length < 3) {
            handleState = "invalid"
            return@LaunchedEffect
        }
        handleState = "checking"
        delay(360)
        if (!KruzSupabaseClient.isSignedIn) {
            handleState = "available"
            return@LaunchedEffect
        }
        handleState = KruzSupabaseClient.checkHandleAvailable(cleanEditHandle)
            .fold(onSuccess = { if (it) "available" else "taken" }, onFailure = { "current" })
    }

    val orgAffiliates = remember(subscriptionTier, allPosts, userName, handle) {
        if (!subscriptionTier.isOrg) emptyList()
        else allPosts
            .filter { pItem ->
                val aff = pItem.affiliatedOrg?.trim().orEmpty()
                aff.isNotBlank() && (aff.equals(userName, ignoreCase = true) || aff.equals(handle, ignoreCase = true))
            }
            .distinctBy { it.handle }
    }
    val tabs = remember(isSelf, orgAffiliates.size) {
        buildList {
            add("Posts")
            if (orgAffiliates.isNotEmpty()) add("Affiliates")
            add("Squads")
            add("Reels")
            add("Reposts")
            add("Replies")
            if (isSelf) add("Likes")
            add("KZ")
        }
    }
    val activeTabLabel = tabs.getOrElse(tab) { "Posts" }
    val profileInitials = userName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase()
        .ifBlank { handle.take(2).uppercase().ifBlank { "K" } }
    val bannerPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            pendingCropUri = uri
            pendingCropAspect = KruzCropAspect.BANNER_3_1
        }
    }
    val profilePhotoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            pendingCropUri = uri
            pendingCropAspect = if (editSquare) KruzCropAspect.AVATAR_SQUARE else KruzCropAspect.AVATAR_CIRCLE
        }
    }

    if (editOpen && pendingCropUri != null && pendingCropAspect != null) {
        KruzImageCropperOverlay(
            sourceUri = pendingCropUri,
            aspect = pendingCropAspect!!,
            title = if (pendingCropAspect == KruzCropAspect.BANNER_3_1) "Adjust banner" else "Adjust photo",
            onCancel = {
                pendingCropUri = null
                pendingCropAspect = null
            },
            onApply = { cropped ->
                if (pendingCropAspect == KruzCropAspect.BANNER_3_1) {
                    pendingBannerBmp = cropped.bitmap
                    pendingBannerBytes = cropped.jpegBytes
                } else {
                    pendingAvatarBmp = cropped.bitmap
                    pendingAvatarBytes = cropped.jpegBytes
                }
                pendingCropUri = null
                pendingCropAspect = null
            },
        )
        return
    }

    // Full-Screen X-Style Edit Profile Page (NOT floating dialog/sheet)
    if (editOpen) {
        val canSaveProfile = handleState != "taken" && handleState != "invalid" && handleState != "checking"
        val userPickedBannerBmp = pendingBannerBmp ?: LocalUserBannerBitmap.current
        val userPickedBmp = pendingAvatarBmp ?: LocalUserAvatarBitmap.current

        Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(p.bgCanvas)
                    .navigationBarsPadding(),
            ) {
                Column(modifier = Modifier.fillMaxWidth().background(p.bgCanvas).statusBarsPadding()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Cancel",
                            color = p.inkSecondary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.clickable { editOpen = false },
                        )
                        Text(
                            "Edit profile",
                            color = p.inkPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "Save",
                            color = if (canSaveProfile) p.btnSolidInk else p.inkMuted,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (canSaveProfile) p.btnSolidBg else p.bgCard)
                                .clickable(enabled = canSaveProfile) {
                                    if (pendingAvatarBmp != null && pendingAvatarBytes != null) {
                                        onPickAvatarCropped(pendingAvatarBmp!!, pendingAvatarBytes!!)
                                    }
                                    if (pendingBannerBmp != null && pendingBannerBytes != null) {
                                        onPickBannerCropped(pendingBannerBmp!!, pendingBannerBytes!!)
                                    }
                                    if (cleanEditHandle.length >= 3 && cleanEditHandle != handle.lowercase()) {
                                        onUpdateHandle(cleanEditHandle)
                                    }
                                    onUpdateProfile(
                                        editName.trim().ifBlank { userName },
                                        editBio.trim(),
                                        editCampus,
                                        editDept.trim().ifBlank { userDept },
                                        editLevel,
                                        editLocation.trim(),
                                        editWebsite.trim(),
                                        editBanner,
                                        editAvatar,
                                        if (subscriptionTier.isOrg) editSquare else false,
                                    )
                                    editOpen = false
                                }
                                .padding(horizontal = 16.dp, vertical = 7.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .kruzImeNavPadding()
                        .padding(bottom = 28.dp),
                ) {
                    // Editable 3:1 cover banner with X-style crop/adjust
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(144.dp)
                            .background(p.bgSubtle)
                            .clickable {
                                bannerPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                    ) {
                        if (userPickedBannerBmp != null) {
                            Image(
                                bitmap = userPickedBannerBmp,
                                contentDescription = "Change cover photo",
                                contentScale = ContentScale.Crop,
                                alpha = 0.78f,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else if (!userBannerUrl.isNullOrBlank() || editBanner != null) {
                            com.kruz.app.ui.components.KruzMediaImage(
                                resId = editBanner,
                                url = userBannerUrl,
                                contentDescription = "Change cover photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Box(
                            modifier = Modifier.fillMaxSize().background(Color(0x47000000)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.offset(y = (-8).dp),
                            ) {
                                Box(
                                    modifier = Modifier.size(44.dp).clip(CircleShape).background(Color(0xB80C0C0E)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(KruzIcons.CameraBold, contentDescription = "Change banner", tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                                Text("Tap to adjust banner", color = Color.White.copy(alpha = 0.92f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    // Editable overlapping avatar + Circle/Square toggle pills
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .offset(y = (-42).dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        val avatarShape = if (editSquare) RoundedCornerShape(22.dp) else CircleShape
                        Box(
                            modifier = Modifier
                                .size(84.dp)
                                .border(4.dp, p.bgCanvas, avatarShape)
                                .clip(avatarShape)
                                .background(p.bgSubtle)
                                .clickable {
                                    profilePhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                        ) {
                            if (userPickedBmp != null) {
                                Image(
                                    bitmap = userPickedBmp,
                                    contentDescription = "Change avatar",
                                    contentScale = ContentScale.Crop,
                                    alpha = 0.82f,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else if (!userAvatarUrl.isNullOrBlank() || editAvatar != null) {
                                com.kruz.app.ui.components.KruzMediaImage(
                                    resId = editAvatar,
                                    url = userAvatarUrl,
                                    contentDescription = "Change avatar",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Box(modifier = Modifier.fillMaxSize().background(p.bgCard), contentAlignment = Alignment.Center) {
                                    Text(profileInitials, color = p.inkPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                            Box(
                                modifier = Modifier.fillMaxSize().background(Color(0x47000000)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier.size(34.dp).clip(CircleShape).background(Color(0xB80C0C0E)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(KruzIcons.CameraBold, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                }
                            }
                        }

                        if (subscriptionTier.isOrg) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                                listOf(false to "Circle", true to "Square").forEach { (sq, label) ->
                                    val active = editSquare == sq
                                    Text(
                                        label,
                                        color = if (active) p.btnSolidInk else p.inkSecondary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (active) p.btnSolidBg else p.bgCard)
                                            .clickable { editSquare = sq }
                                            .padding(horizontal = 13.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Clean X-style form fields inside Kruz matte rounded groups
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp).offset(y = (-24).dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        EditFieldCard(
                            label = "Name",
                            counter = "${editName.length}/16",
                            value = editName,
                            placeholder = "Add your name",
                            onValueChange = { if (it.length <= 16) editName = it },
                        )

                        // Editable Username (@handle) with live availability check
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
                                Text("Username", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                val hLabel = when (handleState) {
                                    "checking" -> "Checking..."
                                    "available" -> "Available"
                                    "taken" -> "Already taken"
                                    "invalid" -> "Min 3 chars"
                                    else -> "Current"
                                }
                                val hColor = when (handleState) {
                                    "available" -> p.emerald
                                    "taken", "invalid" -> p.crimson
                                    else -> p.inkMuted
                                }
                                Text(hLabel, color = hColor, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("@", color = p.brand, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                                BasicTextField(
                                    value = editHandle,
                                    onValueChange = { raw ->
                                        editHandle = raw.lowercase().replace(Regex("[^a-z0-9_]"), "").take(24)
                                    },
                                    singleLine = true,
                                    textStyle = TextStyle(color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                                    cursorBrush = SolidColor(p.brand),
                                    modifier = Modifier.weight(1f),
                                    decorationBox = { inner ->
                                        if (editHandle.isEmpty()) Text("username", color = p.inkMuted, fontSize = 15.sp)
                                        inner()
                                    },
                                )
                            }
                        }

                        EditFieldCard(
                            label = "Bio",
                            counter = "${editBio.length}/160",
                            value = editBio,
                            placeholder = "Add a bio to your profile",
                            minLines = 3,
                            onValueChange = { if (it.length <= 160) editBio = it },
                        )

                        // Campus selector opening full 264-university CampusPickerSheet
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                                .clickable { showEditCampusPicker = true }
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Campus", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text(editCampus.ifBlank { "Choose your university" }, color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                            Icon(KruzIcons.CaretRightBold, contentDescription = "Pick campus", tint = p.inkMuted, modifier = Modifier.size(14.dp))
                        }

                        EditFieldCard(
                            label = "Department",
                            value = editDept,
                            placeholder = "e.g. Computer Science",
                            onValueChange = { editDept = it },
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Level", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                LEVEL_OPTIONS.forEach { lvl ->
                                    val active = editLevel == lvl
                                    Text(
                                        lvl,
                                        color = if (active) p.btnSolidInk else p.inkSecondary,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (active) p.btnSolidBg else p.bgCard)
                                            .clickable { editLevel = lvl }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }

                        EditFieldCard(
                            label = "Location",
                            value = editLocation,
                            placeholder = "e.g. Lagos, Nigeria",
                            onValueChange = { editLocation = it },
                        )

                        EditFieldCard(
                            label = "Website",
                            value = editWebsite,
                            placeholder = "Add your link",
                            onValueChange = { editWebsite = it },
                        )
                    }
                }
            }

            if (showEditCampusPicker) {
                CampusPickerSheet(
                    campuses = com.kruz.app.model.KruzConfig.campusDirectory,
                    activeCampus = editCampus,
                    onSelect = { c ->
                        editCampus = c
                        showEditCampusPicker = false
                    },
                    onClose = { showEditCampusPicker = false },
                )
            }
        }
        return
    }

    // Full-Screen X-Style "About this account" Page (Kruz style)
    if (showAboutAccount) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(p.bgCanvas)
                .navigationBarsPadding(),
        ) {
            Column(modifier = Modifier.fillMaxWidth().background(p.bgCanvas).statusBarsPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .clickable { showAboutAccount = false },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                    }
                    Text(
                        "About this account",
                        color = p.inkPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.3).sp,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(p.bgSubtle)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    KruzAvatar(
                        initials = profileInitials,
                        colorHex = 0xFF2E323B,
                        drawableRes = userAvatarRes,
                        avatarUrl = userAvatarUrl,
                        isSelfAvatar = isSelf,
                        size = 52.dp,
                        isSquare = isSquareAvatar,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(userName, color = p.inkPrimary, fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold)
                            if (subscriptionTier != SubscriptionTier.FREE) {
                                VerifiedBadge(size = 15.dp, isOrg = subscriptionTier.isOrg, isGov = subscriptionTier.isGov)
                            }
                        }
                        Text("@$handle", color = p.inkMuted, fontSize = 13.5.sp)
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(p.bgSubtle)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    AboutAccountRow(KruzIcons.CalendarBlank, "Date joined", "March 2026")
                    Box(Modifier.fillMaxWidth().height(1.dp).background(p.borderHairline))
                    AboutAccountRow(KruzIcons.MapPin, "Account based in", userLocation.ifBlank { "Lagos, Nigeria" })
                    Box(Modifier.fillMaxWidth().height(1.dp).background(p.borderHairline))
                    AboutAccountRow(KruzIcons.Phone, "Connected via", "Kruz for Android")
                    Box(Modifier.fillMaxWidth().height(1.dp).background(p.borderHairline))
                    AboutAccountRow(KruzIcons.Clock, "Username changes", "0 changes · Never renamed")
                    Box(Modifier.fillMaxWidth().height(1.dp).background(p.borderHairline))
                    AboutAccountRow(KruzIcons.GraduationCap, "Campus verification", "$campus · $userDept · $userLevel")
                    Box(Modifier.fillMaxWidth().height(1.dp).background(p.borderHairline))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showAboutAccount = false
                                onOpenPremium()
                            }
                            .padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            modifier = Modifier.size(36.dp).clip(CircleShape).background(p.bgCard),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.ShieldCheckFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(18.dp))
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Subscription & Verification", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Text(subscriptionTier.label, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Icon(KruzIcons.CaretRightBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(14.dp))
                    }
                }

                Text(
                    "To help keep Kruz transparent, account details such as join date, region, and app platform are shown based on recent verified campus activity and account settings.",
                    color = p.inkMuted,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
        return
    }

    // Full-Screen X-Style Connections Page (Following / Followers / Verified / Karma)
    val activeConnTab = connectionsTab
    if (activeConnTab != null) {
        val connTabs = listOf("Followers", "Following", "Verified", "Karma")
        val directory = remember(allPosts, posts) {
            (allPosts + posts)
                .distinctBy { it.handle }
                .filter { it.handle.isNotBlank() && it.handle != handle }
                .map { pItem ->
                    ProfileConnectionEntry(
                        name = pItem.authorName,
                        handle = pItem.handle,
                        initials = pItem.initials,
                        colorHex = pItem.accentHex,
                        avatarRes = pItem.avatarRes,
                        bio = "${pItem.campus} on Kruz",
                        verified = pItem.verified,
                        isOrg = pItem.isSquareAvatar,
                        isGov = pItem.isGov,
                    )
                }
        }
        val filteredPeople = when (activeConnTab) {
            "Following" -> directory.filter { followedHandles.contains(it.handle) }
            "Verified" -> directory.filter { it.verified }
            else -> directory
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(p.bgCanvas)
                .navigationBarsPadding(),
        ) {
            Column(modifier = Modifier.fillMaxWidth().background(p.bgCanvas).statusBarsPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .clickable { connectionsTab = null },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                    }
                    Column {
                        Text(userName, color = p.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                        Text("@$handle", color = p.inkMuted, fontSize = 12.sp)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    connTabs.forEach { tLabel ->
                        val active = activeConnTab == tLabel
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(CircleShape)
                                .background(if (active) p.btnSolidBg else p.bgCard)
                                .clickable { connectionsTab = tLabel },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                tLabel,
                                color = if (active) p.btnSolidInk else p.inkSecondary,
                                fontSize = 12.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            if (activeConnTab == "Karma") {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(p.bgSubtle)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("Total Karma", color = p.inkMuted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text("1,920", color = p.inkPrimary, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp)
                        Text("Top 6% of contributors at $campus", color = p.brand, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(p.bgSubtle)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        AboutAccountRow(KruzIcons.ChatCircle, "Pulse & Squads Posts", "1,180 karma")
                        Box(Modifier.fillMaxWidth().height(1.dp).background(p.borderHairline))
                        AboutAccountRow(KruzIcons.ArrowUpBold, "Upvoted Replies & Threads", "540 karma")
                        Box(Modifier.fillMaxWidth().height(1.dp).background(p.borderHairline))
                        AboutAccountRow(KruzIcons.SparkleFill, "Helpful Campus Answers", "200 karma")
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filteredPeople, key = { it.handle }) { person ->
                        val isFol = followedHandles.contains(person.handle)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                                .padding(14.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            KruzAvatar(person.initials, person.colorHex, person.avatarRes, size = 44.dp, isSquare = person.isOrg)
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(person.name, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (person.verified) VerifiedBadge(size = 13.5.dp, isOrg = person.isOrg, isGov = person.isGov)
                                }
                                Text("@${person.handle}", color = p.inkMuted, fontSize = 12.5.sp)
                                Text(person.bio, color = p.inkSecondary, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                if (isFol) "Following" else "Follow",
                                color = if (isFol) p.inkPrimary else p.btnSolidInk,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (isFol) p.bgCard else p.btnSolidBg)
                                    .clickable {
                                        followedHandles = if (isFol) followedHandles - person.handle else followedHandles + person.handle
                                        onToast(if (isFol) "Unfollowed @${person.handle}" else "Following @${person.handle}")
                                    }
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            }
        }
        return
    }

    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val statusTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val headerTotalPx = with(density) { (statusTopDp + 56.dp).toPx() }
    val collapsePx = with(density) { 100.dp.toPx() }
    var navBarHeightPx by remember { mutableFloatStateOf(with(density) { (navBottomDp + 60.dp).toPx() }) }
    val navHideFraction = remember { Animatable(0f) }

    val profileNavNestedScroll = remember(bottomNavBar, navBarHeightPx, listState) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (bottomNavBar != null && consumed.y != 0f) {
                    val range = navBarHeightPx.coerceAtLeast(1f)
                    val next = (navHideFraction.value - consumed.y / range).coerceIn(0f, 1f)
                    scope.launch { navHideFraction.snapTo(next) }
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (bottomNavBar != null) {
                    val canScroll = listState.canScrollForward || listState.canScrollBackward
                    val target = if (canScroll && navHideFraction.value >= 0.45f) 1f else 0f
                    navHideFraction.animateTo(target, tween(180, easing = FastOutSlowInEasing))
                }
                return Velocity.Zero
            }
        }
    }

    val scrollPx by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat()
            else collapsePx
        }
    }
    val collapseProgress by remember { derivedStateOf { (scrollPx / collapsePx).coerceIn(0f, 1f) } }
    val headerAlpha by remember { derivedStateOf { ((collapseProgress - 0.15f) / 0.7f).coerceIn(0f, 1f) } }
    val titleAlpha by remember { derivedStateOf { ((collapseProgress - 0.45f) / 0.45f).coerceIn(0f, 1f) } }
    val tabsPinned by remember {
        derivedStateOf {
            val tabInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "profile_tabs" }
            when {
                tabInfo != null -> tabInfo.offset <= headerTotalPx - 2f
                else -> listState.firstVisibleItemIndex >= 2
            }
        }
    }
    val topFadeAlpha by remember {
        derivedStateOf {
            if (tabsPinned) 1f else ((headerAlpha - 0.3f) / 0.7f).coerceIn(0f, 1f)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgCanvas)
            .nestedScroll(profileNavNestedScroll),
    ) {
        KruzPullToRefreshOverlay(
            topOffsetDp = 64.dp,
            onRefresh = { onToast("Profile refreshed") },
            modifier = Modifier.fillMaxSize(),
        ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().background(p.bgCanvas),
            contentPadding = PaddingValues(bottom = if (bottomNavBar != null) navBottomDp + 84.dp else 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "profile_header") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Parallax cover banner (top bar icons float in sticky overlay above)
                    val mainBannerBmp = if (isSelf) LocalUserBannerBitmap.current else null
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(156.dp)
                            .clipToBounds()
                            .background(p.bgSubtle),
                    ) {
                        if (mainBannerBmp != null) {
                            Image(
                                bitmap = mainBannerBmp,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { translationY = scrollPx * 0.42f },
                            )
                        } else if (userBannerRes != null || !userBannerUrl.isNullOrBlank()) {
                            com.kruz.app.ui.components.KruzMediaImage(
                                resId = userBannerRes,
                                url = userBannerUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { translationY = scrollPx * 0.42f },
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.14f + collapseProgress * 0.46f)),
                        )
                    }

                    // Decoupled avatar + action button row (clean 12dp breathing gap below banner)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .padding(horizontal = 16.dp),
                    ) {
                        val effectiveSquare = isSquareAvatar && subscriptionTier.isOrg
                        val avatarShape = if (effectiveSquare) RoundedCornerShape(20.dp) else CircleShape
                        val avatarScale = 1f - 0.42f * collapseProgress
                        val avatarAlpha = (1f - ((collapseProgress - 0.72f) / 0.28f).coerceIn(0f, 1f))
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                                .offset(y = (-40).dp)
                                .size(88.dp)
                                .graphicsLayer {
                                    scaleX = avatarScale
                                    scaleY = avatarScale
                                    transformOrigin = TransformOrigin(0f, 1f)
                                    alpha = avatarAlpha
                                }
                                .background(p.bgCanvas, avatarShape)
                                .border(4.dp, p.bgCanvas, avatarShape)
                                .padding(4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            KruzAvatar(
                                initials = profileInitials,
                                colorHex = 0xFF2E323B,
                                drawableRes = userAvatarRes,
                                avatarUrl = userAvatarUrl,
                                isSelfAvatar = isSelf,
                                size = 80.dp,
                                isSquare = effectiveSquare,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 12.dp),
                        ) {
                            if (isSelf) {
                                Text(
                                    "Edit profile",
                                    color = p.inkPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(p.bgCard)
                                        .clickable { editOpen = true }
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    var notifyPosts by remember(handle) { mutableStateOf(false) }
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(if (notifyPosts) p.brand.copy(alpha = 0.16f) else p.bgCard)
                                            .clickable {
                                                notifyPosts = !notifyPosts
                                                onToast(if (notifyPosts) "Post notifications on for @$handle" else "Post notifications off")
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            KruzIcons.Bell,
                                            contentDescription = "Post notifications",
                                            tint = if (notifyPosts) p.brand else p.inkPrimary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    Text(
                                        "Message",
                                        color = p.inkPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.bgCard)
                                            .clickable(onClick = onMessageUser)
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                    )
                                    Text(
                                        if (isFollowing) "Following" else "Follow",
                                        color = if (isFollowing) p.inkPrimary else p.btnSolidInk,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (isFollowing) p.bgCard else p.btnSolidBg)
                                            .clickable { isFollowing = !isFollowing }
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Identity & bio column
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(userName.ifBlank { "Kruz User" }, color = p.inkPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 21.sp, letterSpacing = (-0.5).sp)
                                if (subscriptionTier != SubscriptionTier.FREE) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable { showVerifiedSheet = true }
                                            .padding(1.dp),
                                    ) {
                                        VerifiedBadge(size = 17.dp, isOrg = subscriptionTier.isOrg, isGov = subscriptionTier.isGov)
                                    }
                                }
                                val cleanAffil = affiliatedOrg?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                                if (cleanAffil != null) {
                                    KruzAffiliateBadge(
                                        orgName = cleanAffil,
                                        size = 16.dp,
                                        onClick = { showVerifiedSheet = true },
                                    )
                                }
                            }
                            Text(if (handle.isNotBlank()) "@$handle" else "@kruz_user", color = p.inkMuted, fontSize = 13.5.sp)
                        }

                        if (userBio.isNotBlank()) {
                            KruzRichText(
                                text = userBio,
                                color = p.inkPrimary,
                                fontSize = 14.5.sp,
                                lineHeight = 20.5.sp,
                                onMentionClick = { onToast("@$it") },
                                onHashtagClick = { onToast("#$it") },
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                Icon(KruzIcons.MapPin, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(14.dp))
                                Text(userLocation.ifBlank { campus }, color = p.inkMuted, fontSize = 12.5.sp)
                            }
                            val deptLevel = listOf(userDept.trim(), userLevel.trim()).filter { it.isNotEmpty() }.joinToString(" · ")
                            if (deptLevel.isNotEmpty()) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Icon(KruzIcons.GraduationCap, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(14.dp))
                                    Text(deptLevel, color = p.inkMuted, fontSize = 12.5.sp)
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (userWebsite.isNotBlank()) {
                                val openBrowser = LocalOpenInAppBrowser.current
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.clickable { openBrowser(userWebsite) },
                                ) {
                                    Icon(KruzIcons.LinkSimple, contentDescription = null, tint = p.brand, modifier = Modifier.size(14.dp))
                                    Text(userWebsite, color = p.brand, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showAboutAccount = true }
                                    .padding(horizontal = 2.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(KruzIcons.CalendarBlank, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(14.dp))
                                Text(if (joinedDate.isNotBlank()) "Joined $joinedDate" else "Joined recently", color = p.inkMuted, fontSize = 12.5.sp)
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { connectionsTab = "Following" }
                                    .padding(vertical = 2.dp),
                            ) {
                                Text(String.format(Locale.US, "%,d", followingCount), color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                Text("Following", color = p.inkMuted, fontSize = 13.5.sp)
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { connectionsTab = "Followers" }
                                    .padding(vertical = 2.dp),
                            ) {
                                Text(String.format(Locale.US, "%,d", followersCount), color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                Text("Followers", color = p.inkMuted, fontSize = 13.5.sp)
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { connectionsTab = "Karma" }
                                    .padding(vertical = 2.dp),
                            ) {
                                val karmaFmt = if (karmaCount >= 1000) String.format(Locale.US, "%.1fK", karmaCount / 1000.0) else "$karmaCount"
                                Text(karmaFmt, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                Text("Karma", color = p.inkMuted, fontSize = 13.5.sp)
                            }
                        }
                    }
                }
            }

            item(key = "profile_tabs") {
                ProfilePillTabs(
                    tabs = tabs,
                    selectedIndex = tab,
                    onSelect = { tab = it },
                )
            }

                when (activeTabLabel) {
                    "Posts" -> {
                        val sortedPosts = posts.sortedBy { if (it.id == pinnedPostId) 0 else 1 }
                        if (sortedPosts.isEmpty()) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                                    Text("No posts yet.", color = p.inkMuted, fontSize = 14.sp)
                                }
                            }
                        } else items(sortedPosts, key = { it.id }) { post ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                                    .clickable { onOpenPost(post.id) }
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (post.id == pinnedPostId) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Icon(KruzIcons.MapPin, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(12.dp))
                                        Text("Pinned", color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        KruzAvatar(
                                            initials = post.initials,
                                            colorHex = post.accentHex,
                                            drawableRes = if (handle.isNotBlank() && post.handle == handle) userAvatarRes else post.avatarRes,
                                            avatarUrl = post.avatarUrl,
                                            isSelfAvatar = handle.isNotBlank() && post.handle == handle,
                                            size = 36.dp,
                                            isSquare = post.isSquareAvatar || (isSelf && isSquareAvatar),
                                        )
                                        Column {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                                Text(post.authorName, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                                if (post.verified) VerifiedBadge(size = 13.dp, isOrg = post.isSquareAvatar, isGov = post.isGov)
                                                if (!post.affiliatedOrg.isNullOrBlank()) {
                                                    KruzAffiliateBadge(orgName = post.affiliatedOrg, size = 13.dp)
                                                }
                                            }
                                            Text("@${post.handle} · ${post.timeAgo}", color = p.inkMuted, fontSize = 12.sp)
                                        }
                                    }
                                    KruzMoreMenu(
                                        iconSize = 18.dp,
                                        items = if (isSelf) listOf(
                                            KruzMenuAction(if (post.id == pinnedPostId) "Unpin from profile" else "Pin to profile", KruzIcons.MapPin) {
                                                onTogglePinPost(post.id)
                                                onToast(if (post.id == pinnedPostId) "Unpinned" else "Pinned to profile")
                                            },
                                            KruzMenuAction("Change who can reply", KruzIcons.Globe) { onToast("Reply permission updated") },
                                            KruzMenuAction("Delete post", KruzIcons.XBold, destructive = true) { onDeletePost(post.id); onToast("Post deleted") },
                                        ) else listOf(
                                            KruzMenuAction("Not interested", KruzIcons.EyeSlash) { onToast("Showing less like this") },
                                            KruzMenuAction("Mute @${post.handle}", KruzIcons.SpeakerSimpleHigh) { onToast("Muted @${post.handle}") },
                                            KruzMenuAction("Report post", KruzIcons.FlagFill, destructive = true) { onToast("Report submitted") },
                                        ),
                                    )
                                }
                                KruzRichText(
                                    text = post.body,
                                    color = p.inkPrimary,
                                    fontSize = 14.5.sp,
                                    lineHeight = 21.sp,
                                    onHashtagClick = { onToast("#$it") },
                                )
                                val pMedia = post.effectiveMedia
                                if (pMedia.isNotEmpty()) {
                                    KruzMediaGrid(media = pMedia, maxHeightDp = 220.dp)
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Row(modifier = Modifier.clickable { onOpenPost(post.id) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Icon(KruzIcons.ChatCircle, contentDescription = "Reply", tint = p.inkSecondary, modifier = Modifier.size(16.dp))
                                            if (post.replies.isNotEmpty()) Text("${post.replies.size}", color = p.inkSecondary, fontSize = 12.5.sp)
                                        }
                                        Row(modifier = Modifier.clickable { onToggleLike(post.id) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Icon(if (post.liked) KruzIcons.HeartFill else KruzIcons.Heart, contentDescription = null, tint = if (post.liked) p.brand else p.inkSecondary, modifier = Modifier.size(16.dp))
                                            Text("${post.likes}", color = if (post.liked) p.brand else p.inkSecondary, fontSize = 12.5.sp)
                                        }
                                        Row(modifier = Modifier.clickable { onOpenRepostMenu(post) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Icon(if (post.reposted) KruzIcons.RepeatBold else KruzIcons.Repeat, contentDescription = null, tint = if (post.reposted) p.emerald else p.inkSecondary, modifier = Modifier.size(16.dp))
                                            Text("${post.reposts}", color = if (post.reposted) p.emerald else p.inkSecondary, fontSize = 12.5.sp)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        KruzMarketPill(onClick = { onOpenPostMarket(post) })
                                        Icon(if (post.bookmarked) KruzIcons.BookmarkSimpleFill else KruzIcons.BookmarkSimple, contentDescription = null, tint = if (post.bookmarked) p.brand else p.inkSecondary, modifier = Modifier.size(16.dp).clickable { onToggleBookmark(post.id) })
                                        Icon(KruzIcons.Export, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(16.dp).clickable { onToast("Link copied") })
                                    }
                                }
                            }
                        }
                    }
                    "Affiliates" -> {
                        items(orgAffiliates, key = { "aff-${it.handle}" }) { aff ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(p.bgSubtle)
                                    .clickable { onOpenPost(aff.id) }
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                KruzAvatar(
                                    initials = aff.initials,
                                    colorHex = aff.accentHex,
                                    drawableRes = aff.avatarRes,
                                    avatarUrl = aff.avatarUrl,
                                    size = 42.dp,
                                    isSquare = aff.isSquareAvatar,
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(aff.authorName, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                        if (aff.verified) VerifiedBadge(size = 13.5.dp, isOrg = aff.isSquareAvatar, isGov = aff.isGov)
                                        if (!aff.affiliatedOrg.isNullOrBlank()) KruzAffiliateBadge(orgName = aff.affiliatedOrg, size = 14.dp)
                                    }
                                    Text("@${aff.handle}", color = p.inkMuted, fontSize = 12.5.sp)
                                }
                            }
                        }
                    }
                    "Squads" -> {
                        val userSquads = squads.filter { handle.isNotBlank() && it.author.equals(handle, ignoreCase = true) }
                        if (userSquads.isEmpty()) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                                    Text("No Squad posts yet.", color = p.inkMuted, fontSize = 14.sp)
                                }
                            }
                        } else {
                            items(userSquads, key = { "psq-${it.id}" }) { sq ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(p.bgSubtle)
                                        .clickable { onOpenSquad(sq.id) }
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text("${sq.community} · ${sq.timeAgo}", color = p.brand, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text(sq.title, color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    if (sq.body.isNotBlank()) {
                                        Text(sq.body, color = p.inkSecondary, fontSize = 13.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                    "Reels" -> {
                        val userReels = reels.filter { handle.isNotBlank() && it.creatorHandle.equals(handle, ignoreCase = true) }
                        if (userReels.isEmpty()) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                                    Text("No Reels yet.", color = p.inkMuted, fontSize = 14.sp)
                                }
                            }
                        } else {
                            items(userReels, key = { "prl-${it.id}" }) { rl ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(p.bgSubtle)
                                        .clickable { onOpenReels() }
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(p.bgCard),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(KruzIcons.PlayFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(20.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(rl.caption.ifBlank { "Reel" }, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text("${rl.likes} likes · ${rl.soundTitle}", color = p.inkMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                    "Reposts" -> {
                        val repostedPosts = allPosts.filter { it.reposted && isSelf }
                        if (repostedPosts.isEmpty()) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                                    Text("Reposts appear here.", color = p.inkMuted, fontSize = 14.sp)
                                }
                            }
                        } else {
                            items(repostedPosts, key = { "prp-${it.id}" }) { rp ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(p.bgSubtle)
                                        .clickable { onOpenPost(rp.id) }
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text("Reposted · @${rp.handle}", color = p.emerald, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    Text(rp.body, color = p.inkPrimary, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                    "Replies" -> {
                        val authored = allPosts.flatMap { post ->
                            post.replies.filter { it.handle == handle }.map { post to it }
                        }
                        if (authored.isEmpty()) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                                    Text("Replies appear here as you join threads.", color = p.inkMuted, fontSize = 14.sp)
                                }
                            }
                        } else {
                            items(authored, key = { it.second.id }) { (post, reply) ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(p.bgSubtle)
                                        .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                                        .clickable { onOpenPost(post.id) }
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text("Replying to @${post.handle} · ${reply.timeAgo}", color = p.inkMuted, fontSize = 12.sp)
                                    Text(reply.body, color = p.inkPrimary, fontSize = 14.sp)
                                }
                            }
                        }
                    }
                    "KZ" -> {
                        val investedAssets = marketAssets.filter { it.ownedShares > 0.0 }
                        val pricedEntries = investedAssets.map { asset ->
                            val livePrice = KruzRustEngine.kzSpotPrice(asset.sharesSupply, asset.heatScore, asset.ageHours)
                            val posValue = asset.ownedShares * livePrice
                            val costBasis = asset.ownedShares * asset.avgEntryKz
                            val pnl = posValue - costBasis
                            val pnlPct = if (costBasis > 0.0) (pnl / costBasis) * 100.0 else 0.0
                            Triple(asset, posValue, Pair(pnl, pnlPct))
                        }
                        val totalInvested = pricedEntries.sumOf { it.first.ownedShares * it.first.avgEntryKz }
                        val totalPnl = pricedEntries.sumOf { it.third.first }
                        val pnlPos = totalPnl >= 0.0

                        item(key = "kz_summary") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                                    .padding(vertical = 14.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text("Balance", color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        KzCoinMark(size = 13.dp)
                                        Text("${String.format(Locale.US, "%.1f", kzBalance)} KZ", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                }
                                Box(Modifier.width(1.dp).height(32.dp).background(p.borderHairline))
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text("Invested", color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                                    Text("${String.format(Locale.US, "%.1f", totalInvested)} KZ", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                                }
                                Box(Modifier.width(1.dp).height(32.dp).background(p.borderHairline))
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text("Profit / Loss", color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                                    Text(
                                        "${if (pnlPos) "+" else ""}${String.format(Locale.US, "%.1f", totalPnl)} KZ",
                                        color = if (pnlPos) p.emerald else p.crimson,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                    )
                                }
                            }
                        }

                        if (pricedEntries.isEmpty()) {
                            item(key = "kz_empty") {
                                Box(modifier = Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                                    Text("Posts you back with KZ appear here.", color = p.inkMuted, fontSize = 14.sp)
                                }
                            }
                        } else {
                            items(pricedEntries, key = { it.first.id }) { (asset, posValue, pnlPair) ->
                                val (_, pnlPct) = pnlPair
                                val up = pnlPct >= 0.0
                                val thumbRes = allPosts.find { it.body == asset.postSnippet }?.imageRes
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp)
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(p.bgSubtle)
                                        .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                                        .clickable { onOpenMarketAsset(asset.id) }
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            KruzAvatar(
                                                initials = asset.authorInitials,
                                                colorHex = asset.authorColorHex,
                                                drawableRes = asset.authorAvatarRes,
                                                size = 32.dp,
                                                isSquare = asset.authorTier.isOrg,
                                            )
                                            Column {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text(asset.authorName, color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    if (asset.authorTier != SubscriptionTier.FREE) {
                                                        VerifiedBadge(size = 13.dp, isOrg = asset.authorTier.isOrg, isGov = asset.authorTier.isGov)
                                                    }
                                                }
                                                Text("@${asset.authorHandle}", color = p.inkMuted, fontSize = 11.5.sp)
                                            }
                                        }
                                        Text(
                                            asset.ticker.removePrefix("$"),
                                            color = p.brand,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(p.bgCard)
                                                .border(1.dp, p.borderHairline, CircleShape)
                                                .padding(horizontal = 9.dp, vertical = 3.dp),
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            asset.postSnippet,
                                            color = p.inkSecondary,
                                            fontSize = 13.5.sp,
                                            lineHeight = 19.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (thumbRes != null) {
                                            Image(
                                                painter = painterResource(thumbRes),
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.size(54.dp).clip(RoundedCornerShape(12.dp)),
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            KzCoinMark(size = 14.dp)
                                            Text(
                                                "${String.format(Locale.US, "%.1f", asset.ownedShares)} sh · Avg ${String.format(Locale.US, "%.2f", asset.avgEntryKz)} KZ",
                                                color = p.inkMuted,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                            )
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                "${String.format(Locale.US, "%.1f", posValue)} KZ",
                                                color = p.inkPrimary,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                            )
                                            Text(
                                                "${if (up) "+" else ""}${String.format(Locale.US, "%.1f", pnlPct)}%",
                                                color = if (up) p.emerald else p.crimson,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background((if (up) p.emerald else p.crimson).copy(alpha = 0.14f))
                                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    "Likes" -> {
                        val likedPosts = if (isSelf) allPosts.filter { it.liked } else emptyList()
                        if (isSelf) {
                            item(key = "likes_private_note") {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(KruzIcons.EyeSlash, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(13.dp))
                                    Text("Only you can see posts you've liked", color = p.inkMuted, fontSize = 12.sp)
                                }
                            }
                        }
                        if (likedPosts.isEmpty()) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                                    Text("No liked posts yet.", color = p.inkMuted, fontSize = 14.sp)
                                }
                            }
                        } else {
                            items(likedPosts, key = { "plk-${it.id}" }) { sp ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(p.bgSubtle)
                                        .clickable { onOpenPost(sp.id) }
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text("${sp.authorName} · @${sp.handle}", color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                    Text(sp.body, color = p.inkSecondary, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                    else -> {}
                }
            }
        }

        // Sticky X-style collapsing top header overlay + pinned Kruz pill tabs
        Column(modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
            val btnBg = lerp(Color(0x88000000), p.bgCard, headerAlpha)
            val btnTint = lerp(Color.White, p.inkPrimary, headerAlpha)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.bgCanvas.copy(alpha = headerAlpha))
                    .statusBarsPadding()
                    .height(56.dp)
                    .padding(horizontal = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(btnBg)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = btnTint, modifier = Modifier.size(18.dp))
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 46.dp, end = 46.dp)
                        .graphicsLayer {
                            alpha = titleAlpha
                            translationY = (1f - titleAlpha) * 16f
                        },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            userName,
                            color = p.inkPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (subscriptionTier != SubscriptionTier.FREE) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable(enabled = titleAlpha > 0.5f) { showVerifiedSheet = true }
                                    .padding(1.dp),
                            ) {
                                VerifiedBadge(size = 14.dp, isOrg = subscriptionTier.isOrg, isGov = subscriptionTier.isGov)
                            }
                        }
                    }
                    Text("${posts.size} posts", color = p.inkMuted, fontSize = 11.5.sp)
                }

                val shareCtx = androidx.compose.ui.platform.LocalContext.current
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(btnBg)
                        .clickable {
                            com.kruz.app.util.KruzShareHelper.shareLink(
                                shareCtx,
                                "$userName (@$handle) on Kruz",
                                userBio,
                                com.kruz.app.util.KruzShareHelper.profileUrl(handle),
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.Export, contentDescription = "Share profile", tint = btnTint, modifier = Modifier.size(18.dp))
                }
            }

            if (tabsPinned) {
                ProfilePillTabs(
                    tabs = tabs,
                    selectedIndex = tab,
                    onSelect = { tab = it },
                )
            }
            if (topFadeAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                        .background(
                            Brush.verticalGradient(
                                0.00f to p.bgCanvas.copy(alpha = topFadeAlpha * 0.94f),
                                0.18f to p.bgCanvas.copy(alpha = topFadeAlpha * 0.69f),
                                0.34f to p.bgCanvas.copy(alpha = topFadeAlpha * 0.50f),
                                0.48f to p.bgCanvas.copy(alpha = topFadeAlpha * 0.35f),
                                0.60f to p.bgCanvas.copy(alpha = topFadeAlpha * 0.23f),
                                0.71f to p.bgCanvas.copy(alpha = topFadeAlpha * 0.14f),
                                0.80f to p.bgCanvas.copy(alpha = topFadeAlpha * 0.075f),
                                0.88f to p.bgCanvas.copy(alpha = topFadeAlpha * 0.036f),
                                0.95f to p.bgCanvas.copy(alpha = topFadeAlpha * 0.012f),
                                1.00f to Color.Transparent,
                            ),
                        ),
                )
            }
        }

        if (bottomNavBar != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { if (it.height > 0) navBarHeightPx = it.height.toFloat() }
                    .graphicsLayer { translationY = navBarHeightPx * navHideFraction.value },
            ) {
                bottomNavBar()
            }
        }

        if (showVerifiedSheet) {
            VerifiedAccountSheet(
                accountName = userName,
                handle = handle,
                tier = subscriptionTier,
                isSelf = isSelf,
                affiliatedOrg = affiliatedOrg,
                verifiedSince = verifiedSince.ifBlank { joinedDate.ifBlank { "Recently" } },
                onOpenPremium = onOpenPremium,
                onDismiss = { showVerifiedSheet = false },
            )
        }
    }
}

@Composable
private fun ProfilePillTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val p = LocalKruzPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(p.bgCanvas)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tabs.forEachIndexed { idx, label ->
            val active = selectedIndex == idx
            Box(
                modifier = Modifier
                    .height(34.dp)
                    .clip(CircleShape)
                    .background(if (active) p.btnSolidBg else p.bgCard)
                    .clickable { onSelect(idx) }
                    .padding(horizontal = 15.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (active) p.btnSolidInk else p.inkSecondary,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun EditFieldCard(
    label: String,
    counter: String? = null,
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
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            if (counter != null) {
                Text(counter, color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
            }
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = TextStyle(color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 21.sp),
            cursorBrush = SolidColor(p.brand),
            modifier = Modifier.fillMaxWidth().then(if (minLines > 1) Modifier.heightIn(min = 66.dp) else Modifier),
            decorationBox = { inner ->
                if (value.isEmpty()) Text(placeholder, color = p.inkMuted, fontSize = 15.sp)
                inner()
            },
        )
    }
}

private data class ProfileConnectionEntry(
    val name: String,
    val handle: String,
    val initials: String,
    val colorHex: Long,
    @DrawableRes val avatarRes: Int?,
    val bio: String,
    val verified: Boolean,
    val isOrg: Boolean,
    val isGov: Boolean = false,
)

@Composable
private fun AboutAccountRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
) {
    val p = LocalKruzPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier.size(36.dp).clip(CircleShape).background(p.bgCard),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(value, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
        }
    }
}
