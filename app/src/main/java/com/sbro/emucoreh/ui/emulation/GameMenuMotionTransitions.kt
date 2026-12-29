// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.emulation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.sbro.emucoreh.data.GameMenuMotionPart
import com.sbro.emucoreh.data.GameMenuMotionSpec
import kotlin.math.roundToInt
import com.sbro.emucoreh.core.AnimationSpeeds
import com.sbro.emucoreh.core.AppMotion
import com.sbro.emucoreh.core.MotionKind

/** The menu sits at the end edge: the right one, or the left one in a right-to-left language. */
@Composable
internal fun gameMenuSideIsRight(): Boolean = LocalLayoutDirection.current == LayoutDirection.Ltr

/**
 * Turns a [GameMenuMotionSpec] into Compose transitions. [sideIsRight] says which screen edge the menu
 * sits at, so "side" slides from that edge and "opposite" from the other one.
 */
internal fun GameMenuMotionSpec.enterTransition(sideIsRight: Boolean = true): EnterTransition {
    val part = enter.atPresentSpeed()
    if (part.durationMs <= 0) return EnterTransition.None
    var transition = EnterTransition.None
    when (part.from) {
        GameMenuMotionPart.FROM_SIDE, GameMenuMotionPart.FROM_OPPOSITE -> {
            val sign = horizontalSign(part.from, sideIsRight)
            transition += slideInHorizontally(part.spec()) { width -> (sign * width * part.distance).roundToInt() }
        }
        GameMenuMotionPart.FROM_TOP -> transition += slideInVertically(part.spec()) { height -> -(height * part.distance).roundToInt() }
        GameMenuMotionPart.FROM_BOTTOM -> transition += slideInVertically(part.spec()) { height -> (height * part.distance).roundToInt() }
    }
    if (part.scale != 1f) transition += scaleIn(part.spec(), initialScale = part.scale)
    if (part.fade) transition += fadeIn(tween(part.fadeDurationMs()))
    return transition
}

internal fun GameMenuMotionSpec.exitTransition(sideIsRight: Boolean = true): ExitTransition {
    val part = exit.atPresentSpeed()
    if (part.durationMs <= 0) return ExitTransition.None
    var transition = ExitTransition.None
    when (part.from) {
        GameMenuMotionPart.FROM_SIDE, GameMenuMotionPart.FROM_OPPOSITE -> {
            val sign = horizontalSign(part.from, sideIsRight)
            transition += slideOutHorizontally(part.spec()) { width -> (sign * width * part.distance).roundToInt() }
        }
        GameMenuMotionPart.FROM_TOP -> transition += slideOutVertically(part.spec()) { height -> -(height * part.distance).roundToInt() }
        GameMenuMotionPart.FROM_BOTTOM -> transition += slideOutVertically(part.spec()) { height -> (height * part.distance).roundToInt() }
    }
    if (part.scale != 1f) transition += scaleOut(part.spec(), targetScale = part.scale)
    if (part.fade) transition += fadeOut(tween(part.fadeDurationMs()))
    return transition
}

/**
 * The in-game menu here stays composed for the whole session and only moves off-screen when closed, so
 * the motion is played on a graphics layer instead of through AnimatedVisibility: [progress] runs from
 * 0 (closed) to 1 (open) with the enter or exit timing, and [gameMenuMotion] maps it to the same slide,
 * fade and scale the transitions above describe.
 */
@Stable
internal class GameMenuMotionState(open: Boolean) {
    val progress = Animatable(if (open) 1f else 0f)
    var opening by mutableStateOf(open)
}

@Composable
internal fun rememberGameMenuMotionState(visible: Boolean, spec: GameMenuMotionSpec): GameMenuMotionState {
    val state = remember { GameMenuMotionState(visible) }
    LaunchedEffect(visible, spec) {
        state.opening = visible
        val part = (if (visible) spec.enter else spec.exit).atPresentSpeed()
        val target = if (visible) 1f else 0f
        if (part.durationMs <= 0) state.progress.snapTo(target) else state.progress.animateTo(target, part.spec())
    }
    return state
}

internal fun Modifier.gameMenuMotion(
    state: GameMenuMotionState,
    spec: GameMenuMotionSpec,
    sideIsRight: Boolean = true
): Modifier = graphicsLayer {
    val progress = state.progress.value
    if (!state.opening && progress <= 0f) {
        // Closed and at rest: park the menu off-screen so it never takes a touch.
        translationX = if (sideIsRight) size.width else -size.width
        alpha = 0f
        return@graphicsLayer
    }
    val part = if (state.opening) spec.enter else spec.exit
    val away = 1f - progress
    when (part.from) {
        GameMenuMotionPart.FROM_SIDE, GameMenuMotionPart.FROM_OPPOSITE ->
            translationX = horizontalSign(part.from, sideIsRight) * size.width * part.distance * away
        GameMenuMotionPart.FROM_TOP -> translationY = -size.height * part.distance * away
        GameMenuMotionPart.FROM_BOTTOM -> translationY = size.height * part.distance * away
    }
    if (part.scale != 1f) {
        val scale = part.scale + (1f - part.scale) * progress
        scaleX = scale
        scaleY = scale
    }
    // The fade finishes a little before the movement, as in the transitions above: fully opaque early on
    // the way in, fully gone before the menu stops moving on the way out.
    if (part.fade) {
        alpha = if (state.opening) (progress / FADE_SHARE).coerceIn(0f, 1f)
        else ((progress - (1f - FADE_SHARE)) / FADE_SHARE).coerceIn(0f, 1f)
    }
}

private const val FADE_SHARE = 0.72f

private fun horizontalSign(from: String, sideIsRight: Boolean): Int {
    val fromRight = (from == GameMenuMotionPart.FROM_SIDE) == sideIsRight
    return if (fromRight) 1 else -1
}

/** The part of [MotionKind.GAME_MENU]; the speed of all animations is added by Compose. */
private fun GameMenuMotionPart.atPresentSpeed(): GameMenuMotionPart =
    if (AppMotion.speeds.gameMenu == AnimationSpeeds.NORMAL) this
    else copy(durationMs = AppMotion.millis(MotionKind.GAME_MENU, durationMs))

/** The fade runs a little shorter than the movement, as the original slide did (170 ms slide, 120 ms fade). */
private fun GameMenuMotionPart.fadeDurationMs(): Int =
    if (easing == GameMenuMotionPart.EASING_SPRING) (durationMs * 0.5f).roundToInt().coerceAtLeast(60)
    else (durationMs * 0.72f).roundToInt().coerceAtLeast(1)

private fun <T> GameMenuMotionPart.spec(): FiniteAnimationSpec<T> = when (easing) {
    GameMenuMotionPart.EASING_SPRING -> spring(
        dampingRatio = (1f - bounce).coerceIn(0.2f, 1f),
        // A longer duration means a softer spring; 320 ms maps to roughly Compose's medium-low stiffness.
        stiffness = (Spring.StiffnessMediumLow * (320f / durationMs.coerceAtLeast(80)).let { it * it }).coerceIn(50f, 10_000f)
    )
    GameMenuMotionPart.EASING_DECELERATE -> tween(durationMs, easing = LinearOutSlowInEasing)
    GameMenuMotionPart.EASING_ACCELERATE -> tween(durationMs, easing = FastOutLinearInEasing)
    GameMenuMotionPart.EASING_LINEAR -> tween(durationMs, easing = LinearEasing)
    else -> tween(durationMs, easing = FastOutSlowInEasing)
}
