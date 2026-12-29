// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.achievements

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sbro.emucoreh.R
import com.sbro.emucoreh.data.AchievementOverlayOption
import com.sbro.emucoreh.ui.common.LocalSettingItemInset
import com.sbro.emucoreh.ui.common.SettingsStyledDialog
import com.sbro.emucoreh.ui.settings.ActionItem
import com.sbro.emucoreh.ui.settings.ToggleItem
import com.sbro.emucoreh.ui.theme.style.Button

/** The row of the options that opens what is shown and heard during play. */
@Composable
internal fun AchievementDisplayOptions(viewModel: AchievementsViewModel, enabled: Boolean) {
    var open by rememberSaveable { mutableStateOf(false) }
    ActionItem(
        icon = Icons.Rounded.Visibility,
        title = stringResource(R.string.settings_more_options),
        subtitle = listOf(
            stringResource(R.string.settings_ra_achievement_indicators),
            stringResource(R.string.settings_ra_leaderboard_trackers),
            stringResource(R.string.settings_ra_sound_effects)
        ).joinToString(" · "),
        actionIcon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
        actionLabel = stringResource(R.string.settings_more_options),
        onClick = { open = true },
        enabled = enabled
    )
    if (!open) return

    val settings by viewModel.overlaySettings.collectAsState()
    SettingsStyledDialog(
        title = stringResource(R.string.achievements_title),
        eyebrow = stringResource(R.string.achievements_options),
        icon = Icons.Rounded.Visibility,
        onDismissRequest = { open = false }
    ) {
        CompositionLocalProvider(LocalSettingItemInset provides 0.dp) {
            ToggleItem(
                icon = Icons.Rounded.Notifications,
                title = stringResource(R.string.settings_ra_achievement_notifications),
                subtitle = stringResource(R.string.settings_ra_achievement_notifications_desc),
                helpText = stringResource(R.string.help_app_ra_achievement_notifications),
                checked = settings.popups,
                onCheckedChange = { viewModel.setOverlayOption(AchievementOverlayOption.POPUPS, it) }
            )
            ToggleItem(
                icon = Icons.Rounded.EmojiEvents,
                title = stringResource(R.string.settings_ra_leaderboard_notifications),
                subtitle = stringResource(R.string.settings_ra_leaderboard_notifications_desc),
                helpText = stringResource(R.string.help_app_ra_leaderboard_notifications),
                checked = settings.leaderboardPopups,
                onCheckedChange = { viewModel.setOverlayOption(AchievementOverlayOption.LEADERBOARD_POPUPS, it) }
            )
            ToggleItem(
                icon = Icons.Rounded.Visibility,
                title = stringResource(R.string.settings_ra_achievement_indicators),
                subtitle = stringResource(R.string.settings_ra_achievement_indicators_desc),
                helpText = stringResource(R.string.help_app_ra_indicators),
                checked = settings.indicators,
                onCheckedChange = { viewModel.setOverlayOption(AchievementOverlayOption.INDICATORS, it) }
            )
            ToggleItem(
                icon = Icons.Rounded.Timer,
                title = stringResource(R.string.settings_ra_leaderboard_trackers),
                subtitle = stringResource(R.string.settings_ra_leaderboard_trackers_desc),
                helpText = stringResource(R.string.help_app_ra_trackers),
                checked = settings.trackers,
                onCheckedChange = { viewModel.setOverlayOption(AchievementOverlayOption.TRACKERS, it) }
            )
            ToggleItem(
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                title = stringResource(R.string.settings_ra_sound_effects),
                subtitle = stringResource(R.string.settings_ra_sound_effects_desc),
                helpText = stringResource(R.string.help_app_ra_sound_effects),
                checked = settings.soundEffects,
                onCheckedChange = { viewModel.setOverlayOption(AchievementOverlayOption.SOUND_EFFECTS, it) }
            )
        }
        Button(onClick = { open = false }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.close))
        }
    }
}
