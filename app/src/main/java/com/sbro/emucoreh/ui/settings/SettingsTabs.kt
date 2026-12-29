// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sbro.emucoreh.R
import com.sbro.emucoreh.data.OverlayLayoutSnapshot
import com.sbro.emucoreh.data.SettingsSnapshot

/** One part of a tab. Only those on the screen exist; a part that shows nothing takes no space. */
internal fun LazyListScope.settingsPart(key: String, content: @Composable () -> Unit) =
    item(key = key, contentType = "settings-part") {
        Column(
            modifier = Modifier.layout { measurable, constraints ->
                val part = measurable.measure(constraints)
                val gap = if (part.height > 0) PartSpacing.roundToPx() else 0
                layout(part.width, part.height + gap) { part.place(0, 0) }
            }.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(PartSpacing)
        ) { content() }
    }

private val PartSpacing = 14.dp

internal val SettingsDefaults = SettingsSnapshot()
internal val OverlayDefaults = OverlayLayoutSnapshot()

internal enum class SettingsTab {
    General, Graphics, DualScreen, Controls, Emulation, Network, Audio, Library, Customization, GameMenu, Updates, Pro, Arcade, About
}

@Composable
internal fun SettingsTab.label(): String {
    return when (this) {
        SettingsTab.General -> stringResource(R.string.settings_general_tab)
        SettingsTab.Graphics -> stringResource(R.string.settings_graphics_tab)
        SettingsTab.Customization -> stringResource(R.string.settings_customization_tab)
        SettingsTab.GameMenu -> stringResource(R.string.settings_game_menu_tab)
        SettingsTab.Audio -> stringResource(R.string.settings_audio_tab)
        SettingsTab.Controls -> stringResource(R.string.settings_controls_tab)
        SettingsTab.Emulation -> stringResource(R.string.settings_emulation_tab)
        SettingsTab.Network -> stringResource(R.string.settings_network_tab)
        SettingsTab.Library -> stringResource(R.string.settings_library_tab)
        SettingsTab.DualScreen -> stringResource(R.string.settings_dual_screen_tab)
        SettingsTab.Updates -> stringResource(R.string.settings_updates_tab)
        SettingsTab.Pro -> stringResource(R.string.settings_pro_tab)
        SettingsTab.Arcade -> stringResource(R.string.settings_arcade_tab)
        SettingsTab.About -> stringResource(R.string.settings_about)
    }
}

internal fun SettingsTab.icon(): ImageVector {
    return when (this) {
        SettingsTab.General -> Icons.Rounded.Tune
        SettingsTab.Graphics -> Icons.Rounded.Wallpaper
        SettingsTab.Customization -> Icons.Rounded.Palette
        SettingsTab.GameMenu -> Icons.Rounded.MoreVert
        SettingsTab.Audio -> Icons.AutoMirrored.Rounded.VolumeUp
        SettingsTab.Controls -> Icons.Rounded.Gamepad
        SettingsTab.Emulation -> Icons.Rounded.Speed
        SettingsTab.Network -> Icons.Rounded.Link
        SettingsTab.Library -> Icons.Rounded.FolderOpen
        SettingsTab.DualScreen -> Icons.Rounded.OndemandVideo
        SettingsTab.Updates -> Icons.Rounded.SystemUpdateAlt
        SettingsTab.Pro -> Icons.Rounded.Star
        SettingsTab.Arcade -> Icons.Rounded.SportsEsports
        SettingsTab.About -> Icons.Rounded.Info
    }
}

internal fun String.toSettingsTab(): SettingsTab {
    return when (lowercase()) {
        "customization", "customize", "appearance", "background", "font", "layout" -> SettingsTab.Customization
        "game_menu", "game-menu", "ingame", "in-game", "menu" -> SettingsTab.GameMenu
        "audio", "sound" -> SettingsTab.Audio
        "controls" -> SettingsTab.Controls
        "graphics", "video", "renderer", "display" -> SettingsTab.Graphics
        "paths", "files", "memorycards", "memory_cards", "memory-cards", "memcards", "covers",
        "cover-art", "cover_art", "data_transfer", "transfer", "backup", "data-transfer", "library" -> SettingsTab.Library
        "saturn" -> SettingsTab.Emulation
        "performance", "emulation" -> SettingsTab.Emulation
        "network", "wlan", "adhoc" -> SettingsTab.Network
        "dual_screen", "second_display", "external_display" -> SettingsTab.DualScreen
        "updates", "update", "app_update", "app-update" -> SettingsTab.Updates
        "pro", "premium", "crimson", "support" -> SettingsTab.Pro
        "arcade", "naomi", "naomi2", "atomiswave", "mame" -> SettingsTab.Arcade
        "about" -> SettingsTab.About
        else -> SettingsTab.General
    }
}
