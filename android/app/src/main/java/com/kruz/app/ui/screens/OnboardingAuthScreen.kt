package com.kruz.app.ui.screens

import android.net.Uri
import com.kruz.app.util.KruzHandleValidator
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.data.KruzSupabaseClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import com.kruz.app.model.NIGERIAN_UNIVERSITIES
import com.kruz.app.ui.components.CACHED_KRUZ_TRIANGLE_PATH
import com.kruz.app.ui.components.KruzAffiliateBadge
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzBrandOrange
import com.kruz.app.ui.components.KruzCampusLogoBadge
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzLogoMark
import com.kruz.app.ui.components.KruzWidthClass
import com.kruz.app.ui.components.LocalKruzLayoutInfo
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.components.campusMonoColorHex
import com.kruz.app.ui.components.campusMonogram
import com.kruz.app.ui.components.rememberDecodedAvatarBitmap
import com.kruz.app.ui.theme.KruzFontFamily
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlin.math.PI
import kotlin.math.sin

private data class HomeHubItem(
    val id: String,
    val name: String,
    val subtitle: String,
    val kind: String, // "city" | "community" | "University" | "Polytechnic" | "College"
    val mono: String,
    val colorHex: Long,
    val logoUrl: String = "",
    val code: String = id,
)

private val CITY_HUBS = listOf(
    HomeHubItem("Lagos", "Lagos", "City", "city", "LG", 0xFFFF4F04),
    HomeHubItem("Abuja", "Abuja", "City", "city", "AB", 0xFF0F766E),
    HomeHubItem("Port Harcourt", "Port Harcourt", "City", "city", "PH", 0xFF0369A1),
    HomeHubItem("Ibadan", "Ibadan", "City", "city", "IB", 0xFFB45309),
    HomeHubItem("Enugu", "Enugu", "Enugu State", "city", "EN", 0xFF1D4ED8),
    HomeHubItem("Diaspora", "Diaspora", "Community", "community", "NG", 0xFF4338CA),
)

private val HOME_HUBS: List<HomeHubItem> by lazy {
    val schools = NIGERIAN_UNIVERSITIES
        .filter { !it.code.equals("ALL", ignoreCase = true) }
        .map { c ->
            HomeHubItem(
                id = c.code,
                name = c.code,
                subtitle = "${c.fullName} · ${c.city}",
                kind = c.institutionType.ifBlank { "University" },
                mono = campusMonogram(c.code, c.fullName),
                colorHex = campusMonoColorHex(c.code),
                logoUrl = c.logoUrl,
                code = c.code,
            )
        }
    CITY_HUBS + schools
}

private data class InterestTile(
    val id: String,
    val sub: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
)

private data class InterestCategory(
    val title: String,
    val items: List<InterestTile>,
)

private val INTEREST_CATEGORIES = listOf(
    InterestCategory(
        "Trending & Local",
        listOf(
            InterestTile("Trending NG", "Top talk right now", KruzIcons.TrendUpBold),
            InterestTile("Campus Life", "Schools & gists", KruzIcons.GraduationCap),
        ),
    ),
    InterestCategory(
        "Culture & Vibes",
        listOf(
            InterestTile("Afrobeats", "Music & live sets", KruzIcons.MusicNotesFill),
            InterestTile("Memes", "Daily laughs", KruzIcons.Smiley),
            InterestTile("Nightlife", "Events & spots", KruzIcons.Moon),
            InterestTile("Film & TV", "Reviews & clips", KruzIcons.PlayCircleFill),
        ),
    ),
    InterestCategory(
        "Tech & Money",
        listOf(
            InterestTile("Tech & AI", "Apps & gadgets", KruzIcons.SparkleFill),
            InterestTile("Startups", "Founders & builds", KruzIcons.LightbulbFill),
            InterestTile("Business", "Markets & deals", KruzIcons.ChartLineUpBold),
            InterestTile("Gaming", "Clips & streams", KruzIcons.LightningFill),
        ),
    ),
    InterestCategory(
        "Lifestyle & Sports",
        listOf(
            InterestTile("Sports", "Match talk & clips", KruzIcons.FlameFill),
            InterestTile("Style", "Fits & drops", KruzIcons.PaintBrush),
            InterestTile("Photography", "Frames & edits", KruzIcons.CameraBold),
            InterestTile("Food", "Spots & recipes", KruzIcons.MapPin),
        ),
    ),
)

private data class OnboardSquad(
    val id: String,
    val name: String,
    val desc: String,
    val members: String,
    val mono: String,
    val colorHex: Long,
    val iconUrl: String? = null,
)

private val AUTH_EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$")

private data class OnboardCreator(
    val id: String,
    val name: String,
    val handle: String,
    val hub: String,
    val avatarUrl: String?,
    val initials: String,
    val colorHex: Long,
    val verified: Boolean,
    val isOrg: Boolean = false,
    val isGov: Boolean = false,
    val affiliatedOrg: String? = null,
    val affiliatedOrgAvatarUrl: String? = null,
    val isFeatured: Boolean = false,
)

private fun parseHexColorLong(raw: String?, fallback: Long = 0xFFFF4F04L): Long {
    val clean = raw?.trim()?.removePrefix("#").orEmpty()
    if (clean.length != 6) return fallback
    return runCatching { ("FF$clean").toLong(16) }.getOrDefault(fallback)
}

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private val YEARS = (2012 downTo 1970).toList()

internal fun isGregorianLeapYear(year: Int): Boolean =
    (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

internal fun daysInGregorianMonth(monthIdx: Int, year: Int): Int = when (monthIdx) {
    1 -> if (isGregorianLeapYear(year)) 29 else 28
    3, 5, 8, 10 -> 30
    else -> 31
}

private fun exactAgeYears(monthIdx: Int, day: Int, year: Int): Int {
    val cal = java.util.Calendar.getInstance()
    val curY = cal.get(java.util.Calendar.YEAR)
    val curM = cal.get(java.util.Calendar.MONTH) // 0-indexed
    val curD = cal.get(java.util.Calendar.DAY_OF_MONTH)
    var years = curY - year
    if (curM < monthIdx || (curM == monthIdx && curD < day)) years -= 1
    return years.coerceIn(13, 99)
}

/**
 * Shared organic gaze + crisp double-blink animation state for the Kruz mascot.
 * 4.6s cycle: up-left glance -> center -> blink -> up-right glance -> double-blink.
 */
@Composable
private fun rememberMascotAnimation(cycleMs: Int = 4600): Triple<Float, Float, Float> {
    val inf = rememberInfiniteTransition(label = "kruzMascotAnim")
    val phase by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(cycleMs, easing = LinearEasing), RepeatMode.Restart),
        label = "mascotPhase",
    )

    // Smooth horizontal glance: left (-4.2) -> center -> right (+4.2) -> center
    val lookX = when {
        phase < 0.16f -> -4.2f * smoothStep(phase / 0.16f)
        phase < 0.34f -> -4.2f
        phase < 0.46f -> -4.2f * (1f - smoothStep((phase - 0.34f) / 0.12f))
        phase < 0.56f -> 4.2f * smoothStep((phase - 0.46f) / 0.10f)
        phase < 0.74f -> 4.2f
        phase < 0.86f -> 4.2f * (1f - smoothStep((phase - 0.74f) / 0.12f))
        else -> 0f
    }

    // Subtle upward glance toward the tilted headline
    val lookY = -1.5f * (0.5f + 0.5f * sin(phase * 2.0 * PI).toFloat())

    // Crisp double-blink pattern closing cleanly to 0.06f
    val blinkY = when {
        phase in 0.42f..0.48f -> blinkCurve((phase - 0.42f) / 0.06f)
        phase in 0.83f..0.88f -> blinkCurve((phase - 0.83f) / 0.05f)
        phase in 0.90f..0.95f -> blinkCurve((phase - 0.90f) / 0.05f)
        else -> 1f
    }
    return Triple(lookX, lookY, blinkY)
}

