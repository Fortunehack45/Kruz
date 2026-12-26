package com.kruz.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kruz.app.R

val KruzFontFamily: FontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_extrabold, FontWeight.ExtraBold),
)

enum class KruzThemeMode(val label: String) {
    DARK("Black"),
    OLED("Dim"),
    LIGHT("Light"),
}

@Immutable
data class KruzPalette(
    val bgOuter: Color,
    val bgCanvas: Color,
    val bgSubtle: Color,
    val bgHover: Color,
    val bgCard: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val borderHairline: Color,
    val borderStrong: Color,
    val brand: Color,
    val btnSolidBg: Color,
    val btnSolidInk: Color,
    val emerald: Color,
    val emeraldBg: Color,
    val coral: Color,
    val tiktokRed: Color,
    val tiktokGold: Color,
    val spacesPurple: Color,
    val amber: Color,
    val amberBg: Color,
    val crimson: Color,
    val crimsonBg: Color,
    val redditCanvas: Color,
    val redditPill: Color,
    val redditBorder: Color,
    val redditJoin: Color,
    val redditRail: Color,
    val upvote: Color,
    val upvoteBg: Color,
    val downvote: Color,
    val downvoteBg: Color,
    val vibePurple: Color,
    val vibePurpleBg: Color,
    val bubbleMine: Color,
    val bubbleMineInk: Color,
    val sheetBg: Color,
    val isDark: Boolean,
    val railBg: Color,
    val chatSheetBg: Color,
    val chatInputBg: Color,
    val chatCardBg: Color,
)

object DesignTokens {
    const val BRAND_NAME = "Kruz"
    const val WORDMARK = "kruz"
    const val DEFAULT_CAMPUS = "UNILAG"
    const val CURRENCY_SYMBOL = "₦"
    val CAMPUSES = listOf("UNILAG", "UI", "OAU", "UNN", "ABU", "FUTA", "Covenant", "LASU", "UNIBEN", "Babcock")

    val TopBarHeight = 56.dp
    val BottomBarHeight = 60.dp
    val RadiusSm = 8.dp
    val RadiusMd = 12.dp
    val RadiusLg = 16.dp
    val RadiusXl = 20.dp

    val Dark = KruzPalette(
        bgOuter = Color(0xFF0C0C0E),
        bgCanvas = Color(0xFF0C0C0E),
        bgSubtle = Color(0xFF151518),
        bgHover = Color(0xFF19191D),
        bgCard = Color(0xFF1E1E23),
        inkPrimary = Color(0xFFF4F4F6),
        inkSecondary = Color(0xFFA0A0AB),
        inkMuted = Color(0xFF72727E),
        borderHairline = Color(0x14FFFFFF),
        borderStrong = Color(0x24FFFFFF),
        brand = Color(0xFFFF5A36),
        btnSolidBg = Color(0xFFF4F4F6),
        btnSolidInk = Color(0xFF0C0C0E),
        emerald = Color(0xFF22C55E),
        emeraldBg = Color(0x2222C55E),
        coral = Color(0xFFFF5A36),
        tiktokRed = Color(0xFFFF5A36),
        tiktokGold = Color(0xFFFBBF24),
        spacesPurple = Color(0xFFFF5A36),
        amber = Color(0xFFF59E0B),
        amberBg = Color(0x22F59E0B),
        crimson = Color(0xFFEF4444),
        crimsonBg = Color(0x22EF4444),
        redditCanvas = Color(0xFF0C0C0E),
        redditPill = Color(0xFF1E1E23),
        redditBorder = Color(0x14FFFFFF),
        redditJoin = Color(0xFF1E1E23),
        redditRail = Color(0x29FFFFFF),
        upvote = Color(0xFFFF5A36),
        upvoteBg = Color(0x28FF5A36),
        downvote = Color(0xFF818CF8),
        downvoteBg = Color(0x28818CF8),
        vibePurple = Color(0xFF818CF8),
        vibePurpleBg = Color(0xFF1C1C28),
        bubbleMine = Color(0xFFFF5A36),
        bubbleMineInk = Color(0xFFFFFFFF),
        sheetBg = Color(0xFF151518),
        isDark = true,
        railBg = Color(0xFF08080A),
        chatSheetBg = Color(0xFF121216),
        chatInputBg = Color(0xFF1B1B22),
        chatCardBg = Color(0xFF18181E),
    )

