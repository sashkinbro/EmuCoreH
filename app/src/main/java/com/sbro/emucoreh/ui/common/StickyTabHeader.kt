// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.common

import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import com.sbro.emucoreh.ui.theme.style.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Top inset for a pinned tab row. Portrait only needs to clear a display cutout (camera
 * hole/notch). Landscape ignores cutouts but keeps a small guard so scrolling near the top
 * edge does not pull down the system shade and clears rounded screen corners.
 */
@Composable
internal fun stickyTabTopInset(): Dp {
    val cutoutTop = WindowInsets.displayCutout
        .asPaddingValues()
        .calculateTopPadding()
    val isPortrait =
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT
    return if (isPortrait) cutoutTop else 16.dp
}

/** Opaque backing for a pinned tab row so scrolling content never shows through it. */
@Composable
internal fun StickyTabHeader(
    showDivider: Boolean,
    modifier: Modifier = Modifier,
    /** The page's own picture stays in sight around the tabs until they are pinned. */
    seeThrough: Boolean = false,
    content: @Composable () -> Unit
) {
    val dividerAlpha by animateFloatAsState(
        targetValue = if (showDivider) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "stickyTabDivider"
    )
    // Plain Material surface: a full-width strip must not pick up style frames (Classic bevels rectangles).
    androidx.compose.material3.Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.background.copy(alpha = if (seeThrough) dividerAlpha else 1f)
    ) {
        Column {
            content()
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(
                    alpha = 0.45f * dividerAlpha
                )
            )
        }
    }
}

/**
 * True while the tab header is pinned over scrolling content. Sticky headers are placed at
 * the viewport start offset when pinned, so their visible offset stops being positive.
 */
@Composable
internal fun rememberStickyTabHeaderPinned(
    listState: LazyListState,
    headerKey: Any
): Boolean {
    val pinned by remember(listState, headerKey) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            layoutInfo.visibleItemsInfo
                .firstOrNull { it.key == headerKey }
                ?.offset?.let { it <= layoutInfo.viewportStartOffset } == true
        }
    }
    return pinned
}

/** [rememberStickyTabHeaderPinned] for vertical grids such as the EmuCore hub. */
@Composable
internal fun rememberStickyTabHeaderPinned(
    gridState: LazyGridState,
    headerKey: Any
): Boolean {
    val pinned by remember(gridState, headerKey) {
        derivedStateOf {
            val layoutInfo = gridState.layoutInfo
            layoutInfo.visibleItemsInfo
                .firstOrNull { it.key == headerKey }
                ?.let { it.offset.y <= layoutInfo.viewportStartOffset } == true
        }
    }
    return pinned
}

/** How much of the grid the tabs cover once they are pinned. */
internal fun LazyGridState.pinnedHeight(headerKey: Any): Int =
    layoutInfo.visibleItemsInfo.firstOrNull { it.key == headerKey }?.size?.height ?: 0

/**
 * Behind a grid that lies over a picture: a plain strip from the top of the screen down to the end of the pinned
 * tabs, so that neither the [inset] above them nor their faded edge lets the picture through.
 */
@Composable
internal fun Modifier.pinnedTabsBacking(gridState: LazyGridState, headerKey: Any, pinned: Boolean, inset: Dp): Modifier {
    val alpha by animateFloatAsState(
        targetValue = if (pinned) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "pinnedTabsBacking"
    )
    val height by remember(gridState, headerKey) { derivedStateOf { gridState.pinnedHeight(headerKey) } }
    val color = MaterialTheme.colorScheme.background
    return drawBehind {
        if (alpha > 0f) drawRect(color, size = size.copy(height = inset.toPx() + height), alpha = alpha)
    }
}

/** A row that a gamepad comes to is shown whole, not under the pinned tabs. */
@Composable
internal fun Modifier.keptBelow(pinnedHeight: () -> Int): Modifier {
    val view = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    val height = remember { intArrayOf(0) }
    return bringIntoViewRequester(view)
        .onSizeChanged { height[0] = it.height }
        .onFocusChanged {
            if (it.hasFocus) scope.launch { view.bringIntoView(Rect(0f, -pinnedHeight().toFloat(), 1f, height[0].toFloat())) }
        }
}