private fun smoothStep(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

private fun blinkCurve(t: Float): Float {
    val u = t.coerceIn(0f, 1f)
    // Smooth fast close -> snap back open
    val s = sin(u * PI).toFloat()
    return (1f - 0.94f * s).coerceIn(0.06f, 1f)
}

data class OAuthOnboardingSeed(
    val provider: String,
    val email: String,
    val fullName: String,
    val avatarUrl: String? = null,
    val handle: String = "",
)

private fun launchOAuthFlow(
    ctx: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
    provider: String,
    onBusy: (Boolean) -> Unit,
    onError: (String) -> Unit,
) {
    val clean = provider.trim().lowercase()
    if (clean == "apple" && !KruzSupabaseClient.APPLE_OAUTH_ENABLED) {
        onError("Sign in with Apple is coming soon.")
        return
    }
    onBusy(true)
    scope.launch {
        val enabled = KruzSupabaseClient.isOAuthProviderEnabled(clean)
        onBusy(false)
        if (!enabled) {
            onError(
                if (clean == "apple") {
                    "Sign in with Apple is coming soon."
                } else {
                    "Google sign-in is being enabled right now. Please try again shortly or continue with your email and phone."
                },
            )
            return@launch
        }
        val url = KruzSupabaseClient.startOAuthUrl(ctx, clean)
        runCatching {
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
        }.onFailure {
            onError("Could not open browser for ${clean.replaceFirstChar { it.uppercase() }} sign-in.")
        }
    }
}

/**
 * Complete Welcome + Auth + X/Reddit-Style Sign-Up & Onboarding Flow.
 * Google OAuth skips ONLY Step 2 (Password); all other steps remain required/standard.
 */
@Composable
fun OnboardingAuthScreen(
    initialStage: String = "welcome", // "welcome" | "login" | "signup_1" .. "signup_7"
    initialCampus: String = "Lagos",
    oauthSeed: OAuthOnboardingSeed? = null,
    onCancelOAuth: (() -> Unit)? = null,
    onCancelToApp: (() -> Unit)? = null,
    onComplete: (name: String, handle: String, campus: String, avatarRes: Int?, avatarUri: Uri?, avatarUrl: String?, isNewSignup: Boolean) -> Unit,
) {
    val p = LocalKruzPalette.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val isRobolectric = remember { android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }
    val isOAuthMode = oauthSeed != null
    var stage by remember(initialStage) { mutableStateOf(initialStage) }
    var oauthBusy by remember { mutableStateOf(false) }
    var welcomeNotice by remember { mutableStateOf<String?>(null) }
    var oauthAvatarCleared by remember(oauthSeed?.email) { mutableStateOf(false) }
    var loginIdentifier by remember { mutableStateOf("") }
    var loginPassword by remember { mutableStateOf("") }
    var loginShowPw by remember { mutableStateOf(false) }
    var loginError by remember { mutableStateOf<String?>(null) }
    var loginBusy by remember { mutableStateOf(false) }
    var forgotSent by remember { mutableStateOf(false) }
    var signupError by remember { mutableStateOf<String?>(null) }
    var signupBusy by remember { mutableStateOf(false) }
    var handleStatus by remember { mutableStateOf("idle") } // "idle" | "checking" | "available" | "taken" | "reserved" | "invalid" | "error"
    var handleError by remember { mutableStateOf<String?>(null) }
    var handleRetryNonce by remember { mutableIntStateOf(0) }
    var verifiedSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var suggestionsLoading by remember { mutableStateOf(false) }
    var justPickedHandle by remember { mutableStateOf<String?>(null) }

    // Multi-step signup state
    var fullName by remember { mutableStateOf("") }
    var selectedCountryCode by remember { mutableStateOf("NG") }
    var selectedDialCode by remember { mutableStateOf("+234") }
    var phoneNumber by remember { mutableStateOf("") }
    var optionalEmail by remember { mutableStateOf("") }
    var pendingHashedContacts by remember { mutableStateOf<List<com.kruz.app.data.HashedContactEntry>>(emptyList()) }
    var contactsSyncOn by remember { mutableStateOf(true) }
    var contactsAutoPrompted by remember { mutableStateOf(false) }
    var contactsStatusMsg by remember { mutableStateOf<String?>(null) }
    var contactsBusy by remember { mutableStateOf(false) }
    var contactsGranted by remember { mutableStateOf(com.kruz.app.data.KruzContactsManager.hasContactsPermission(ctx)) }
    val contactsPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        contactsGranted = granted
        if (granted) {
            contactsBusy = true
            contactsStatusMsg = null
            scope.launch {
                val entries = com.kruz.app.data.KruzContactsManager.readDeviceContacts(ctx, selectedDialCode)
                pendingHashedContacts = entries
                contactsBusy = false
                contactsStatusMsg = if (entries.isNotEmpty()) {
                    "${entries.size} contacts ready. We'll notify you when friends join Kruz!"
                } else {
                    "No phone contacts found on this device."
                }
            }
        } else {
            contactsStatusMsg = "No problem — you can sync contacts later in Settings."
        }
    }
    LaunchedEffect(stage, contactsSyncOn) {
        if (stage == "signup_6" && contactsSyncOn && !contactsAutoPrompted) {
            contactsAutoPrompted = true
            if (com.kruz.app.data.KruzContactsManager.hasContactsPermission(ctx)) {
                contactsGranted = true
                contactsBusy = true
                contactsStatusMsg = null
                val entries = com.kruz.app.data.KruzContactsManager.readDeviceContacts(ctx, selectedDialCode)
                pendingHashedContacts = entries
                contactsBusy = false
                contactsStatusMsg = if (entries.isNotEmpty()) {
                    "${entries.size} contacts ready. We'll notify you when friends join Kruz!"
                } else {
                    "No phone contacts found on this device."
                }
            } else {
                contactsPermLauncher.launch(android.Manifest.permission.READ_CONTACTS)
            }
        }
    }
    var dobMonthIdx by remember { mutableIntStateOf(2) } // Mar
    var dobDay by remember { mutableIntStateOf(14) }
    var dobYear by remember { mutableIntStateOf(2004) }
    var selectedGender by remember { mutableStateOf("") } // required: female | male | non_binary | prefer_not_to_say
    var password by remember { mutableStateOf("") }
    var signupShowPw by remember { mutableStateOf(false) }
    var selectedHub by remember { mutableStateOf("") }
    var hubQuery by remember { mutableStateOf("") }
    var handle by remember { mutableStateOf("") }
    var pickedAvatarUri by remember { mutableStateOf<Uri?>(null) }
    val pickedAvatarBitmap = rememberDecodedAvatarBitmap(pickedAvatarUri)
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            pickedAvatarUri = uri
            oauthAvatarCleared = false
        }
    }
    LaunchedEffect(oauthSeed) {
        val seed = oauthSeed ?: return@LaunchedEffect
        if (seed.email.isNotBlank()) optionalEmail = seed.email.trim().lowercase()
        if (fullName.isBlank() && seed.fullName.isNotBlank()) {
            fullName = seed.fullName.trim().take(16)
        }
        if (handle.isBlank()) {
            val base = seed.handle.ifBlank { seed.fullName.ifBlank { seed.email.substringBefore("@") } }
                .trim()
                .lowercase()
                .replace(Regex("[^a-z0-9]"), "_")
                .replace(Regex("_+"), "_")
                .trim('_')
                .take(14)
            if (base.isNotBlank()) handle = base
        }
    }
    LaunchedEffect(isOAuthMode, stage) {
        if (isOAuthMode && stage == "signup_2") {
            stage = "signup_3"
        }
    }
    var selectedInterests by remember { mutableStateOf(emptySet<String>()) }
    var joinedSquads by remember { mutableStateOf(emptySet<String>()) }
    var followedCreators by remember { mutableStateOf(emptySet<String>()) }
    var starterSquads by remember { mutableStateOf<List<OnboardSquad>>(emptyList()) }
    var starterCreators by remember { mutableStateOf<List<OnboardCreator>>(emptyList()) }
    var starterLoading by remember { mutableStateOf(false) }
    var starterError by remember { mutableStateOf<String?>(null) }
    var starterRetryNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(stage, starterRetryNonce) {
        if (stage != "signup_6") return@LaunchedEffect
        if (starterLoading) return@LaunchedEffect
        starterLoading = true
        starterError = null
        val res = KruzSupabaseClient.fetchOnboardingSuggestions(limitSquads = 12, limitCreators = 12)
        res.onSuccess { obj ->
            val sqArr = obj.optJSONArray("squads") ?: org.json.JSONArray()
            val crArr = obj.optJSONArray("creators") ?: org.json.JSONArray()
            starterSquads = buildList {
                for (i in 0 until sqArr.length()) {
                    val o = sqArr.optJSONObject(i) ?: continue
                    val slug = KruzSupabaseClient.optClean(o, "slug") ?: continue
                    val name = KruzSupabaseClient.optClean(o, "name") ?: slug.removePrefix("k/")
                    val desc = KruzSupabaseClient.optClean(o, "description") ?: "Community on Kruz"
                    val count = o.optInt("members_count", 0)
                    val mono = name.split(Regex("\\s+")).mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("").take(2).ifBlank { "KZ" }
                    add(
                        OnboardSquad(
                            id = slug,
                            name = name,
                            desc = desc,
                            members = if (count > 0) "$count members" else "",
                            mono = mono,
                            colorHex = parseHexColorLong(KruzSupabaseClient.optClean(o, "accent_color")),
                            iconUrl = KruzSupabaseClient.optClean(o, "icon_url"),
                        ),
                    )
                }
            }
            val rawCreators = buildList {
                for (i in 0 until crArr.length()) {
                    val o = crArr.optJSONObject(i) ?: continue
                    val id = KruzSupabaseClient.optClean(o, "id") ?: continue
                    val h = KruzSupabaseClient.optClean(o, "handle") ?: continue
                    val dName = KruzSupabaseClient.optClean(o, "display_name") ?: h
                    val hub = KruzSupabaseClient.optClean(o, "campus")?.takeIf { it != "ALL" }
                        ?: KruzSupabaseClient.optClean(o, "home_hub")
                        ?: "Nigeria"
                    val tier = KruzSupabaseClient.optClean(o, "account_tier") ?: "free"
                    val isOrg = tier.startsWith("org_")
                    val isGov = tier == "gov_school"
                    val verified = o.optBoolean("verified", tier != "free")
                    val initials = dName.split(Regex("\\s+")).mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("").take(2).ifBlank { "K" }
                    add(
                        OnboardCreator(
                            id = id,
                            name = dName,
                            handle = h,
                            hub = hub,
                            avatarUrl = KruzSupabaseClient.optClean(o, "avatar_url"),
                            initials = initials,
                            colorHex = campusMonoColorHex(h),
                            verified = verified,
                            isOrg = isOrg,
                            isGov = isGov,
                            affiliatedOrg = KruzSupabaseClient.optClean(o, "affiliated_org"),
                            affiliatedOrgAvatarUrl = KruzSupabaseClient.optClean(o, "affiliated_org_avatar_url"),
                            isFeatured = o.optBoolean("is_featured", false),
                        ),
                    )
                }
            }
            starterCreators = orderWhoToFollow(
                items = rawCreators,
                maxCount = 10,
                idOf = { it.id },
                handleOf = { it.handle },
                isFeatured = { it.isFeatured },
            )
        }.onFailure { err ->
            starterError = KruzSupabaseClient.toFriendlyErrorMessage(err, "Could not load favorites right now.")
        }
        starterLoading = false
    }

    LaunchedEffect(stage, handle, handleRetryNonce) {
        if (stage != "signup_3") return@LaunchedEffect
        if (handle.trim().isEmpty()) {
            handleStatus = "idle"
            handleError = null
            return@LaunchedEffect
        }
        val v = KruzHandleValidator.validate(handle)
        if (!v.valid) {
            handleStatus = "invalid"
            handleError = v.error
            return@LaunchedEffect
        }
        val clean = v.handle
        if (isRobolectric) {
            handleStatus = "available"
            handleError = null
            return@LaunchedEffect
        }
        if (justPickedHandle == clean && handleRetryNonce == 0) {
            handleStatus = "available"
            handleError = null
            justPickedHandle = null
            return@LaunchedEffect
        }
        handleStatus = "checking"
        handleError = null
        delay(260)
        val normPhone = com.kruz.app.data.KruzContactsManager.normalizePhoneE164(phoneNumber.trim(), selectedDialCode)
        val cleanOptEmail = optionalEmail.trim().lowercase().takeIf { it.isNotBlank() }
        val res = KruzSupabaseClient.checkHandleStatus(clean, cleanOptEmail, normPhone)
        res.fold(
            onSuccess = {
                handleStatus = it.reason
                handleError = if (it.reason == "invalid") it.message else null
            },
            onFailure = {
                handleStatus = "error"
                handleError = null
            },
        )
    }

    LaunchedEffect(stage, fullName, handleStatus, handleRetryNonce) {
        if (stage != "signup_3") return@LaunchedEffect
        val isUnavailable = handleStatus == "taken" || handleStatus == "reserved" || handleStatus == "waitlist_reserved" || handleStatus == "public_figure_reserved"
        val baseSeed = when {
            isUnavailable -> handle
            else -> fullName.ifBlank { handle.ifBlank { "kruz" } }
        }
        if (isRobolectric) {
            val b = baseSeed.lowercase().replace(Regex("[^a-z0-9]"), "").take(10).ifBlank { "kruz" }
            verifiedSuggestions = listOf("${b}_ng", "${b}_live", "${b}_hq", "its$b")
            suggestionsLoading = false
            return@LaunchedEffect
        }
        val shouldRefresh = verifiedSuggestions.isEmpty() || isUnavailable || handleRetryNonce > 0
        if (!shouldRefresh) return@LaunchedEffect
        suggestionsLoading = true
        val res = KruzSupabaseClient.suggestAvailableHandles(
            base = baseSeed,
            exclude = handle.takeIf { it.isNotBlank() && isUnavailable },
            limit = 5,
        )
        res.onSuccess { list ->
            verifiedSuggestions = list
        }
        suggestionsLoading = false
    }

    fun submitRealSignup() {
        if (signupBusy) return
        val normalizedPhone = com.kruz.app.data.KruzContactsManager.normalizePhoneE164(phoneNumber.trim(), selectedDialCode)
        val cleanOptionalEmail = (if (isOAuthMode) oauthSeed?.email.orEmpty().ifBlank { optionalEmail } else optionalEmail).trim().lowercase()
        val finalName = fullName.trim().take(16)
        val handleValidation = KruzHandleValidator.validate(handle)
        val finalHandle = handleValidation.handle
        if (finalName.isBlank() || normalizedPhone == null) {
            signupError = "Enter your name and a valid phone number to create an account."
            stage = "signup_1"
            return
        }
        if (cleanOptionalEmail.isBlank() || !AUTH_EMAIL_REGEX.matches(cleanOptionalEmail)) {
            signupError = "Please enter a valid email address in step 1 to create your account."
            stage = "signup_1"
            return
        }
        if (!isOAuthMode && password.length < 8) {
            signupError = "Password must be at least 8 characters."
            stage = "signup_2"
            return
        }
        if (!handleValidation.valid || (handleStatus != "available" && handleStatus != "reserved_for_you")) {
            signupError = handleValidation.error ?: "Choose an available @username first."
            stage = "signup_3"
            return
        }
        if (selectedGender.isBlank()) {
            signupError = "Please select your gender to continue."
            stage = "signup_1"
            return
        }
        if (starterCreators.isNotEmpty() && followedCreators.isEmpty()) {
            signupError = "Follow at least 1 person to continue."
            return
        }
        signupBusy = true
        signupError = null
        scope.launch {
            val recheck = KruzSupabaseClient.checkHandleStatus(finalHandle, cleanOptionalEmail, normalizedPhone)
            val recheckResult = recheck.getOrNull()
            if (recheckResult != null && !recheckResult.available) {
                handleStatus = recheckResult.reason
                signupError = when (recheckResult.reason) {
                    "public_figure_reserved" -> "@$finalHandle is reserved for a notable public figure or brand. Contact verification to claim it."
                    "waitlist_reserved" -> "@$finalHandle has been reserved on the waitlist. Please choose another."
                    "reserved" -> "@$finalHandle is reserved by Kruz. Pick another username."
                    else -> "@$finalHandle has already been used. Pick one of the available suggestions."
                }
                signupBusy = false
                stage = "signup_3"
                return@launch
            }
            val monthStr = (dobMonthIdx + 1).toString().padStart(2, '0')
            val dayStr = dobDay.coerceIn(1, daysInGregorianMonth(dobMonthIdx, dobYear)).toString().padStart(2, '0')
            val dobIso = "$dobYear-$monthStr-$dayStr"

            if (isOAuthMode) {
                var uploadedAvatarUrl: String? = null
                val avatarUri = pickedAvatarUri
                if (avatarUri != null) {
                    val bytes = withContext(Dispatchers.IO) {
                        runCatching { ctx.contentResolver.openInputStream(avatarUri)?.use { it.readBytes() } }.getOrNull()
                    }
                    if (bytes != null && bytes.isNotEmpty()) {
                        uploadedAvatarUrl = KruzSupabaseClient.uploadMedia("avatars", "avatar.jpg", bytes, "image/jpeg")
                    }
                }
                val finalAvatarUrl = uploadedAvatarUrl ?: if (oauthAvatarCleared) null else oauthSeed?.avatarUrl
                val rpcRes = KruzSupabaseClient.completeOAuthOnboarding(
                    displayName = finalName,
                    handle = finalHandle,
                    phoneE164 = normalizedPhone,
                    countryCode = selectedCountryCode,
                    dobIso = dobIso,
                    gender = selectedGender,
                    campus = selectedHub,
                    homeHub = selectedHub,
                    interests = selectedInterests.toList(),
                    avatarUrl = finalAvatarUrl,
                    clearAvatar = oauthAvatarCleared && uploadedAvatarUrl == null,
                )
                val rpcJson = rpcRes.getOrNull()
                if (rpcRes.isFailure || rpcJson == null || !rpcJson.optBoolean("ok", false)) {
                    val field = rpcJson?.optString("field").orEmpty()
                    val reason = rpcJson?.optString("reason").orEmpty()
                    signupError = rpcJson?.optString("error")?.takeIf { it.isNotBlank() }
                        ?: rpcRes.exceptionOrNull()?.message
                        ?: "Could not finish account setup."
                    if (field == "phone" || field == "dob" || field == "gender" || field == "display_name") {
                        stage = "signup_1"
                    } else if (field == "handle") {
                        if (reason.isNotBlank()) handleStatus = reason
                        stage = "signup_3"
                    }
                    signupBusy = false
                    return@launch
                }
                com.kruz.app.data.KruzContactsManager.setContactsSyncEnabled(ctx, contactsSyncOn)
                if (contactsSyncOn && pendingHashedContacts.isNotEmpty()) {
                    val synced = KruzSupabaseClient.syncUserContacts(pendingHashedContacts)
                    if (synced.isSuccess) {
                        com.kruz.app.data.KruzContactsManager.markSyncedNow(ctx)
                    }
                }
                val uid = KruzSupabaseClient.currentUserId
                if (!uid.isNullOrBlank()) {
                    joinedSquads.forEach { slug ->
                        KruzSupabaseClient.insertRow("community_members", JSONObject().put("community_slug", slug).put("user_id", uid))
                    }
                    followedCreators.forEach { targetHandle ->
                        KruzSupabaseClient.rpc("toggle_follow", JSONObject().put("p_target_handle", targetHandle))
                    }
                }
                signupBusy = false
                onComplete(finalName, finalHandle, selectedHub, null, pickedAvatarUri, finalAvatarUrl, true)
                return@launch
            }

            val signupMeta = JSONObject()
                .put("handle", finalHandle)
                .put("display_name", finalName)
                .put("campus", selectedHub)
                .put("home_hub", selectedHub)
                .put("dob", dobIso)
                .put("gender", selectedGender)
                .put("interests", org.json.JSONArray(selectedInterests.toList()))
            val res = KruzSupabaseClient.signUpWithPhone(
                ctx,
                phone = normalizedPhone,
                dialCode = selectedDialCode,
                countryCode = selectedCountryCode,
                password = password,
                email = cleanOptionalEmail,
                metadata = signupMeta,
            )
            if (res.isFailure) {
                signupError = res.exceptionOrNull()?.message ?: "Could not create account. Check your connection."
                signupBusy = false
                return@launch
            }
            val json = res.getOrNull()
            var hasSession = !json?.optString("access_token").isNullOrBlank() && KruzSupabaseClient.isSignedIn
            if (!hasSession) {
                val retry = KruzSupabaseClient.signInWithEmail(ctx, cleanOptionalEmail, password)
                hasSession = retry.isSuccess && KruzSupabaseClient.isSignedIn
            }
            if (!hasSession) {
                signupBusy = false
                loginError = "Account created. Log in with your phone number or email to finish setup."
                stage = "login"
                return@launch
            }
            com.kruz.app.push.KruzFirebaseMessagingService.trySyncFcmToken(ctx)
            runCatching { KruzSupabaseClient.registerLoginSession(ctx, isNewLogin = true) }
            var uploadedAvatarUrl: String? = null
            val avatarUri = pickedAvatarUri
            if (avatarUri != null) {
                val bytes = withContext(Dispatchers.IO) {
                    runCatching { ctx.contentResolver.openInputStream(avatarUri)?.use { it.readBytes() } }.getOrNull()
                }
                if (bytes != null && bytes.isNotEmpty()) {
                    uploadedAvatarUrl = KruzSupabaseClient.uploadMedia("avatars", "avatar.jpg", bytes, "image/jpeg")
                }
            }
            val ok = KruzSupabaseClient.upsertProfile(
                handle = finalHandle,
                displayName = finalName,
                campus = selectedHub,
                homeHub = selectedHub,
                interests = selectedInterests.toList(),
                dobIso = dobIso,
                gender = selectedGender,
                avatarUrl = uploadedAvatarUrl,
                onboardingCompleted = true,
            )
            if (!ok) {
                signupError = "Account created, but profile setup failed. Please try logging in."
                signupBusy = false
                return@launch
            }
            KruzSupabaseClient.registerUserPhone(normalizedPhone, selectedCountryCode)
            com.kruz.app.data.KruzContactsManager.setContactsSyncEnabled(ctx, contactsSyncOn)
            if (contactsSyncOn && pendingHashedContacts.isNotEmpty()) {
                val synced = KruzSupabaseClient.syncUserContacts(pendingHashedContacts)
                if (synced.isSuccess) {
                    com.kruz.app.data.KruzContactsManager.markSyncedNow(ctx)
                }
            }
            val uid = KruzSupabaseClient.currentUserId
            if (!uid.isNullOrBlank()) {
                joinedSquads.forEach { slug ->
                    KruzSupabaseClient.insertRow("community_members", JSONObject().put("community_slug", slug).put("user_id", uid))
                }
                followedCreators.forEach { targetHandle ->
                    KruzSupabaseClient.rpc("toggle_follow", JSONObject().put("p_target_handle", targetHandle))
                }
            }
            signupBusy = false
            onComplete(finalName, finalHandle, selectedHub, null, pickedAvatarUri, uploadedAvatarUrl, true)
        }
    }

    BackHandler(enabled = stage != "welcome") {
        stage = when (stage) {
            "signup_1" -> if (isOAuthMode && onCancelOAuth != null) {
                onCancelOAuth()
                return@BackHandler
            } else "welcome"
            "login" -> "welcome"
            "signup_2" -> "signup_1"
            "signup_3" -> if (isOAuthMode) "signup_1" else "signup_2"
            "signup_4" -> "signup_3"
            "signup_5" -> "signup_4"
            "signup_6" -> "signup_5"
            "signup_7" -> "signup_6"
            else -> "welcome"
        }
    }

    val layout = LocalKruzLayoutInfo.current
    val isExpanded = layout.widthClass == KruzWidthClass.EXPANDED

    // Opaque full-screen container prevents any underlying flicker during stage transitions
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (stage == "welcome") Color.Black else p.bgCanvas),
    ) {
    val authContent: @Composable () -> Unit = {
    AnimatedContent(
        targetState = stage,
        transitionSpec = {
            (fadeIn(tween(170)) + slideInHorizontally(tween(210, easing = FastOutSlowInEasing)) { it / 8 }) togetherWith
                fadeOut(tween(140))
        },
        label = "authStage",
    ) { cur ->
        when (cur) {
            "welcome" -> WelcomeMascotScreen(
                noticeMessage = welcomeNotice,
                oauthBusy = oauthBusy,
                onGoogleLogin = {
                    launchOAuthFlow(ctx, scope, "google", { oauthBusy = it }, { welcomeNotice = it })
                },
                onAppleLogin = {
                    launchOAuthFlow(ctx, scope, "apple", { oauthBusy = it }, { welcomeNotice = it })
                },
                onGetStarted = { welcomeNotice = null; stage = "signup_1" },
                onLogin = { welcomeNotice = null; stage = "login" },
            )
            "login" -> LoginAuthScreen(
                identifier = loginIdentifier,
                onIdentifierChange = { loginIdentifier = it; loginError = null; forgotSent = false },
                password = loginPassword,
                onPasswordChange = { loginPassword = it; loginError = null },
                showPassword = loginShowPw,
                onToggleShowPassword = { loginShowPw = !loginShowPw },
                error = loginError,
                busy = loginBusy,
                forgotSent = forgotSent,
                onForgotPassword = {
                    val email = loginIdentifier.trim()
                    if (!AUTH_EMAIL_REGEX.matches(email)) {
                        loginError = "Enter your account email first to receive a reset link."
                    } else {
                        scope.launch {
                            val res = KruzSupabaseClient.resetPassword(email)
                            if (res.isSuccess) {
                                forgotSent = true
                                loginError = null
                            } else {
                                loginError = res.exceptionOrNull()?.message ?: "Could not send reset email."
                            }
                        }
                    }
                },
                onBack = {
                    if (onCancelToApp != null) onCancelToApp() else stage = "welcome"
                },
                onSwitchToSignup = { stage = "signup_1" },
                onGoogleLogin = {
                    launchOAuthFlow(ctx, scope, "google", { oauthBusy = it }, { loginError = it })
                },
                onAppleLogin = {
                    launchOAuthFlow(ctx, scope, "apple", { oauthBusy = it }, { loginError = it })
                },
                onSubmit = {
                    if (loginBusy) return@LoginAuthScreen
                    val rawId = loginIdentifier.trim()
                    val isPhoneLogin = com.kruz.app.data.KruzContactsManager.looksLikePhoneNumber(rawId)
                    if (!isPhoneLogin && !AUTH_EMAIL_REGEX.matches(rawId)) {
                        loginError = "Enter your email address or phone number."
                    } else if (loginPassword.length < 6) {
                        loginError = "Password must be at least 6 characters."
                    } else {
                        loginBusy = true
                        loginError = null
                        scope.launch {
                            val res = if (isPhoneLogin) {
                                KruzSupabaseClient.signInWithPhone(ctx, rawId, selectedDialCode, loginPassword)
                            } else {
                                KruzSupabaseClient.signInWithEmail(ctx, rawId, loginPassword)
                            }
                            if (res.isFailure) {
                                loginError = res.exceptionOrNull()?.message ?: "Incorrect login details."
                                loginBusy = false
                                return@launch
                            }
                            com.kruz.app.push.KruzFirebaseMessagingService.trySyncFcmToken(ctx)
                            runCatching { KruzSupabaseClient.registerLoginSession(ctx, isNewLogin = true) }
                            val uid = KruzSupabaseClient.currentUserId
                            val prof = if (!uid.isNullOrBlank()) {
                                KruzSupabaseClient.fetchTable("profiles", "id=eq.$uid&limit=1").optJSONObject(0)
                            } else null
                            val resolvedName = prof?.let { KruzSupabaseClient.optClean(it, "display_name") }?.take(16) ?: "Kruz User"
                            val resolvedHandle = prof?.let { KruzSupabaseClient.optClean(it, "handle") } ?: rawId.substringBefore("@").lowercase().replace(Regex("[^a-z0-9_]"), "")
                            val resolvedHub = prof?.let { KruzSupabaseClient.optClean(it, "campus") } ?: selectedHub
                            val resolvedAvatarUrl = prof?.let { KruzSupabaseClient.optClean(it, "avatar_url") }
                            loginBusy = false
                            onComplete(resolvedName, resolvedHandle, resolvedHub, null, null, resolvedAvatarUrl, false)
                        }
                    }
                },
            )
            else -> {
                val step = cur.removePrefix("signup_").toIntOrNull() ?: 1
                val oauthSteps = listOf(1, 3, 4, 5, 6, 7)
                val visualStep = if (isOAuthMode) (oauthSteps.indexOf(step).takeIf { it >= 0 }?.plus(1) ?: 1) else step
                val visualTotal = if (isOAuthMode) 6 else 7
                SignupOnboardingScaffold(
                    step = visualStep,
                    totalSteps = visualTotal,
                    showSkip = step in 4..6,
                    trailingActionLabel = if (step == 1) "Log in" else null,
                    onTrailingAction = if (step == 1) ({ stage = "login" }) else null,
                    onBack = {
                        when {
                            step <= 1 -> {
                                if (isOAuthMode && onCancelOAuth != null) onCancelOAuth()
                                else if (onCancelToApp != null) onCancelToApp()
                                else stage = "welcome"
                            }
                            isOAuthMode && step == 3 -> stage = "signup_1"
                            else -> stage = "signup_${step - 1}"
                        }
                    },
                    onSkip = {
                        if (step in 4..6) {
                            stage = "signup_${step + 1}"
                        }
                    },
                ) {
                    when (step) {
                        1 -> SignupAccountStep(
                            fullName = fullName,
                            onFullNameChange = { if (it.length <= 16) fullName = it; signupError = null },
                            countryCode = selectedCountryCode,
                            dialCode = selectedDialCode,
                            onSelectCountry = { cc, dial ->
                                selectedCountryCode = cc
                                selectedDialCode = dial
                            },
                            phoneNumber = phoneNumber,
                            onPhoneNumberChange = { phoneNumber = it; signupError = null },
                            optionalEmail = optionalEmail,
                            onOptionalEmailChange = { if (!isOAuthMode) { optionalEmail = it; signupError = null } },
                            monthIdx = dobMonthIdx,
                            onMonthChange = { nextM ->
                                dobMonthIdx = nextM
                                dobDay = dobDay.coerceAtMost(daysInGregorianMonth(nextM, dobYear))
                            },
                            day = dobDay,
                            onDayChange = { dobDay = it.coerceIn(1, daysInGregorianMonth(dobMonthIdx, dobYear)) },
                            year = dobYear,
                            onYearChange = { nextY ->
                                dobYear = nextY
                                dobDay = dobDay.coerceAtMost(daysInGregorianMonth(dobMonthIdx, nextY))
                            },
                            gender = selectedGender,
                            onGenderChange = { selectedGender = it; signupError = null },
                            error = signupError,
                            oauthProvider = oauthSeed?.provider,
                            oauthBusy = oauthBusy,
                            onGoogleSignUp = {
                                launchOAuthFlow(ctx, scope, "google", { oauthBusy = it }, { signupError = it })
                            },
                            onAppleSignUp = {
                                launchOAuthFlow(ctx, scope, "apple", { oauthBusy = it }, { signupError = it })
                            },
                            onSwitchToLogin = { stage = "login" },
                            onNext = {
                                if (fullName.trim().isNotEmpty() && handle.isBlank()) {
                                    handle = fullName.trim().lowercase()
                                        .replace(Regex("[^a-z0-9]"), "_")
                                        .replace(Regex("_+"), "_")
                                        .trim('_')
                                        .take(14)
                                        .ifBlank { "kruz_user" }
                                }
                                signupError = null
                                stage = if (isOAuthMode) "signup_3" else "signup_2"
                            },
                        )
                        2 -> SignupPasswordStep(
                            password = password,
                            onPasswordChange = { password = it; signupError = null },
                            showPassword = signupShowPw,
                            onToggleShow = { signupShowPw = !signupShowPw },
                            error = signupError,
                            onNext = { signupError = null; stage = "signup_3" },
                        )
                        3 -> SignupUsernameStep(
                            fullName = fullName.trim().ifBlank { "Kruz" },
                            handle = handle,
                            handleStatus = handleStatus,
                            handleError = handleError,
                            suggestions = verifiedSuggestions,
                            suggestionsLoading = suggestionsLoading,
                            onHandleChange = {
                                justPickedHandle = null
                                handle = it.replace("\n", "").replace("\r", "").take(24)
                                signupError = null
                            },
                            onPickSuggestion = { s ->
                                justPickedHandle = s
                                handle = s
                                handleStatus = "available"
                                signupError = null
                            },
                            onRetryCheck = { handleRetryNonce += 1 },
                            pickedBitmap = pickedAvatarBitmap,
                            avatarUrl = if (oauthAvatarCleared) null else oauthSeed?.avatarUrl,
                            hasPickedPhoto = pickedAvatarUri != null || (!oauthAvatarCleared && !oauthSeed?.avatarUrl.isNullOrBlank()),
                            onPickPhoto = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            onRemovePhoto = {
                                pickedAvatarUri = null
                                oauthAvatarCleared = true
                            },
                            onNext = { signupError = null; stage = "signup_4" },
                        )
                        4 -> SignupHomeHubStep(
                            selectedHub = selectedHub,
                            query = hubQuery,
                            onQueryChange = { hubQuery = it },
                            onSelect = { selectedHub = it },
                            onNext = { stage = "signup_5" },
                        )
                        5 -> SignupInterestsStep(
                            selected = selectedInterests,
                            onToggle = { topic ->
                                selectedInterests = if (selectedInterests.contains(topic)) selectedInterests - topic else selectedInterests + topic
                            },
                            onNext = { stage = "signup_6" },
                        )
                        6 -> SignupContactsStep(
                            contactsSyncEnabled = contactsSyncOn,
                            onToggleContactsSync = { next ->
                                contactsSyncOn = next
                                com.kruz.app.data.KruzContactsManager.setContactsSyncEnabled(ctx, next)
                                if (next && pendingHashedContacts.isEmpty()) {
                                    contactsAutoPrompted = false
                                }
                            },
                            contactsGranted = contactsGranted,
                            contactsCount = pendingHashedContacts.size,
                            busy = contactsBusy,
                            statusMessage = contactsStatusMsg,
                            onAllowContacts = {
                                contactsSyncOn = true
                                com.kruz.app.data.KruzContactsManager.setContactsSyncEnabled(ctx, true)
                                if (com.kruz.app.data.KruzContactsManager.hasContactsPermission(ctx)) {
                                    contactsGranted = true
                                    contactsBusy = true
                                    contactsStatusMsg = null
                                    scope.launch {
                                        val entries = com.kruz.app.data.KruzContactsManager.readDeviceContacts(ctx, selectedDialCode)
                                        pendingHashedContacts = entries
                                        contactsBusy = false
                                        contactsStatusMsg = if (entries.isNotEmpty()) {
                                            "${entries.size} contacts ready. We'll notify you when friends join Kruz!"
                                        } else {
                                            "No phone contacts found on this device."
                                        }
                                    }
                                } else {
                                    contactsPermLauncher.launch(android.Manifest.permission.READ_CONTACTS)
                                }
                            },
                            onContinue = {
                                com.kruz.app.data.KruzContactsManager.setContactsSyncEnabled(ctx, contactsSyncOn)
                                stage = "signup_7"
                            },
                        )
                        else -> SignupStarterPackStep(
                            squads = starterSquads,
                            creators = starterCreators,
                            loading = starterLoading,
                            loadError = starterError,
                            onRetryLoad = { starterRetryNonce += 1 },
                            joinedSquads = joinedSquads,
                            onToggleSquad = { id ->
                                joinedSquads = if (joinedSquads.contains(id)) joinedSquads - id else joinedSquads + id
                            },
                            followedCreators = followedCreators,
                            onToggleCreator = { h ->
                                followedCreators = if (followedCreators.contains(h)) followedCreators - h else followedCreators + h
                            },
                            busy = signupBusy,
                            error = signupError,
                            onFinish = { submitRealSignup() },
                        )
                    }
                }
            }
        }
    }
    }

    if (isExpanded) {
        if (stage == "welcome") {
            Row(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                Box(modifier = Modifier.weight(1.1f).fillMaxHeight()) {
                    WelcomeMascotHeroOnly()
                }
                Box(
                    modifier = Modifier
                        .weight(0.9f)
                        .fillMaxHeight()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 440.dp)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0xFF151518))
                            .border(1.dp, Color(0xFF26262C), RoundedCornerShape(24.dp))
                            .padding(28.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        KruzLogoMark(size = 34.dp)
                        Text(
                            "Join the conversation",
                            color = Color.White,
                            fontFamily = KruzFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 24.sp,
                            letterSpacing = (-0.6).sp,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            "Pulses, Squads, Reels, Live Spaces, and encrypted chats across Nigeria & beyond.",
                            color = Color(0xFF9CA3AF),
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                        )
                        if (!welcomeNotice.isNullOrBlank()) {
                            Text(
                                welcomeNotice!!,
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OAuthPillButton(
                                label = "Google",
                                modifier = Modifier.weight(1f),
                                icon = { GoogleLogoMark(size = 18.dp) },
                                onClick = {
                                    launchOAuthFlow(ctx, scope, "google", { oauthBusy = it }, { welcomeNotice = it })
                                },
                            )
                            OAuthPillButton(
                                label = "Apple",
                                badge = "Soon",
                                modifier = Modifier.weight(1f),
                                icon = { AppleLogoMark(tint = Color.White, size = 18.dp) },
                                onClick = {
                                    launchOAuthFlow(ctx, scope, "apple", { oauthBusy = it }, { welcomeNotice = it })
                                },
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .clickable { stage = "signup_1" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("Get Started", color = Color.Black, fontSize = 15.5.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Row(
                            modifier = Modifier.clickable { stage = "login" }.padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Already have an account?", color = Color.White.copy(alpha = 0.85f), fontSize = 13.5.sp)
                            Text("Log in", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, textDecoration = TextDecoration.Underline)
                        }
                    }
                }
            }
        } else {
            Row(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
                Box(modifier = Modifier.weight(0.9f).fillMaxHeight().background(Color.Black)) {
                    WelcomeMascotHeroOnly()
                }
                Box(
                    modifier = Modifier
                        .weight(1.1f)
                        .fillMaxHeight()
                        .padding(horizontal = 32.dp, vertical = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = 500.dp)
                            .fillMaxWidth()
                            .heightIn(max = 740.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(24.dp))
                            .border(1.dp, p.borderHairline, RoundedCornerShape(24.dp)),
                    ) {
                        authContent()
                    }
                }
            }
        }
    } else if (layout.widthClass == KruzWidthClass.MEDIUM) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (stage == "welcome") Color.Black else p.bgCanvas)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = 500.dp)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(24.dp))
                    .then(if (stage == "welcome") Modifier else Modifier.border(1.dp, p.borderHairline, RoundedCornerShape(24.dp))),
            ) {
                authContent()
            }
        }
    } else {
        authContent()
    }
    }
}

