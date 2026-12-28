package com.kruz.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Full-bleed pointer-blocking shield placed BEHIND overlay content inside a Box so
 * taps, double-taps, long-presses, drags, and scrolls on empty areas NEVER leak through
 * to underlying tabs, feeds, Reels, or navigation chrome.
 *
 * Uses a raw pointerInput sibling behind `content` instead of `Modifier.clickable {}`:
 * - Zero TalkBack / accessibility focus noise on full screens.
 * - Blocks ALL gesture classes (taps, swipes, scrolls, long presses).
 * - Does NOT interfere with buttons, inputs, LazyColumns, or pagers inside `content`.
 */
@Composable
fun KruzOverlayContainer(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            event.changes.forEach { it.consume() }
                        }
                    }
                },
        )
        content()
    }
}

/**
 * Touch-blocking wrapper for floating chrome bars (TopHeaderBar, BottomTabBar, mini players)
 * that sit over scrolling feeds, so tapping blank areas inside the bar never clicks hidden
 * post cards underneath.
 */
@Composable
fun KruzChromeTouchShield(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            event.changes.forEach { it.consume() }
                        }
                    }
                },
        )
        content()
    }
}
