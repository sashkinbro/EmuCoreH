// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.achievements

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import com.sbro.emucoreh.R
import com.sbro.emucoreh.data.AchievementOverlayOption
import com.sbro.emucoreh.ui.settings.ToggleItem

/** What is shown and heard during play: the pop-ups, the indicators, the trackers and the sounds. */
@Composable
internal fun AchievementDisplayOptions(viewModel: AchievementsViewModel, enabled: Boolean) {
    val settings by viewModel.overlaySettings.collectAsState()
    ToggleItem(
        icon = Icons.Rounded.Notifications,
        title = stringResource(R.string.settings_ra_achievement_notifications),
        subtitle = stringResource(R.string.settings_ra_achievement_notifications_desc),
        helpText = stringResource(R.string.help_app_ra_achievement_notifications),
        checked = settings.popups,
        onCheckedChange = { viewModel.setOverlayOption(AchievementOverlayOption.POPUPS, it) },
        enabled = enabled
    )
    ToggleItem(
        icon = Icons.Rounded.EmojiEvents,
        title = stringResource(R.string.settings_ra_leaderboard_notifications),
        subtitle = stringResource(R.string.settings_ra_leaderboard_notifications_desc),
        helpText = stringResource(R.string.help_app_ra_leaderboard_notifications),
        checked = settings.leaderboardPopups,
        onCheckedChange = { viewModel.setOverlayOption(AchievementOverlayOption.LEADERBOARD_POPUPS, it) },
        enabled = enabled
    )
    ToggleItem(
        icon = Icons.Rounded.Visibility,
        title = stringResource(R.string.settings_ra_achievement_indicators),
        subtitle = stringResource(R.string.settings_ra_achievement_indicators_desc),
        helpText = stringResource(R.string.help_app_ra_indicators),
        checked = settings.indicators,
        onCheckedChange = { viewModel.setOverlayOption(AchievementOverlayOption.INDICATORS, it) },
        enabled = enabled
    )
    ToggleItem(
        icon = Icons.Rounded.Timer,
        title = stringResource(R.string.settings_ra_leaderboard_trackers),
        subtitle = stringResource(R.string.settings_ra_leaderboard_trackers_desc),
        helpText = stringResource(R.string.help_app_ra_trackers),
        checked = settings.trackers,
        onCheckedChange = { viewModel.setOverlayOption(AchievementOverlayOption.TRACKERS, it) },
        enabled = enabled
    )
    ToggleItem(
        icon = Icons.AutoMirrored.Rounded.VolumeUp,
        title = stringResource(R.string.settings_ra_sound_effects),
        subtitle = stringResource(R.string.settings_ra_sound_effects_desc),
        helpText = stringResource(R.string.help_app_ra_sound_effects),
        checked = settings.soundEffects,
        onCheckedChange = { viewModel.setOverlayOption(AchievementOverlayOption.SOUND_EFFECTS, it) },
        enabled = enabled
    )
}