@Composable
private fun WelcomeMascotHeroOnly() {
    val (lookX, lookY, blinkY) = rememberMascotAnimation(4600)
    val breathInf = rememberInfiniteTransition(label = "mascotBreathHero")
    val breathPhase by breathInf.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(3800, easing = LinearEasing), RepeatMode.Restart),
        label = "breathPhaseHero",
    )
    val bobDp = sin(breathPhase) * 2.5f
    val microTilt = sin(breathPhase + 0.6f) * 0.9f

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        val topGap = if (maxHeight < 620.dp) 16.dp else 44.dp
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 32.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                Text(
                    buildAnnotatedString {
                        append("kruz")
                        withStyle(SpanStyle(color = KruzBrandOrange)) { append(".") }
                    },
                    color = Color.White,
                    fontFamily = KruzFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 22.sp,
                    letterSpacing = (-0.9).sp,
                )
            }
            Spacer(Modifier.height(topGap))
            Box(
                modifier = Modifier
                    .rotate(-3f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFFF5F5F7))
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                Text("Your crowd", color = Color.Black, fontFamily = KruzFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 31.sp, letterSpacing = (-1.1).sp)
            }
            Box(
                modifier = Modifier
                    .offset(y = (-6).dp, x = 8.dp)
                    .rotate(2.2f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(KruzBrandOrange)
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                Text("all right here", color = Color.White, fontFamily = KruzFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 31.sp, letterSpacing = (-1.1).sp)
            }
        }
        Canvas(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.56f)
                .graphicsLayer {
                    translationY = bobDp.dp.toPx()
                    rotationZ = microTilt
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1.0f)
                },
        ) {
            val s = maxOf(size.width / 78f, size.height / 96f)
            val left = (size.width - 100f * s) / 2f
            val top = size.height * 0.01f
            translate(left = left, top = top) {
                scale(scaleX = s, scaleY = s, pivot = Offset.Zero) {
                    drawPath(WELCOME_MASCOT_PATH, color = KruzBrandOrange)
                    translate(left = lookX, top = lookY) {
                        rotate(degrees = 23f, pivot = Offset(42.5f, 43.0f)) {
                            scale(scaleX = 1f, scaleY = blinkY, pivot = Offset(42.5f, 43.0f)) {
                                drawRoundRect(color = Color.White, topLeft = Offset(39.7f, 36.6f), size = Size(5.6f, 12.8f), cornerRadius = CornerRadius(2.8f, 2.8f))
                            }
                        }
                        rotate(degrees = -23f, pivot = Offset(57.5f, 43.0f)) {
                            scale(scaleX = 1f, scaleY = blinkY, pivot = Offset(57.5f, 43.0f)) {
                                drawRoundRect(color = Color.White, topLeft = Offset(54.7f, 36.6f), size = Size(5.6f, 12.8f), cornerRadius = CornerRadius(2.8f, 2.8f))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Pure wide single triangle path extending seamlessly off both sides & past bottom (zero rectangle). */
private val WELCOME_MASCOT_PATH: Path by lazy {
    Path().apply {
        moveTo(44.5f, 14.0f)
        quadraticTo(50.0f, 5.0f, 55.5f, 14.0f)
        lineTo(132.0f, 146.0f)
        lineTo(-32.0f, 146.0f)
        close()
    }
}

/**
 * Welcome Screen honoring https://pin.it/2Dv0awXh4 in Kruz #000000 + #FF4F04 identity.
 * Lively 4.6s mascot breathing bob, micro-tilt, organic gaze & crisp double-blink.
 */
@Composable
private fun WelcomeMascotScreen(
    noticeMessage: String? = null,
    oauthBusy: Boolean = false,
    onGoogleLogin: () -> Unit = {},
    onAppleLogin: () -> Unit = {},
    onGetStarted: () -> Unit,
    onLogin: () -> Unit,
) {
    val (lookX, lookY, blinkY) = rememberMascotAnimation(4600)
    val breathInf = rememberInfiniteTransition(label = "mascotBreath")
    val breathPhase by breathInf.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(3800, easing = LinearEasing), RepeatMode.Restart),
        label = "breathPhase",
    )
    val bobDp = sin(breathPhase) * 2.5f
    val microTilt = sin(breathPhase + 0.6f) * 0.9f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    buildAnnotatedString {
                        append("kruz")
                        withStyle(SpanStyle(color = KruzBrandOrange)) { append(".") }
                    },
                    color = Color.White,
                    fontFamily = KruzFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 21.sp,
                    letterSpacing = (-0.9).sp,
                )
            }

            Spacer(Modifier.height(52.dp))

            Box(
                modifier = Modifier
                    .rotate(-3f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFFF5F5F7))
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                Text(
                    "Your crowd",
                    color = Color.Black,
                    fontFamily = KruzFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 31.sp,
                    letterSpacing = (-1.1).sp,
                )
            }

            Box(
                modifier = Modifier
                    .offset(y = (-6).dp, x = 8.dp)
                    .rotate(2.2f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(KruzBrandOrange)
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                Text(
                    "all right here",
                    color = Color.White,
                    fontFamily = KruzFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 31.sp,
                    letterSpacing = (-1.1).sp,
                )
            }

            Spacer(Modifier.height(22.dp))

            Text(
                "Hang out, share moments, stay close.",
                color = Color.White.copy(alpha = 0.68f),
                fontSize = 14.5.sp,
                lineHeight = 21.sp,
                textAlign = TextAlign.Center,
            )
        }

        // Pure single triangle (NO bottom rectangle!) — diagonal edges bleed straight past sides & bottom
        Canvas(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.56f)
                .graphicsLayer {
                    translationY = bobDp.dp.toPx()
                    rotationZ = microTilt
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1.0f)
                },
        ) {
            val s = maxOf(size.width / 78f, size.height / 96f)
            val left = (size.width - 100f * s) / 2f
            val top = size.height * 0.01f
            translate(left = left, top = top) {
                scale(scaleX = s, scaleY = s, pivot = Offset.Zero) {
                    drawPath(WELCOME_MASCOT_PATH, color = KruzBrandOrange)
                    translate(left = lookX, top = lookY) {
                        rotate(degrees = 23f, pivot = Offset(42.5f, 43.0f)) {
                            scale(scaleX = 1f, scaleY = blinkY, pivot = Offset(42.5f, 43.0f)) {
                                drawRoundRect(
                                    color = Color.White,
                                    topLeft = Offset(39.7f, 36.6f),
                                    size = Size(5.6f, 12.8f),
                                    cornerRadius = CornerRadius(2.8f, 2.8f),
                                )
                            }
                        }
                        rotate(degrees = -23f, pivot = Offset(57.5f, 43.0f)) {
                            scale(scaleX = 1f, scaleY = blinkY, pivot = Offset(57.5f, 43.0f)) {
                                drawRoundRect(
                                    color = Color.White,
                                    topLeft = Offset(54.7f, 36.6f),
                                    size = Size(5.6f, 12.8f),
                                    cornerRadius = CornerRadius(2.8f, 2.8f),
                                )
                            }
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            if (!noticeMessage.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xE618181C))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Text(
                        noticeMessage,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xE618181C))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                        .clickable(enabled = !oauthBusy, onClick = onGoogleLogin),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                ) {
                    GoogleLogoMark(size = 17.dp)
                    Text("Google", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC18181C))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .clickable(onClick = onAppleLogin),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                ) {
                    AppleLogoMark(tint = Color.White.copy(alpha = 0.9f), size = 17.dp)
                    Text("Apple", color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text("Soon", color = Color.White.copy(alpha = 0.85f), fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(onClick = onGetStarted),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Get Started",
                    color = Color.Black,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }

            Row(
                modifier = Modifier
                    .clickable(onClick = onLogin)
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Already have an account?",
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = 13.5.sp,
                )
                Text(
                    "Log in",
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textDecoration = TextDecoration.Underline,
                )
            }
        }
    }
}

