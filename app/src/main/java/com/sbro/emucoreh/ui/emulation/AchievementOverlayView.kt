// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.emulation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.sbro.emucoreh.R
import com.sbro.emucoreh.data.AchievementIndicator
import com.sbro.emucoreh.data.AchievementIndicatorKind
import com.sbro.emucoreh.data.AppPreferences
import com.sbro.emucoreh.data.RetroAchievementsRepository
import com.sbro.emucoreh.data.achievementPollMillis
import com.sbro.emucoreh.data.achievementPopupMillis
import com.sbro.emucoreh.ui.theme.neon.neonShape
import com.sbro.emucoreh.ui.theme.style.Surface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** RetroAchievements: the popups of the game, one at a time. The events are asked for here while a game runs. */
@Composable
internal fun BoxScope.AchievementBanner(
    state: EmulationUiState,
    hidden: Boolean,
    sides: Dp,
    top: Dp
) {
    val context = LocalContext.current
    val repository = remember(context) { RetroAchievementsRepository.get(context) }
    val overlay by repository.overlay.collectAsState()
    val isPaused by rememberUpdatedState(state.isPaused)
    val covered by rememberUpdatedState(hidden)
    // Never cancelled halfway: reading the events takes them out of the queue.
    LaunchedEffect(repository) {
        repository.ensureInitialized()
        while (true) {
            withContext(Dispatchers.IO) { runCatching { repository.pollEvents() } }
            val live = !covered && repository.overlay.value.indicators.isNotEmpty()
            delay(achievementPollMillis(live, isPaused))
        }
    }
    val popup = overlay.popups.firstOrNull()
    // Behind the menu or the controls editor a popup is not seen, so its time waits.
    LaunchedEffect(popup?.serial, hidden) {
        if (popup == null || hidden) return@LaunchedEffect
        delay(achievementPopupMillis(popup.event.type))
        repository.dismissPopup(popup.serial)
    }
    popup?.takeIf { !hidden }?.let { shown ->
        val banner = shown.event
        val isGameLoaded = banner.type == "game_loaded"
        val leaderboard = banner.type.startsWith("leaderboard")
        val accent = when {
            isGameLoaded -> Color(0xFF7DDFA8)
            leaderboard -> Color(0xFF86D7FF)
            else -> Color(0xFFFFD35A)
        }
        val headline = when (banner.type) {
            "game_loaded" -> stringResource(R.string.achievements_game_loaded, banner.title)
            "game_completed" -> stringResource(
                if (banner.hardcore) R.string.ra_notif_game_mastered else R.string.ra_notif_game_completed
            )
            "leaderboard_started" -> stringResource(R.string.ra_notif_lb_started)
            "leaderboard_failed" -> stringResource(R.string.ra_notif_lb_failed)
            "leaderboard_submitted", "leaderboard_scoreboard" -> stringResource(R.string.ra_notif_lb_submitted)
            else -> banner.title
        }
        val detail = when {
            banner.type == "game_completed" -> banner.title
            banner.hardcoreEnded -> stringResource(R.string.achievements_hardcore_ended)
            !leaderboard -> banner.description
            banner.score.isBlank() -> banner.title
            else -> {
                val score = if (banner.rank > 0) "${banner.score} (#${banner.rank}/${banner.entries})" else banner.score
                banner.title + "\n" + stringResource(R.string.ra_notif_lb_result, score)
            }
        }
        // Out of the way of the performance numbers.
        val right = state.showFps && state.fpsOverlayCorner == AppPreferences.FPS_OVERLAY_CORNER_TOP_LEFT
        AnimatedVisibility(
            visible = true,
            enter = fadeIn(tween(180)) + slideInVertically(tween(180)) { height -> -height },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { height -> -height },
            modifier = Modifier
                .align(if (right) AbsoluteAlignment.TopRight else AbsoluteAlignment.TopLeft)
                .absolutePadding(
                    left = if (right) 0.dp else sides + 12.dp,
                    top = top + 18.dp,
                    right = if (right) sides + 12.dp else 0.dp
                )
                .zIndex(41f)
        ) {
            Surface(
                onClick = { repository.dismissPopup(shown.serial) },
                shape = neonShape(18.dp),
                color = Color(0xF214151A),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                shadowElevation = 12.dp,
                modifier = Modifier.widthIn(min = 300.dp, max = 430.dp)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(neonShape(14.dp))
                            .background(accent.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (banner.badgeUrl.isNotBlank()) {
                            AsyncImage(
                                model = banner.badgeUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(neonShape(14.dp))
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.EmojiEvents,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (isGameLoaded || leaderboard) {
                                    "RetroAchievements"
                                } else {
                                    stringResource(R.string.achievements_title)
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = accent,
                                maxLines = 1
                            )
                            if (banner.points > 0) {
                                RaBadge(
                                    text = stringResource(R.string.achievements_points_badge, banner.points),
                                    containerColor = accent.copy(alpha = 0.18f),
                                    contentColor = accent
                                )
                            }
                        }
                        Text(
                            text = headline,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (detail.isNotBlank()) {
                            Text(
                                text = detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.78f),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/** RetroAchievements during play: leaderboard trackers, measured progress and the challenges that are on. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BoxScope.AchievementIndicators(
    state: EmulationUiState,
    hidden: Boolean,
    sides: Dp,
    bottom: Dp
) {
    val context = LocalContext.current
    val repository = remember(context) { RetroAchievementsRepository.get(context) }
    val overlay by repository.overlay.collectAsState()
    if (hidden || overlay.indicators.isEmpty()) return
    // Bottom right; the other side when the performance numbers sit there.
    val left = state.showFps && state.fpsOverlayCorner == AppPreferences.FPS_OVERLAY_CORNER_BOTTOM_RIGHT
    val window = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.toSize().toDpSize() }
    val badge = (minOf(window.width, window.height) * 0.085f).coerceIn(30.dp, 48.dp)
    val side = if (left) AbsoluteAlignment.Left else AbsoluteAlignment.Right
    val pill = Color(0xD914151A)
    val gold = Color(0xFFFFD35A)
    val trackers = overlay.indicators.filter { it.kind == AchievementIndicatorKind.TRACKER }
    val progress = overlay.indicators.firstOrNull { it.kind == AchievementIndicatorKind.PROGRESS }
    val challenges = overlay.indicators.filter { it.kind == AchievementIndicatorKind.CHALLENGE }
    // Plain boxes, not surfaces: a finger goes through them to the controls below.
    Column(
        modifier = Modifier
            .align(if (left) AbsoluteAlignment.BottomLeft else AbsoluteAlignment.BottomRight)
            .absolutePadding(
                left = if (left) sides + 12.dp else 0.dp,
                right = if (left) 0.dp else sides + 12.dp,
                bottom = bottom + 12.dp
            )
            .widthIn(max = window.width * 0.5f)
            .zIndex(34f),
        horizontalAlignment = side,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        trackers.forEach { tracker ->
            Box(
                modifier = Modifier
                    .background(pill, neonShape(16.dp))
                    .border(1.dp, Color(0xFF86D7FF).copy(alpha = 0.5f), neonShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                // Figures of one width, so that they stand still while the value runs.
                Text(
                    text = tracker.text,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                )
            }
        }
        progress?.let { item ->
            Row(
                modifier = Modifier
                    .background(pill, neonShape(20.dp))
                    .border(1.dp, gold.copy(alpha = 0.5f), neonShape(20.dp))
                    .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AchievementBadge(item, badge * 0.8f, gold)
                Text(
                    text = item.text.ifBlank { item.title },
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
        if (challenges.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp, side),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                challenges.forEach { item ->
                    Box(modifier = Modifier.border(1.dp, gold.copy(alpha = 0.6f), neonShape(10.dp))) {
                        AchievementBadge(item, badge, gold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AchievementBadge(item: AchievementIndicator, size: Dp, accent: Color) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(neonShape(10.dp))
            .background(Color(0xD914151A)),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = accent, modifier = Modifier.size(size * 0.55f))
        if (item.badgeUrl.isNotBlank()) {
            AsyncImage(
                model = item.badgeUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
