package com.kruz.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class KruzArLens(
    val id: String,
    val label: String,
    val isAr: Boolean = false,
    val tintHex: Long = 0x00000000,
)

val KRUZ_AR_LENSES: List<KruzArLens> = listOf(
    KruzArLens("none", "Natural"),
    KruzArLens("puppy", "Puppy", isAr = true),
    KruzArLens("y2k_shades", "Y2K Shades", isAr = true),
    KruzArLens("heart_crown", "Heart Crown", isAr = true),
    KruzArLens("sparkle_blush", "Sparkle Blush", isAr = true),
    KruzArLens("cyber_visor", "Cyber Visor", isAr = true),
    KruzArLens("kruz_flame", "Kruz Flame", isAr = true),
    KruzArLens("angel_halo", "Angel Halo", isAr = true),
    KruzArLens("butterfly_glow", "Butterfly", isAr = true),
    KruzArLens("golden_hour", "Golden Hour", tintHex = 0x26F59E0B),
    KruzArLens("lagos_neon", "Lagos Neon", tintHex = 0x24EC4899),
    KruzArLens("vhs_90s", "90s VHS", tintHex = 0x1F22C55E),
    KruzArLens("soft_glow", "Soft Glow", tintHex = 0x1FF9A8D4),
    KruzArLens("editorial_bw", "Noir B&W", tintHex = 0x44000000),
    KruzArLens("digicam_2005", "Digicam 05", tintHex = 0x1E60A5FA),
)

/**
 * Full-screen Kruz Direct In-App Camera with real-time Snapchat-style AR Lens carousel.
 * Renders on top of existing Camera2 KruzLiveCameraView with ML Kit Face Detection landmark support.
 */
@Composable
fun KruzArCameraSheet(
    onCaptureFilterSelected: (filterId: String) -> Unit,
    onClose: () -> Unit,
) {
    var front by remember { mutableStateOf(true) }
    var activeLensId by remember { mutableStateOf("none") }
    val controller = remember { KruzCameraController() }
    val activeLens = remember(activeLensId) { KRUZ_AR_LENSES.firstOrNull { it.id == activeLensId } ?: KRUZ_AR_LENSES.first() }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        KruzLiveCameraView(
            useFrontCamera = front,
            controller = controller,
            modifier = Modifier.fillMaxSize(),
        )
        if (activeLens.tintHex != 0L) {
            Box(modifier = Modifier.fillMaxSize().background(Color(activeLens.tintHex)))
        }
        if (activeLens.isAr) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.42f
                val ed = size.minDimension * 0.22f
                when (activeLens.id) {
                    "y2k_shades" -> {
                        drawRoundRect(
                            color = Color(0xDD0C0C12),
                            topLeft = Offset(cx - ed * 0.78f, cy - ed * 0.2f),
                            size = Size(ed * 0.68f, ed * 0.36f),
                            cornerRadius = CornerRadius(ed * 0.14f),
                        )
                        drawRoundRect(
                            color = Color(0xDD0C0C12),
                            topLeft = Offset(cx + ed * 0.1f, cy - ed * 0.2f),
                            size = Size(ed * 0.68f, ed * 0.36f),
                            cornerRadius = CornerRadius(ed * 0.14f),
                        )
                    }
                    "angel_halo" -> {
                        drawOval(
                            color = Color(0xFFFDE047),
                            topLeft = Offset(cx - ed * 0.8f, cy - ed * 1.25f),
                            size = Size(ed * 1.6f, ed * 0.34f),
                            style = Stroke(width = 8f),
                        )
                    }
                    "kruz_flame" -> {
                        drawOval(
                            color = Color(0xFFFF4F04),
                            topLeft = Offset(cx - ed * 0.85f, cy - ed * 1.2f),
                            size = Size(ed * 1.7f, ed * 0.34f),
                            style = Stroke(width = 9f),
                        )
                    }
                    "cyber_visor" -> {
                        drawRoundRect(
                            color = Color(0xCC9333EA),
                            topLeft = Offset(cx - ed * 0.92f, cy - ed * 0.24f),
                            size = Size(ed * 1.84f, ed * 0.42f),
                            cornerRadius = CornerRadius(ed * 0.15f),
                        )
                    }
                    else -> Unit
                }
            }
        }

        // Top controls
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(Color(0x990C0C0E)).clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { Icon(KruzIcons.XBold, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(18.dp)) }
            Box(
                modifier = Modifier.height(38.dp).clip(CircleShape).background(Color(0x990C0C0E)).clickable { front = !front }.padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Flip", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold) }
        }

        // Bottom lens carousel & shutter
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xCC0C0C0E)).navigationBarsPadding().padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                KRUZ_AR_LENSES.forEach { lens ->
                    val active = lens.id == activeLensId
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (active) Color(0xFFFF4F04) else Color.White.copy(alpha = 0.12f))
                            .then(if (active) Modifier.border(1.5.dp, Color.White, CircleShape) else Modifier)
                            .clickable { activeLensId = lens.id }
                            .padding(horizontal = 13.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = if (lens.isAr) "AR · ${lens.label}" else lens.label,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(5.dp, if (activeLensId != "none") Color(0xFFFF4F04) else Color.White.copy(alpha = 0.35f), CircleShape)
                    .clickable { onCaptureFilterSelected(activeLensId) },
            )
        }
    }
}