/** Crisp 4-color Google "G" mark drawn with native Canvas (zero plain letters). */
@Composable
private fun GoogleLogoMark(size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val stroke = w * 0.21f
        val pad = stroke / 2f
        val arcSize = Size(w - stroke, w - stroke)
        val topLeft = Offset(pad, pad)
        drawArc(Color(0xFFEA4335), startAngle = -155f, sweepAngle = 110f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
        drawArc(Color(0xFFFBBC05), startAngle = 138f, sweepAngle = 70f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
        drawArc(Color(0xFF34A853), startAngle = 38f, sweepAngle = 102f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
        drawArc(Color(0xFF4285F4), startAngle = -12f, sweepAngle = 54f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
        drawLine(
            color = Color(0xFF4285F4),
            start = Offset(w * 0.50f, w * 0.50f),
            end = Offset(w - pad * 0.45f, w * 0.50f),
            strokeWidth = stroke * 0.92f,
            cap = StrokeCap.Butt,
        )
    }
}

/** Crisp official Apple silhouette mark drawn with exact 24x24 cubic Bezier geometry. */
@Composable
private fun AppleLogoMark(tint: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val sx = this.size.width / 24f
        val sy = this.size.height / 24f
        scale(sx, sy, pivot = Offset.Zero) {
            val body = Path().apply {
                moveTo(17.05f, 20.28f)
                cubicTo(16.07f, 21.23f, 15.00f, 21.08f, 13.97f, 20.63f)
                cubicTo(12.88f, 20.17f, 11.88f, 20.15f, 10.73f, 20.63f)
                cubicTo(9.29f, 21.25f, 8.53f, 21.07f, 7.67f, 20.28f)
                cubicTo(2.79f, 15.25f, 3.51f, 7.59f, 9.05f, 7.31f)
                cubicTo(10.40f, 7.38f, 11.34f, 8.05f, 12.13f, 8.11f)
                cubicTo(13.31f, 7.87f, 14.44f, 7.18f, 15.70f, 7.27f)
                cubicTo(17.21f, 7.39f, 18.35f, 7.99f, 19.10f, 9.07f)
                cubicTo(15.98f, 10.94f, 16.72f, 15.05f, 19.58f, 16.20f)
                cubicTo(19.01f, 17.70f, 18.27f, 19.19f, 17.04f, 20.29f)
                close()
            }
            val leaf = Path().apply {
                moveTo(12.03f, 7.25f)
                cubicTo(11.88f, 5.02f, 13.69f, 3.18f, 15.77f, 3.00f)
                cubicTo(16.06f, 5.58f, 13.43f, 7.50f, 12.03f, 7.25f)
                close()
            }
            drawPath(body, color = tint)
            drawPath(leaf, color = tint)
        }
    }
}

/** Crisp Phosphor-matched Eye / EyeSlash toggle icon using native Canvas / KruzIcons. */
@Composable
private fun KruzEyeToggleIcon(visible: Boolean, tint: Color, size: Dp = 18.dp) {
    if (visible) {
        Icon(KruzIcons.EyeSlash, contentDescription = "Hide password", tint = tint, modifier = Modifier.size(size))
    } else {
        Canvas(modifier = Modifier.size(size)) {
            val sx = this.size.width / 24f
            val sy = this.size.height / 24f
            val stroke = Stroke(width = 1.9f, cap = StrokeCap.Round)
            scale(sx, sy, pivot = Offset.Zero) {
                val eye = Path().apply {
                    moveTo(2.4f, 12f)
                    cubicTo(4.8f, 7.6f, 8.2f, 5.4f, 12f, 5.4f)
                    cubicTo(15.8f, 5.4f, 19.2f, 7.6f, 21.6f, 12f)
                    cubicTo(19.2f, 16.4f, 15.8f, 18.6f, 12f, 18.6f)
                    cubicTo(8.2f, 18.6f, 4.8f, 16.4f, 2.4f, 12f)
                    close()
                }
                drawPath(eye, color = tint, style = stroke)
                drawCircle(color = tint, radius = 3.0f, center = Offset(12f, 12f), style = stroke)
            }
        }
    }
}

/** Redesigned high-craft Login screen (balanced spacing, real Google/Apple vectors, subtle live logo blink). */
@Composable
private fun LoginAuthScreen(
    identifier: String,
    onIdentifierChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    showPassword: Boolean,
    onToggleShowPassword: () -> Unit,
    error: String?,
    busy: Boolean,
    forgotSent: Boolean,
    onForgotPassword: () -> Unit,
    onBack: () -> Unit,
    onSwitchToSignup: () -> Unit,
    onGoogleLogin: () -> Unit,
    onAppleLogin: () -> Unit,
    onSubmit: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val (_, _, blinkY) = rememberMascotAnimation(4400)
    val canLogin = !busy &&
        (AUTH_EMAIL_REGEX.matches(identifier.trim()) || com.kruz.app.data.KruzContactsManager.looksLikePhoneNumber(identifier.trim())) &&
        password.length >= 6

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgCanvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        // Clean top bar with circular back + centered 34.dp blinking logo
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(p.bgCard)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(16.dp))
            }
            KruzLogoMark(
                size = 34.dp,
                eyeBlinkScaleY = blinkY,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(Modifier.height(26.dp))

            Text(
                "Welcome back",
                color = p.inkPrimary,
                fontFamily = KruzFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 28.sp,
                letterSpacing = (-0.9).sp,
            )
            Text(
                "Pick up right where you left off.",
                color = p.inkMuted,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 5.dp),
            )

            Spacer(Modifier.height(28.dp))

            AuthCleanField(
                value = identifier,
                onValueChange = onIdentifierChange,
                placeholder = "Email, phone, or @username",
                keyboardType = KeyboardType.Email,
            )

            Spacer(Modifier.height(12.dp))

            AuthCleanField(
                value = password,
                onValueChange = onPasswordChange,
                placeholder = "Password",
                isPassword = !showPassword,
                trailing = {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onToggleShowPassword),
                        contentAlignment = Alignment.Center,
                    ) {
                        KruzEyeToggleIcon(visible = showPassword, tint = p.inkMuted, size = 18.dp)
                    }
                },
            )

            if (error != null) {
                Text(
                    error,
                    color = if (error.contains("coming soon", ignoreCase = true)) p.inkSecondary else KruzBrandOrange,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 8.dp, start = 2.dp),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    if (forgotSent) "Reset link sent" else "Forgot password?",
                    color = if (forgotSent) Color(0xFF10B981) else KruzBrandOrange,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(onClick = onForgotPassword),
                )
            }

            AuthPrimaryButton(
                label = if (busy) "Signing in..." else "Log in",
                enabled = canLogin,
                onClick = onSubmit,
            )

            Spacer(Modifier.height(24.dp))

            // Clean "or continue with" divider
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                HorizontalDivider(modifier = Modifier.weight(1f), color = p.borderHairline)
                Text("or continue with", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                HorizontalDivider(modifier = Modifier.weight(1f), color = p.borderHairline)
            }

            Spacer(Modifier.height(16.dp))

            // 2-column side-by-side OAuth pill buttons with real custom vector icons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OAuthPillButton(
                    label = "Google",
                    modifier = Modifier.weight(1f),
                    icon = { GoogleLogoMark(size = 18.dp) },
                    onClick = onGoogleLogin,
                )
                OAuthPillButton(
                    label = "Apple",
                    badge = "Soon",
                    modifier = Modifier.weight(1f),
                    icon = { AppleLogoMark(tint = p.inkPrimary, size = 18.dp) },
                    onClick = onAppleLogin,
                )
            }
        }

        // Balanced pinned bottom link
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 18.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Don't have an account? ", color = p.inkMuted, fontSize = 13.5.sp)
            Text(
                "Sign up",
                color = KruzBrandOrange,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = onSwitchToSignup),
            )
        }
    }
}