    val Oled = KruzPalette(
        bgOuter = Color(0xFF12151C),
        bgCanvas = Color(0xFF12151C),
        bgSubtle = Color(0xFF1A1E28),
        bgHover = Color(0xFF1F2430),
        bgCard = Color(0xFF232836),
        inkPrimary = Color(0xFFF4F6FA),
        inkSecondary = Color(0xFF9AA3B5),
        inkMuted = Color(0xFF6F7A90),
        borderHairline = Color(0x14FFFFFF),
        borderStrong = Color(0x24FFFFFF),
        brand = Color(0xFFFF5A36),
        btnSolidBg = Color(0xFFF4F6FA),
        btnSolidInk = Color(0xFF12151C),
        emerald = Color(0xFF22C55E),
        emeraldBg = Color(0x2422C55E),
        coral = Color(0xFFFF5A36),
        tiktokRed = Color(0xFFFF5A36),
        tiktokGold = Color(0xFFFBBF24),
        spacesPurple = Color(0xFFFF5A36),
        amber = Color(0xFFF59E0B),
        amberBg = Color(0x24F59E0B),
        crimson = Color(0xFFEF4444),
        crimsonBg = Color(0x24EF4444),
        redditCanvas = Color(0xFF12151C),
        redditPill = Color(0xFF232836),
        redditBorder = Color(0x14FFFFFF),
        redditJoin = Color(0xFF232836),
        redditRail = Color(0x29FFFFFF),
        upvote = Color(0xFFFF5A36),
        upvoteBg = Color(0x28FF5A36),
        downvote = Color(0xFF818CF8),
        downvoteBg = Color(0x28818CF8),
        vibePurple = Color(0xFF818CF8),
        vibePurpleBg = Color(0xFF1F2434),
        bubbleMine = Color(0xFFFF5A36),
        bubbleMineInk = Color(0xFFFFFFFF),
        sheetBg = Color(0xFF1A1E28),
        isDark = true,
        railBg = Color(0xFF0D1016),
        chatSheetBg = Color(0xFF171B24),
        chatInputBg = Color(0xFF212633),
        chatCardBg = Color(0xFF1F2430),
    )

    val Light = KruzPalette(
        bgOuter = Color(0xFFF5F5F7),
        bgCanvas = Color(0xFFF5F5F7),
        bgSubtle = Color(0xFFFFFFFF),
        bgHover = Color(0xFFF0F0F3),
        bgCard = Color(0xFFECECEF),
        inkPrimary = Color(0xFF121216),
        inkSecondary = Color(0xFF5A5A66),
        inkMuted = Color(0xFF7B7B88),
        borderHairline = Color(0x12000000),
        borderStrong = Color(0x22000000),
        brand = Color(0xFFFF5A36),
        btnSolidBg = Color(0xFF121216),
        btnSolidInk = Color(0xFFFFFFFF),
        emerald = Color(0xFF16A34A),
        emeraldBg = Color(0x1F16A34A),
        coral = Color(0xFFFF5A36),
        tiktokRed = Color(0xFFFF5A36),
        tiktokGold = Color(0xFFD97706),
        spacesPurple = Color(0xFFFF5A36),
        amber = Color(0xFFD97706),
        amberBg = Color(0x1FD97706),
        crimson = Color(0xFFDC2626),
        crimsonBg = Color(0x1FDC2626),
        redditCanvas = Color(0xFFF5F5F7),
        redditPill = Color(0xFFECECEF),
        redditBorder = Color(0x12000000),
        redditJoin = Color(0xFFECECEF),
        redditRail = Color(0x240F1419),
        upvote = Color(0xFFFF5A36),
        upvoteBg = Color(0x24FF5A36),
        downvote = Color(0xFF6366F1),
        downvoteBg = Color(0x246366F1),
        vibePurple = Color(0xFF6366F1),
        vibePurpleBg = Color(0xFFEEF2FF),
        bubbleMine = Color(0xFFFF5A36),
        bubbleMineInk = Color(0xFFFFFFFF),
        sheetBg = Color(0xFFFFFFFF),
        isDark = false,
        railBg = Color(0xFFE8E9EF),
        chatSheetBg = Color(0xFFFFFFFF),
        chatInputBg = Color(0xFFF1F2F6),
        chatCardBg = Color(0xFFF4F5F8),
    )

    fun paletteFor(mode: KruzThemeMode): KruzPalette = when (mode) {
        KruzThemeMode.DARK -> Dark
        KruzThemeMode.OLED -> Oled
        KruzThemeMode.LIGHT -> Light
    }
}

val LocalKruzPalette = staticCompositionLocalOf { DesignTokens.Dark }
