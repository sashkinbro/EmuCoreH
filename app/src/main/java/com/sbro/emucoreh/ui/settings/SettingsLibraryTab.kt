// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SaveAs
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sbro.emucoreh.R
import com.sbro.emucoreh.core.DocumentPathResolver
import com.sbro.emucoreh.data.AppPreferences
import com.sbro.emucoreh.ui.theme.ScreenHorizontalPadding

internal fun LazyListScope.libraryTab(uiState: SettingsUiState, viewModel: SettingsViewModel, actions: SettingsActions) {
    settingsPart("library-systems") {
        com.sbro.emucoreh.ui.common.SupportedSystemsCard(
            Modifier.padding(horizontal = ScreenHorizontalPadding)
        )
    }
    settingsPart("library-paths") { PathsSection(uiState, viewModel, actions) }
    settingsPart("library-covers") { CoversSection(uiState, viewModel, actions) }
    settingsPart("library-backup") { BackupSection(actions) }
}

@Composable
private fun PathsSection(uiState: SettingsUiState, viewModel: SettingsViewModel, actions: SettingsActions) {
    val notSetLabel = stringResource(R.string.settings_not_set)
    val gameDisplayName = if (uiState.gamePaths.isEmpty()) {
        notSetLabel
    } else {
        stringResource(R.string.settings_game_folders_count, uiState.gamePaths.size)
    }
    val emulatorDataDisplayName = when {
        uiState.emulatorDataPath.isNullOrBlank() -> stringResource(
            R.string.emulator_data_location_internal
        )
        uiState.sdCardDataPath != null && uiState.emulatorDataPath == uiState.sdCardDataPath -> {
            stringResource(R.string.emulator_data_location_sd_card)
        }
        else -> DocumentPathResolver.getFallbackDisplayName(uiState.emulatorDataPath)
    }
    SettingsSection(title = stringResource(R.string.settings_paths)) {
        SettingsItem(
            icon = Icons.Rounded.FolderOpen,
            label = stringResource(R.string.settings_game_path),
            value = gameDisplayName,
            onClick = actions.launchGamePicker,
            helpText = stringResource(R.string.settings_help_game_path)
        )
        uiState.gamePaths.forEach { path ->
            SettingsItem(
                icon = Icons.Rounded.DeleteOutline,
                label = DocumentPathResolver.getFallbackDisplayName(path),
                value = stringResource(R.string.game_folders_remove),
                onClick = { viewModel.removeGamePath(path) }
            )
        }
        SettingsItem(
            icon = Icons.Rounded.SaveAs,
            label = stringResource(R.string.emulator_data_location_title),
            value = emulatorDataDisplayName,
            onClick = actions.openEmulatorDataLocationDialog,
            helpText = stringResource(R.string.emulator_data_location_description)
        )
        SettingsItem(
            icon = Icons.Rounded.Memory,
            label = stringResource(R.string.settings_bios_path),
            value = if (uiState.biosValid) {
                stringResource(R.string.onboarding_status_ready)
            } else {
                stringResource(R.string.settings_bios_picker_action)
            },
            onClick = actions.launchBiosPicker,
            helpText = stringResource(R.string.onboarding_bios_desc)
        )
        SettingsInlineNote(stringResource(R.string.bios_supported_files))
        uiState.biosPaths.forEach { path ->
            SettingsItem(
                icon = Icons.Rounded.DeleteOutline,
                label = DocumentPathResolver.getFallbackDisplayName(path),
                value = stringResource(R.string.game_folders_remove),
                onClick = { viewModel.removeBiosPath(path) }
            )
        }
        SettingsItem(
            icon = Icons.Rounded.FolderCopy,
            label = stringResource(R.string.files_title),
            value = stringResource(R.string.files_desc),
            onClick = { actions.onOpenFileManager?.invoke() },
            helpText = stringResource(R.string.files_help)
        )
    }
}

@Composable
private fun CoversSection(uiState: SettingsUiState, viewModel: SettingsViewModel, actions: SettingsActions) {
    SettingsSection(title = stringResource(R.string.settings_covers_tab)) {
        ChoiceSection(
            title = stringResource(R.string.settings_cover_art_style),
            options = listOf(
                AppPreferences.COVER_ART_STYLE_3D to stringResource(R.string.settings_cover_art_style_3d),
                AppPreferences.COVER_ART_STYLE_FLAT to stringResource(R.string.settings_cover_art_style_flat),
                AppPreferences.COVER_ART_STYLE_DISABLED to stringResource(R.string.settings_cover_art_style_disabled)
            ),
            selectedValue = uiState.coverArtStyle,
            onSelect = viewModel::setCoverArtStyle,
            helpText = stringResource(R.string.settings_help_cover_art_style),
            onResetToDefault = { viewModel.setCoverArtStyle(AppPreferences.COVER_ART_STYLE_3D) }
        )
        SettingsItem(
            icon = Icons.Rounded.DeleteOutline,
            label = stringResource(R.string.settings_clear_cover_cache),
            value = stringResource(R.string.settings_clear_cover_cache_desc),
            onClick = actions.onClearCoverCache
        )
        SettingsItem(
            icon = Icons.Rounded.Restore,
            label = stringResource(R.string.settings_reset_custom_covers),
            value = stringResource(R.string.settings_reset_custom_covers_desc),
            onClick = actions.onResetCustomCovers
        )
    }
}

@Composable
private fun BackupSection(actions: SettingsActions) {
    SettingsSection(title = stringResource(R.string.settings_backup_section_title)) {
        SettingsItem(
            icon = Icons.Rounded.Save,
            label = stringResource(R.string.settings_backup_export_title),
            value = stringResource(R.string.settings_backup_export_desc),
            onClick = actions.launchSettingsBackupExport
        )
        SettingsItem(
            icon = Icons.Rounded.FolderOpen,
            label = stringResource(R.string.settings_backup_restore_title),
            value = stringResource(R.string.settings_backup_restore_desc),
            onClick = actions.launchSettingsBackupImport
        )
        SettingsItem(
            icon = Icons.Rounded.CloudSync,
            label = stringResource(R.string.drive_title),
            value = stringResource(R.string.drive_private),
            onClick = actions.launchCloudBackup
        )
    }
}