@Composable
private fun OAuthPillButton(
    label: String,
    modifier: Modifier = Modifier,
    badge: String? = null,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Row(
        modifier = modifier
            .height(50.dp)
            .clip(CircleShape)
            .background(p.bgSubtle)
            .border(1.dp, p.borderHairline, CircleShape)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
    ) {
        icon()
        Text(label, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        if (!badge.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(p.bgCard)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(badge, color = p.inkMuted, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Shared onboarding chrome: back button + 6-segment thin 3dp progress bar + optional Skip. */
@Composable
private fun SignupOnboardingScaffold(
    step: Int,
    totalSteps: Int,
    showSkip: Boolean,
    trailingActionLabel: String? = null,
    onTrailingAction: (() -> Unit)? = null,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalKruzPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgCanvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(p.bgCard)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(16.dp))
            }

            // 6-segment thin 3.dp progress bar
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (i in 1..totalSteps) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(if (i <= step) KruzBrandOrange else p.borderHairline),
                    )
                }
            }

            if (showSkip) {
                Text(
                    "Skip",
                    color = p.inkMuted,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clickable(onClick = onSkip)
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                )
            } else if (!trailingActionLabel.isNullOrBlank() && onTrailingAction != null) {
                Text(
                    trailingActionLabel,
                    color = KruzBrandOrange,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable(onClick = onTrailingAction)
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                )
            } else {
                Spacer(Modifier.width(36.dp))
            }
        }

        Spacer(Modifier.height(14.dp))
        content()
    }
}

