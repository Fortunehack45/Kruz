package com.kruz.app.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.kruz.app.ui.theme.LocalKruzPalette

@Composable
fun rememberKruzShimmerBrush(): Brush {
    val p = LocalKruzPalette.current
    val transition = rememberInfiniteTransition(label = "kruzShimmer")
    val x by transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmerX",
    )
    return Brush.linearGradient(
        colors = listOf(
            p.bgCard,
            p.borderStrong.copy(alpha = 0.55f),
            p.bgCard,
        ),
        start = Offset(x, 0f),
        end = Offset(x + 280f, 180f),
    )
}

/** Exact-shape skeleton matching a Kruz Pulse post card. */
@Composable
fun PulsePostSkeletonCard(withMedia: Boolean = false) {
    val p = LocalKruzPalette.current
    val brush = rememberKruzShimmerBrush()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(p.bgSubtle)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            Box(Modifier.size(38.dp).clip(CircleShape).background(brush))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.width(120.dp).height(12.dp).clip(CircleShape).background(brush))
                Box(Modifier.width(84.dp).height(10.dp).clip(CircleShape).background(brush))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth().height(13.dp).clip(CircleShape).background(brush))
            Box(Modifier.fillMaxWidth(0.76f).height(13.dp).clip(CircleShape).background(brush))
        }
        if (withMedia) {
            Box(Modifier.fillMaxWidth().height(196.dp).clip(RoundedCornerShape(14.dp)).background(brush))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Box(Modifier.width(34.dp).height(14.dp).clip(CircleShape).background(brush))
                Box(Modifier.width(34.dp).height(14.dp).clip(CircleShape).background(brush))
                Box(Modifier.width(34.dp).height(14.dp).clip(CircleShape).background(brush))
            }
            Box(Modifier.width(54.dp).height(22.dp).clip(CircleShape).background(brush))
        }
    }
}

/** Exact-shape skeleton matching a Kruz Squads thread card. */
@Composable
fun SquadThreadSkeletonCard() {
    val p = LocalKruzPalette.current
    val brush = rememberKruzShimmerBrush()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(p.bgSubtle)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(26.dp).clip(CircleShape).background(brush))
            Box(Modifier.width(110.dp).height(11.dp).clip(CircleShape).background(brush))
        }
        Box(Modifier.fillMaxWidth(0.88f).height(15.dp).clip(CircleShape).background(brush))
        Box(Modifier.width(76.dp).height(20.dp).clip(CircleShape).background(brush))
        Box(Modifier.fillMaxWidth(0.95f).height(12.dp).clip(CircleShape).background(brush))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.width(68.dp).height(30.dp).clip(CircleShape).background(brush))
            Box(Modifier.width(54.dp).height(30.dp).clip(CircleShape).background(brush))
        }
    }
}
