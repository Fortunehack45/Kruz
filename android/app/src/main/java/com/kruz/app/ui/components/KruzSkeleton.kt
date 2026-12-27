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

/** Exact-shape skeleton matching a Kruz Squads thread card (including fixed 96dp vote pill). */
@Composable
fun SquadThreadSkeletonCard(withMedia: Boolean = false) {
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(26.dp).clip(CircleShape).background(brush))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.width(96.dp).height(11.dp).clip(CircleShape).background(brush))
                    Box(Modifier.width(72.dp).height(9.dp).clip(CircleShape).background(brush))
                }
            }
            Box(Modifier.width(56.dp).height(28.dp).clip(CircleShape).background(brush))
        }
        Box(Modifier.fillMaxWidth(0.86f).height(16.dp).clip(CircleShape).background(brush))
        Box(Modifier.width(76.dp).height(20.dp).clip(CircleShape).background(brush))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(brush))
            Box(Modifier.fillMaxWidth(0.68f).height(12.dp).clip(CircleShape).background(brush))
        }
        if (withMedia) {
            Box(Modifier.fillMaxWidth().height(176.dp).clip(RoundedCornerShape(14.dp)).background(brush))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.width(96.dp).height(32.dp).clip(CircleShape).background(brush))
                Box(Modifier.width(56.dp).height(32.dp).clip(CircleShape).background(brush))
                Box(Modifier.width(52.dp).height(32.dp).clip(CircleShape).background(brush))
            }
            Box(Modifier.size(32.dp).clip(CircleShape).background(brush))
        }
    }
}

/** Exact-shape horizontal row matching Squads filter/community chips. */
@Composable
fun SquadCommunityChipsSkeleton() {
    val brush = rememberKruzShimmerBrush()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.width(74.dp).height(34.dp).clip(CircleShape).background(brush))
        Box(Modifier.width(68.dp).height(34.dp).clip(CircleShape).background(brush))
        Box(Modifier.width(86.dp).height(34.dp).clip(CircleShape).background(brush))
        Box(Modifier.width(82.dp).height(34.dp).clip(CircleShape).background(brush))
    }
}

/** Exact-shape skeleton row matching a person row (Profile connections, Search People, Group members). */
@Composable
fun PersonRowSkeleton(
    isSquare: Boolean = false,
    showButton: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val p = LocalKruzPalette.current
    val brush = rememberKruzShimmerBrush()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(p.bgSubtle)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(if (isSquare) RoundedCornerShape(12.dp) else CircleShape)
                .background(brush),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.width(124.dp).height(12.5.dp).clip(CircleShape).background(brush))
            Box(Modifier.width(86.dp).height(10.5.dp).clip(CircleShape).background(brush))
        }
        if (showButton) {
            Box(Modifier.width(74.dp).height(30.dp).clip(CircleShape).background(brush))
        }
    }
}

/** Exact-shape skeleton matching a Messages/Chat thread row. */
@Composable
fun ChatRowSkeleton(isGroup: Boolean = false) {
    val p = LocalKruzPalette.current
    val brush = rememberKruzShimmerBrush()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(p.bgSubtle)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(if (isGroup) RoundedCornerShape(14.dp) else CircleShape)
                .background(brush),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(132.dp).height(13.dp).clip(CircleShape).background(brush))
                Box(Modifier.width(34.dp).height(10.dp).clip(CircleShape).background(brush))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.fillMaxWidth(0.76f).height(11.dp).clip(CircleShape).background(brush))
                Box(Modifier.size(18.dp).clip(CircleShape).background(brush))
            }
        }
    }
}

/** Exact-shape skeleton matching the Kruz Profile page (banner, avatar, bio, stats, tabs, posts). */
@Composable
fun ProfilePageSkeleton(isOrg: Boolean = false) {
    val p = LocalKruzPalette.current
    val brush = rememberKruzShimmerBrush()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(p.bgCanvas),
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(198.dp)) {
            Box(Modifier.fillMaxWidth().height(156.dp).background(brush))
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 16.dp)
                    .size(84.dp)
                    .clip(if (isOrg) RoundedCornerShape(22.dp) else CircleShape)
                    .background(p.bgCanvas)
                    .padding(4.dp)
                    .clip(if (isOrg) RoundedCornerShape(18.dp) else CircleShape)
                    .background(brush),
            )
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(brush))
                Box(Modifier.width(96.dp).height(34.dp).clip(CircleShape).background(brush))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.width(156.dp).height(19.dp).clip(CircleShape).background(brush))
            Box(Modifier.width(102.dp).height(12.dp).clip(CircleShape).background(brush))
            Spacer(Modifier.height(2.dp))
            Box(Modifier.fillMaxWidth(0.92f).height(12.dp).clip(CircleShape).background(brush))
            Box(Modifier.fillMaxWidth(0.62f).height(12.dp).clip(CircleShape).background(brush))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.width(74.dp).height(11.dp).clip(CircleShape).background(brush))
                Box(Modifier.width(98.dp).height(11.dp).clip(CircleShape).background(brush))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 4.dp)) {
                Box(Modifier.width(78.dp).height(13.dp).clip(CircleShape).background(brush))
                Box(Modifier.width(78.dp).height(13.dp).clip(CircleShape).background(brush))
                Box(Modifier.width(62.dp).height(13.dp).clip(CircleShape).background(brush))
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Box(Modifier.width(46.dp).height(14.dp).clip(CircleShape).background(brush))
            Box(Modifier.width(56.dp).height(14.dp).clip(CircleShape).background(brush))
            Box(Modifier.width(46.dp).height(14.dp).clip(CircleShape).background(brush))
            Box(Modifier.width(52.dp).height(14.dp).clip(CircleShape).background(brush))
        }

        Spacer(Modifier.height(8.dp))
        PulsePostSkeletonCard(withMedia = true)
        Spacer(Modifier.height(10.dp))
        PulsePostSkeletonCard(withMedia = false)
    }
}

/** Exact-shape skeleton matching Explore Squads cards on Search screen. */
@Composable
fun SearchCommunityCardSkeleton() {
    val p = LocalKruzPalette.current
    val brush = rememberKruzShimmerBrush()
    Column(
        modifier = Modifier
            .width(172.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(p.bgSubtle)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(brush))
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.width(82.dp).height(11.dp).clip(CircleShape).background(brush))
                Box(Modifier.width(54.dp).height(9.dp).clip(CircleShape).background(brush))
            }
        }
        Box(Modifier.fillMaxWidth(0.92f).height(10.dp).clip(CircleShape).background(brush))
        Box(Modifier.fillMaxWidth(0.65f).height(10.dp).clip(CircleShape).background(brush))
        Box(Modifier.fillMaxWidth().height(30.dp).clip(CircleShape).background(brush))
    }
}

/** Exact-shape skeleton matching 2-column Trending Reels cards on Search screen. */
@Composable
fun SearchReelGridSkeleton() {
    val brush = rememberKruzShimmerBrush()
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(2) {
            Box(
                Modifier
                    .weight(1f)
                    .aspectRatio(9f / 13f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(brush),
            )
        }
    }
}