/** Step 1: Create Account & Age (Full Name with counter, compulsory Phone Number + Email, DOB, Gender). */
@Composable
private fun ColumnScope.SignupAccountStep(
    fullName: String,
    onFullNameChange: (String) -> Unit,
    countryCode: String,
    dialCode: String,
    onSelectCountry: (String, String) -> Unit,
    phoneNumber: String,
    onPhoneNumberChange: (String) -> Unit,
    optionalEmail: String,
    onOptionalEmailChange: (String) -> Unit,
    monthIdx: Int,
    onMonthChange: (Int) -> Unit,
    day: Int,
    onDayChange: (Int) -> Unit,
    year: Int,
    onYearChange: (Int) -> Unit,
    gender: String,
    onGenderChange: (String) -> Unit,
    error: String?,
    oauthProvider: String? = null,
    oauthBusy: Boolean = false,
    onGoogleSignUp: () -> Unit = {},
    onAppleSignUp: () -> Unit = {},
    onSwitchToLogin: () -> Unit,
    onNext: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val isOAuthMode = !oauthProvider.isNullOrBlank()
    val oauthLabel = if (oauthProvider.equals("apple", ignoreCase = true)) "Apple" else "Google"
    var activeDobPicker by remember { mutableStateOf<String?>(null) } // null | "month" | "day" | "year"
    var showCountryPicker by remember { mutableStateOf(false) }
    val maxDay = daysInGregorianMonth(monthIdx, year)
    val safeDay = day.coerceIn(1, maxDay)
    val age = exactAgeYears(monthIdx, safeDay, year)
    val phoneValid = com.kruz.app.data.KruzContactsManager.normalizePhoneE164(phoneNumber.trim(), dialCode) != null
    val emailValid = AUTH_EMAIL_REGEX.matches(optionalEmail.trim())
    val canProceed = fullName.trim().isNotEmpty() && phoneValid && emailValid && gender.isNotBlank()

    Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState()),
    ) {
        Text(
            "Create your account",
            color = p.inkPrimary,
            fontFamily = KruzFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 27.sp,
            letterSpacing = (-0.8).sp,
        )
        Text(
            if (isOAuthMode) {
                "Finish setting up your Kruz account. Your $oauthLabel email is verified, so you can skip creating a password."
            } else {
                "Tell us a few basics to get started."
            },
            color = p.inkMuted,
            fontSize = 13.5.sp,
            lineHeight = 19.sp,
            modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
        )
        if (isOAuthMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x1F10B981))
                    .border(1.dp, Color(0x4710B981), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(KruzIcons.CheckBold, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(14.dp))
                Text(
                    "Signed in with $oauthLabel. Complete your details below.",
                    color = Color(0xFF10B981),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OAuthPillButton(
                    label = "Google",
                    modifier = Modifier.weight(1f),
                    icon = { GoogleLogoMark(size = 17.dp) },
                    onClick = { if (!oauthBusy) onGoogleSignUp() },
                )
                OAuthPillButton(
                    label = "Apple",
                    badge = "Soon",
                    modifier = Modifier.weight(1f),
                    icon = { AppleLogoMark(tint = p.inkPrimary, size = 17.dp) },
                    onClick = onAppleSignUp,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HorizontalDivider(modifier = Modifier.weight(1f), color = p.borderHairline)
                Text("or sign up with email", color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                HorizontalDivider(modifier = Modifier.weight(1f), color = p.borderHairline)
            }
        }

        // Full Name + live counter
        AuthCleanField(
            value = fullName,
            onValueChange = onFullNameChange,
            placeholder = "Full name",
            trailing = {
                Text(
                    "${fullName.length}/16",
                    color = p.inkMuted,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            },
        )

        Spacer(Modifier.height(14.dp))

        // Phone Number field + Country code selector + Email
        Text(
            "Phone number",
            color = p.inkPrimary,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .height(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(p.bgSubtle)
                    .border(1.dp, if (showCountryPicker) KruzBrandOrange else p.borderHairline, RoundedCornerShape(14.dp))
                    .clickable { showCountryPicker = !showCountryPicker }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "$countryCode $dialCode",
                    color = p.inkPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                AuthCleanField(
                    value = phoneNumber,
                    onValueChange = onPhoneNumberChange,
                    placeholder = "803 123 4567",
                    keyboardType = KeyboardType.Phone,
                )
            }
        }
        if (showCountryPicker) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                com.kruz.app.data.KruzContactsManager.COUNTRY_DIAL_CODES.forEach { cc ->
                    val active = cc.code == countryCode && cc.dial == dialCode
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (active) KruzBrandOrange else p.bgSubtle)
                            .border(1.dp, if (active) Color.Transparent else p.borderHairline, CircleShape)
                            .clickable {
                                onSelectCountry(cc.code, cc.dial)
                                showCountryPicker = false
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            cc.label,
                            color = if (active) Color.White else p.inkPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Email address", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
            if (isOAuthMode) {
                Text(
                    "Verified via $oauthLabel",
                    color = Color(0xFF10B981),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        AuthCleanField(
            value = optionalEmail,
            onValueChange = { if (!isOAuthMode) onOptionalEmailChange(it) },
            placeholder = "Email address",
            keyboardType = KeyboardType.Email,
            readOnly = isOAuthMode,
            trailing = if (isOAuthMode) {
                { Icon(KruzIcons.CheckBold, contentDescription = "Verified", tint = Color(0xFF10B981), modifier = Modifier.size(15.dp)) }
            } else null,
        )
        Spacer(Modifier.height(18.dp))

        // Date of birth + live calculated age badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Date of birth", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(KruzBrandOrange.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    "$age years old",
                    color = KruzBrandOrange,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DobSelectorPill(
                label = "Month",
                value = MONTHS[monthIdx],
                active = activeDobPicker == "month",
                modifier = Modifier.weight(1.2f),
                onClick = { activeDobPicker = if (activeDobPicker == "month") null else "month" },
            )
            DobSelectorPill(
                label = "Day",
                value = safeDay.toString(),
                active = activeDobPicker == "day",
                modifier = Modifier.weight(0.9f),
                onClick = { activeDobPicker = if (activeDobPicker == "day") null else "day" },
            )
            DobSelectorPill(
                label = "Year",
                value = year.toString(),
                active = activeDobPicker == "year",
                modifier = Modifier.weight(1.1f),
                onClick = { activeDobPicker = if (activeDobPicker == "year") null else "year" },
            )
        }

        AnimatedVisibility(visible = activeDobPicker != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 4.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                when (activeDobPicker) {
                    "month" -> MONTHS.forEachIndexed { idx, m ->
                        val sel = idx == monthIdx
                        DobOptionChip(m, sel) { onMonthChange(idx); activeDobPicker = null }
                    }
                    "day" -> (1..maxDay).forEach { d ->
                        DobOptionChip(d.toString(), d == safeDay) { onDayChange(d); activeDobPicker = null }
                    }
                    "year" -> YEARS.forEach { y ->
                        DobOptionChip(y.toString(), y == year) { onYearChange(y); activeDobPicker = null }
                    }
                }
            }
        }

        Text(
            "Phone number and birthday stay private.",
            color = p.inkMuted,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 8.dp, bottom = 14.dp),
        )

        // Gender selection
        Text(
            "Gender",
            color = p.inkPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        val genderRows = listOf(
            listOf("female" to "Female", "male" to "Male"),
            listOf("non_binary" to "Non-binary", "prefer_not_to_say" to "Prefer not to say"),
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 10.dp)) {
            genderRows.forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pair.forEach { (value, label) ->
                        val active = gender == value
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) KruzBrandOrange.copy(alpha = 0.14f) else p.bgSubtle)
                                .border(
                                    width = if (active) 1.5.dp else 1.dp,
                                    color = if (active) KruzBrandOrange else p.borderHairline,
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .clickable { onGenderChange(value) }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label,
                                color = if (active) KruzBrandOrange else p.inkPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
        if (error != null) {
            Text(
                error,
                color = KruzBrandOrange,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
    }

    val uriHandler = LocalUriHandler.current
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("By continuing, you agree to Kruz's ", color = p.inkMuted, fontSize = 12.sp)
        Text(
            "Terms",
            color = KruzBrandOrange,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier.clickable {
                runCatching { uriHandler.openUri("https://kruzsocial.xyz/terms") }
            },
        )
        Text(" and ", color = p.inkMuted, fontSize = 12.sp)
        Text(
            "Privacy Policy",
            color = KruzBrandOrange,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier.clickable {
                runCatching { uriHandler.openUri("https://kruzsocial.xyz/privacy") }
            },
        )
        Text(".", color = p.inkMuted, fontSize = 12.sp)
    }
    AuthPrimaryButton("Next", enabled = canProceed, onClick = onNext)
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun DobSelectorPill(
    label: String,
    value: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Column(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(p.bgSubtle)
            .border(if (active) 1.5.dp else 1.dp, if (active) KruzBrandOrange else p.borderHairline, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(label, color = if (active) KruzBrandOrange else p.inkMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
        Text(value, color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun DobOptionChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalKruzPalette.current
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) KruzBrandOrange else p.bgSubtle)
            .border(1.dp, if (selected) KruzBrandOrange else p.borderHairline, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
    ) {
        Text(text, color = if (selected) Color.White else p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Step 2: Password with 3-segment strength bar & compact 2-item inline checklist. */
@Composable
private fun ColumnScope.SignupPasswordStep(
    password: String,
    onPasswordChange: (String) -> Unit,
    showPassword: Boolean,
    onToggleShow: () -> Unit,
    error: String?,
    onNext: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val hasLen = password.length >= 8
    val hasNumOrSym = password.any { it.isDigit() || !it.isLetterOrDigit() }
    val score = listOf(hasLen, hasNumOrSym, password.length >= 11 && password.any { it.isUpperCase() }).count { it }
    val strengthColor = when (score) {
        0, 1 -> KruzBrandOrange
        2 -> Color(0xFFF59E0B)
        else -> Color(0xFF10B981)
    }
    val strengthLabel = when {
        password.isEmpty() -> ""
        score <= 1 -> "Weak"
        score == 2 -> "Good"
        else -> "Strong"
    }

    Text(
        "You'll need a password",
        color = p.inkPrimary,
        fontFamily = KruzFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 27.sp,
        letterSpacing = (-0.8).sp,
    )
    Text(
        "Make sure it's 8 characters or more.",
        color = p.inkMuted,
        fontSize = 14.sp,
        modifier = Modifier.padding(top = 4.dp, bottom = 24.dp),
    )

    AuthCleanField(
        value = password,
        onValueChange = onPasswordChange,
        placeholder = "Create password",
        isPassword = !showPassword,
        trailing = {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleShow),
                contentAlignment = Alignment.Center,
            ) {
                KruzEyeToggleIcon(visible = showPassword, tint = p.inkMuted, size = 18.dp)
            }
        },
    )

    Spacer(Modifier.height(14.dp))

    // Minimal 3-segment strength meter
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (i in 1..3) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(if (password.isNotEmpty() && i <= maxOf(1, score)) strengthColor else p.bgCard),
                )
            }
        }
        if (strengthLabel.isNotEmpty()) {
            Text(strengthLabel, color = strengthColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }

    Spacer(Modifier.height(16.dp))

    // Clean vertical 3-item security checklist
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PwCheckItem("At least 8 characters", hasLen)
        PwCheckItem("Contains a number or symbol", hasNumOrSym)
        PwCheckItem("11+ characters with uppercase", password.length >= 11 && password.any { it.isUpperCase() })
    }

    Spacer(Modifier.weight(1f))
    if (error != null) {
        Text(
            error,
            color = KruzBrandOrange,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(bottom = 10.dp),
        )
    }
    Text(
        "Use a password you don't use anywhere else.",
        color = p.inkMuted,
        fontSize = 12.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
    )
    AuthPrimaryButton("Next", enabled = hasLen, onClick = onNext)
    Spacer(Modifier.height(18.dp))
}

@Composable
private fun PwCheckItem(label: String, met: Boolean) {
    val p = LocalKruzPalette.current
    val emerald = Color(0xFF10B981)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .size(17.dp)
                .clip(CircleShape)
                .background(if (met) emerald.copy(alpha = 0.16f) else p.bgSubtle)
                .border(1.dp, if (met) emerald else p.borderHairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (met) Icon(KruzIcons.CheckBold, contentDescription = null, tint = emerald, modifier = Modifier.size(10.dp))
        }
        Text(label, color = if (met) p.inkPrimary else p.inkMuted, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
    }
}

/** Step 3: @Username & Real Device Profile Photo Picker (no preset avatar row). */
@Composable
private fun ColumnScope.SignupUsernameStep(
    fullName: String,
    handle: String,
    handleStatus: String,
    handleError: String? = null,
    suggestions: List<String>,
    suggestionsLoading: Boolean,
    onHandleChange: (String) -> Unit,
    onPickSuggestion: (String) -> Unit,
    onRetryCheck: () -> Unit,
    pickedBitmap: ImageBitmap?,
    avatarUrl: String? = null,
    hasPickedPhoto: Boolean,
    onPickPhoto: () -> Unit,
    onRemovePhoto: () -> Unit,
    onNext: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val validation = remember(handle) { KruzHandleValidator.validate(handle) }
    val available = validation.valid && (handleStatus == "available" || handleStatus == "reserved_for_you")

    Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState()),
    ) {
        Text(
            "What should we call you?",
            color = p.inkPrimary,
            fontFamily = KruzFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 27.sp,
            letterSpacing = (-0.8).sp,
        )
        Text(
            "Your @username is unique. You can change it up to twice every 14 days.",
            color = p.inkMuted,
            fontSize = 13.5.sp,
            modifier = Modifier.padding(top = 4.dp, bottom = 20.dp),
        )

        // Live Kruz mini profile preview card with real device photo picker
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(p.bgSubtle)
                .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(modifier = Modifier.clickable(onClick = onPickPhoto)) {
                KruzAvatar(
                    initials = fullName.take(2).uppercase(),
                    colorHex = 0xFF2E323B,
                    drawableRes = null,
                    avatarUrl = if (pickedBitmap == null) avatarUrl else null,
                    customBitmap = pickedBitmap,
                    size = 64.dp,
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(KruzBrandOrange)
                        .border(2.dp, p.bgSubtle, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.CameraBold, contentDescription = "Pick photo", tint = Color.White, modifier = Modifier.size(12.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    fullName.trim().ifBlank { "Your name" },
                    color = p.inkPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "@${handle.ifBlank { "username" }}",
                    color = p.inkMuted,
                    fontSize = 13.sp,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(KruzBrandOrange.copy(alpha = 0.14f))
                            .clickable(onClick = onPickPhoto)
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(KruzIcons.CameraBold, contentDescription = null, tint = KruzBrandOrange, modifier = Modifier.size(12.dp))
                        Text(
                            if (hasPickedPhoto) "Change" else "Add photo",
                            color = KruzBrandOrange,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (hasPickedPhoto) {
                        Text(
                            "Remove",
                            color = p.inkMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable(onClick = onRemovePhoto),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        AuthCleanField(
            value = handle,
            onValueChange = onHandleChange,
            placeholder = "username",
            leading = {
                Text("@", color = KruzBrandOrange, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            },
            trailing = {
                when (handleStatus) {
                    "checking" -> androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 1.8.dp,
                        color = p.inkMuted,
                    )
                    "available", "reserved_for_you" -> if (available) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF10B981)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.CheckBold, contentDescription = "Available", tint = Color.White, modifier = Modifier.size(11.dp))
                        }
                    }
                    "taken", "waitlist_reserved", "public_figure_reserved", "reserved", "invalid" -> Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(p.crimson),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.XBold, contentDescription = "Unavailable", tint = Color.White, modifier = Modifier.size(10.dp))
                    }
                }
            },
        )

        if (handle.isNotEmpty() && handleStatus != "idle") {
            val (msg, clr) = when (handleStatus) {
                "checking" -> "Checking @$handle..." to p.inkMuted
                "reserved_for_you" -> "@$handle is reserved for you on the waitlist!" to Color(0xFF10B981)
                "public_figure_reserved" -> "@$handle is reserved for a notable public figure or brand. Contact verification to claim it." to p.crimson
                "waitlist_reserved" -> "@$handle has been reserved on the waitlist. Please choose another." to p.crimson
                "taken" -> "@$handle has already been used. Please choose another." to p.crimson
                "reserved" -> "@$handle is reserved by Kruz. Pick another username." to p.crimson
                "invalid" -> (handleError ?: "Only letters, numbers, and underscores (_) are allowed — no spaces or signs.") to p.crimson
                "error" -> "Couldn't check username · Tap to retry" to KruzBrandOrange
                else -> "@$handle is available" to Color(0xFF10B981)
            }
            Text(
                msg,
                color = clr,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .then(if (handleStatus == "error") Modifier.clickable(onClick = onRetryCheck) else Modifier)
                    .padding(top = 8.dp, start = 4.dp),
            )
        }

        Spacer(Modifier.height(16.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Available suggestions", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            if (suggestionsLoading) {
                androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.size(11.dp),
                    strokeWidth = 1.5.dp,
                    color = p.inkMuted,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            suggestions.forEach { s ->
                val sel = handle == s
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (sel) p.btnSolidBg else p.bgSubtle)
                        .clickable { onPickSuggestion(s) }
                        .padding(horizontal = 13.dp, vertical = 7.dp),
                ) {
                    Text(
                        "@$s",
                        color = if (sel) p.btnSolidInk else p.inkPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        if (!suggestionsLoading && suggestions.isEmpty()) {
            Text(
                "Tap to refresh suggestions",
                color = KruzBrandOrange,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onRetryCheck).padding(top = 6.dp),
            )
        }
    }

    AuthPrimaryButton("Next", enabled = available, onClick = onNext)
    Spacer(Modifier.height(18.dp))
}

/** Step 4: Home Hub (Cities, Communities, Campuses — NOT university-only, editorial hairline list). */
@Composable
private fun ColumnScope.SignupHomeHubStep(
    selectedHub: String,
    query: String,
    onQueryChange: (String) -> Unit,
    onSelect: (String) -> Unit,
    onNext: () -> Unit,
) {
    val p = LocalKruzPalette.current
    var filter by remember { mutableStateOf("All") } // "All" | "Cities" | "Universities" | "Polytechnics" | "Colleges"
    val filtered = remember(query, filter) {
        HOME_HUBS.filter { hub ->
            val kindOk = when (filter) {
                "Cities" -> hub.kind == "city" || hub.kind == "community"
                "Universities" -> hub.kind == "University"
                "Polytechnics" -> hub.kind == "Polytechnic"
                "Colleges" -> hub.kind == "College"
                else -> true
            }
            val qOk = query.isBlank() ||
                hub.name.contains(query, ignoreCase = true) ||
                hub.subtitle.contains(query, ignoreCase = true)
            kindOk && qOk
        }
    }

    Text(
        "Pick your home hub",
        color = p.inkPrimary,
        fontFamily = KruzFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 27.sp,
        letterSpacing = (-0.8).sp,
    )
    Text(
        "Follow local trends in your city, campus, or community. You can only change your school or hub once every 14 days.",
        color = p.inkMuted,
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
    )

    // Compact search pill
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(CircleShape)
            .background(p.bgSubtle)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(KruzIcons.MagnifyingGlassBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(16.dp))
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            cursorBrush = SolidColor(KruzBrandOrange),
            textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp, fontFamily = KruzFontFamily),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (query.isEmpty()) Text("Search cities, campuses, or hubs...", color = p.inkMuted, fontSize = 13.5.sp)
                inner()
            },
        )
    }

    Spacer(Modifier.height(10.dp))

    // Crisp scrollable filter pills covering Cities, Universities, Polytechnics, Colleges
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf("All", "Cities", "Universities", "Polytechnics", "Colleges").forEach { tab ->
            val sel = filter == tab
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (sel) p.btnSolidBg else p.bgSubtle)
                    .clickable { filter = tab }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text(tab, color = if (sel) p.btnSolidInk else p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
        }
    }

    Spacer(Modifier.height(8.dp))

    // Clean editorial hairline list (NO bulky bordered boxes)
    LazyColumn(
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(bottom = 8.dp),
    ) {
        items(filtered, key = { it.id }) { hub ->
            val sel = selectedHub.equals(hub.id, ignoreCase = true)
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(hub.id) }
                        .padding(vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    KruzCampusLogoBadge(
                        code = hub.code,
                        name = hub.name,
                        logoUrl = hub.logoUrl,
                        colorHex = hub.colorHex,
                        size = 38.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(hub.name, color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(hub.subtitle, color = p.inkMuted, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(if (sel) KruzBrandOrange else Color.Transparent)
                            .border(if (sel) 0.dp else 1.5.dp, if (sel) Color.Transparent else p.borderHairline, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (sel) Icon(KruzIcons.CheckBold, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                    }
                }
                HorizontalDivider(color = p.borderHairline.copy(alpha = 0.65f))
            }
        }
    }

    Spacer(Modifier.height(10.dp))
    AuthPrimaryButton(
        label = if (selectedHub.isNotBlank()) "Continue with $selectedHub" else "Choose your school or hub",
        enabled = selectedHub.isNotBlank(),
        onClick = onNext,
    )
    Spacer(Modifier.height(18.dp))
}

/** Step 5: Interests — Kruz 2-column categorized editorial bento grid (zero empty bottom void). */
@Composable
private fun ColumnScope.SignupInterestsStep(
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onNext: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val ready = selected.size >= 3

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "What do you want to see?",
                color = p.inkPrimary,
                fontFamily = KruzFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 25.sp,
                letterSpacing = (-0.7).sp,
                lineHeight = 30.sp,
            )
            Text(
                "Pick at least 3 to shape your feed.",
                color = p.inkMuted,
                fontSize = 13.5.sp,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .padding(top = 4.dp)
                .clip(CircleShape)
                .background(if (ready) KruzBrandOrange.copy(alpha = 0.14f) else p.bgSubtle)
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Text(
                "${selected.size} picked",
                color = if (ready) KruzBrandOrange else p.inkMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }

    Spacer(Modifier.height(14.dp))

    LazyColumn(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 12.dp),
    ) {
        INTEREST_CATEGORIES.forEach { cat ->
            item(key = "cat_${cat.title}") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        cat.title,
                        color = p.inkSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.2.sp,
                        modifier = Modifier.padding(start = 2.dp),
                    )
                    cat.items.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            pair.forEach { tile ->
                                val sel = selected.contains(tile.id)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (sel) KruzBrandOrange.copy(alpha = 0.08f) else p.bgSubtle)
                                        .border(
                                            width = if (sel) 1.5.dp else 1.dp,
                                            color = if (sel) KruzBrandOrange else p.borderHairline,
                                            shape = RoundedCornerShape(16.dp),
                                        )
                                        .clickable { onToggle(tile.id) }
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                ) {
                                    // Top-right selection circle
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(if (sel) KruzBrandOrange else Color.Transparent)
                                            .border(
                                                width = if (sel) 0.dp else 1.3.dp,
                                                color = if (sel) Color.Transparent else p.borderHairline,
                                                shape = CircleShape,
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (sel) Icon(KruzIcons.CheckBold, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                                    }

                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(end = 20.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .clip(RoundedCornerShape(9.dp))
                                                .background(if (sel) KruzBrandOrange.copy(alpha = 0.16f) else p.bgCard),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                tile.icon,
                                                contentDescription = null,
                                                tint = if (sel) KruzBrandOrange else p.inkSecondary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                            Text(
                                                tile.id,
                                                color = p.inkPrimary,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                tile.sub,
                                                color = p.inkMuted,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        item(key = "interests_note") {
            Text(
                "You can change these anytime in Settings.",
                color = p.inkMuted,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
            )
        }
    }

    Spacer(Modifier.height(8.dp))
    AuthPrimaryButton("Continue", enabled = ready, onClick = onNext)
    Spacer(Modifier.height(16.dp))
}

/** Step 6: Privacy-safe Contacts discovery step (ON by default, skippable). */
@Composable
private fun ColumnScope.SignupContactsStep(
    contactsSyncEnabled: Boolean,
    onToggleContactsSync: (Boolean) -> Unit,
    contactsGranted: Boolean,
    contactsCount: Int,
    busy: Boolean,
    statusMessage: String?,
    onAllowContacts: () -> Unit,
    onContinue: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(KruzBrandOrange.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                KruzIcons.UsersThreeFill,
                contentDescription = null,
                tint = KruzBrandOrange,
                modifier = Modifier.size(30.dp),
            )
        }
        Text(
            "Find friends from your contacts",
            color = p.inkPrimary,
            fontFamily = KruzFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 26.sp,
            letterSpacing = (-0.8).sp,
        )
        Text(
            "Get notified right away when someone you know joins Kruz — using the name you saved them under.",
            color = p.inkSecondary,
            fontSize = 14.5.sp,
            lineHeight = 20.sp,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(p.bgSubtle)
                .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Private by design",
                color = p.inkPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "Phone numbers are hashed privately on your device before syncing. Your address book is never shown publicly, and you can delete synced contacts anytime in Settings.",
                color = p.inkMuted,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(p.bgSubtle)
                .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                .clickable { onToggleContactsSync(!contactsSyncEnabled) }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "Sync contacts automatically",
                    color = p.inkPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    if (contactsSyncEnabled) "On · finds friends and notifies you when they join" else "Off · you can turn this on anytime in Settings",
                    color = p.inkMuted,
                    fontSize = 12.sp,
                )
            }
            androidx.compose.material3.Switch(
                checked = contactsSyncEnabled,
                onCheckedChange = onToggleContactsSync,
                colors = androidx.compose.material3.SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = KruzBrandOrange,
                ),
            )
        }
        if (statusMessage != null) {
            Text(
                statusMessage,
                color = if (contactsGranted && contactsCount > 0) Color(0xFF10B981) else p.inkSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
    if (!contactsGranted || contactsCount == 0) {
        AuthPrimaryButton(
            label = if (busy) "Syncing contacts..." else "Allow contacts access",
            enabled = !busy,
            onClick = onAllowContacts,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Continue without contacts",
            color = p.inkMuted,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onContinue)
                .padding(vertical = 10.dp),
        )
    } else {
        AuthPrimaryButton(
            label = "Continue",
            enabled = !busy,
            onClick = onContinue,
        )
    }
    Spacer(Modifier.height(10.dp))
}

/** Step 7: Starter Pack Squads & Creators (clean hairline list rows, zero clipping). */
@Composable
private fun ColumnScope.SignupStarterPackStep(
    squads: List<OnboardSquad>,
    creators: List<OnboardCreator>,
    loading: Boolean,
    loadError: String?,
    onRetryLoad: () -> Unit,
    joinedSquads: Set<String>,
    onToggleSquad: (String) -> Unit,
    followedCreators: Set<String>,
    onToggleCreator: (String) -> Unit,
    busy: Boolean,
    error: String?,
    onFinish: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Text(
        "Start with a few favorites",
        color = p.inkPrimary,
        fontFamily = KruzFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 26.sp,
        letterSpacing = (-0.8).sp,
    )
    Text(
        "Follow at least 1 person to personalize your feed, and join Squads you like.",
        color = p.inkMuted,
        fontSize = 13.5.sp,
        modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
    )

    LazyColumn(
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(bottom = 10.dp),
    ) {
        if (loadError != null && squads.isEmpty() && creators.isEmpty() && !loading) {
            item(key = "load_err") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(p.bgSubtle)
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        loadError,
                        color = p.inkSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.btnSolidBg)
                            .clickable(onClick = onRetryLoad)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text("Retry", color = p.btnSolidInk, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            item(key = "hdr_sq") {
                Text(
                    "Popular Squads",
                    color = p.inkSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            if (loading && squads.isEmpty()) {
                items(2, key = { "sq_sk_$it" }) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(p.bgSubtle))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.fillMaxWidth(0.45f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(p.bgSubtle))
                            Box(Modifier.fillMaxWidth(0.75f).height(10.dp).clip(RoundedCornerShape(6.dp)).background(p.bgSubtle))
                        }
                        Box(Modifier.width(64.dp).height(30.dp).clip(CircleShape).background(p.bgSubtle))
                    }
                }
            } else if (squads.isEmpty()) {
                item(key = "sq_empty") {
                    Text(
                        "No public Squads yet — you can create one inside Kruz.",
                        color = p.inkMuted,
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                }
            } else {
                items(squads, key = { it.id }) { sq ->
                    val joined = joinedSquads.contains(sq.id)
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            KruzAvatar(
                                initials = sq.mono,
                                colorHex = sq.colorHex,
                                avatarUrl = sq.iconUrl,
                                size = 40.dp,
                                isSquare = true,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sq.name, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (sq.members.isNotBlank()) "${sq.desc} · ${sq.members}" else sq.desc,
                                    color = p.inkMuted,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (joined) p.bgCard else p.btnSolidBg)
                                    .clickable { onToggleSquad(sq.id) }
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    if (joined) "Joined" else "Join",
                                    color = if (joined) p.inkPrimary else p.btnSolidInk,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        HorizontalDivider(color = p.borderHairline.copy(alpha = 0.65f))
                    }
                }
            }
            item(key = "hdr_cr") {
                Text(
                    "Creators to follow",
                    color = p.inkSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
                )
            }
            if (loading && creators.isEmpty()) {
                items(3, key = { "cr_sk_$it" }) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(p.bgSubtle))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.fillMaxWidth(0.42f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(p.bgSubtle))
                            Box(Modifier.fillMaxWidth(0.65f).height(10.dp).clip(RoundedCornerShape(6.dp)).background(p.bgSubtle))
                        }
                        Box(Modifier.width(68.dp).height(30.dp).clip(CircleShape).background(p.bgSubtle))
                    }
                }
            } else if (creators.isEmpty()) {
                item(key = "cr_empty") {
                    Text(
                        "Suggested creators will appear once connected.",
                        color = p.inkMuted,
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                }
            } else {
                items(creators, key = { it.handle }) { cr ->
                    val fol = followedCreators.contains(cr.handle)
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            KruzAvatar(
                                initials = cr.initials,
                                colorHex = cr.colorHex,
                                avatarUrl = cr.avatarUrl,
                                size = 40.dp,
                                isSquare = cr.isOrg,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(cr.name, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (cr.verified) VerifiedBadge(size = 13.dp, isOrg = cr.isOrg, isGov = cr.isGov)
                                    if (!cr.affiliatedOrg.isNullOrBlank()) {
                                        KruzAffiliateBadge(
                                            orgName = cr.affiliatedOrg,
                                            avatarUrl = cr.affiliatedOrgAvatarUrl,
                                            size = 13.dp,
                                        )
                                    }
                                }
                                Text("@${cr.handle} · ${cr.hub}", color = p.inkMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (fol) p.bgCard else p.btnSolidBg)
                                    .clickable { onToggleCreator(cr.handle) }
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    if (fol) "Following" else "Follow",
                                    color = if (fol) p.inkPrimary else p.btnSolidInk,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        HorizontalDivider(color = p.borderHairline.copy(alpha = 0.65f))
                    }
                }
            }
        }
    }

    val needsFollow = creators.isNotEmpty() && followedCreators.isEmpty()
    val canFinish = !busy && !loading && !needsFollow && !(loadError != null && creators.isEmpty())
    Spacer(Modifier.height(10.dp))
    if (error != null) {
        Text(
            error,
            color = KruzBrandOrange,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(bottom = 6.dp),
        )
    } else if (needsFollow) {
        Text(
            "Follow at least 1 person to continue",
            color = KruzBrandOrange,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 6.dp),
        )
    } else if (followedCreators.isNotEmpty()) {
        Text(
            "Following ${followedCreators.size} ${if (followedCreators.size == 1) "person" else "people"}",
            color = Color(0xFF10B981),
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 6.dp),
        )
    }
    AuthPrimaryButton(if (busy) "Creating account..." else "Create account", enabled = canFinish, onClick = onFinish)
    Spacer(Modifier.height(18.dp))
}

@Composable
private fun AuthCleanField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    isPassword: Boolean = false,
    readOnly: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val p = LocalKruzPalette.current
    var focused by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (readOnly) p.bgSubtle.copy(alpha = 0.72f) else p.bgSubtle)
            .border(
                width = if (focused && !readOnly) 1.5.dp else 1.dp,
                color = if (focused && !readOnly) KruzBrandOrange else p.borderHairline,
                shape = RoundedCornerShape(14.dp),
            )
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (leading != null) leading()
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            readOnly = readOnly,
            singleLine = true,
            cursorBrush = SolidColor(KruzBrandOrange),
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = if (isPassword) KeyboardType.Password else keyboardType),
            textStyle = TextStyle(color = p.inkPrimary, fontSize = 15.sp, fontFamily = KruzFontFamily),
            modifier = Modifier
                .weight(1f)
                .onFocusChanged { focused = it.isFocused },
            decorationBox = { inner ->
                if (value.isEmpty()) Text(placeholder, color = p.inkMuted, fontSize = 14.5.sp)
                inner()
            },
        )
        if (trailing != null) trailing()
    }
}

@Composable
private fun AuthPrimaryButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(CircleShape)
            .background(if (enabled) p.btnSolidBg else p.btnSolidBg.copy(alpha = 0.38f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (enabled) p.btnSolidInk else p.btnSolidInk.copy(alpha = 0.6f),
            fontSize = 15.5.sp,
            fontWeight = FontWeight.ExtraBold,
        )
    }
}
