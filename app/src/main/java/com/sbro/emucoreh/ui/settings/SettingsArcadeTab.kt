// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sbro.emucoreh.R
import com.sbro.emucoreh.core.DocumentPathResolver

internal fun LazyListScope.arcadeTab(uiState: SettingsUiState, viewModel: SettingsViewModel, actions: SettingsActions) {
    settingsPart("arcade-guide") { ArcadeGuideSection(actions) }
    settingsPart("arcade-bios") { ArcadeBiosSection(uiState, viewModel, actions) }
    settingsPart("arcade-covers") { ArcadeCoversSection() }
}

@Composable
private fun ArcadeGuideSection(actions: SettingsActions) {
    SettingsSection(title = stringResource(R.string.naomi_guide_title)) {
        SettingsItem(
            icon = Icons.Rounded.Info,
            label = stringResource(R.string.naomi_guide_title),
            value = stringResource(R.string.naomi_guide_settings_desc),
            onClick = actions.onOpenNaomiGuide,
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
            )
        )
    }
}

@Composable
private fun ArcadeBiosSection(uiState: SettingsUiState, viewModel: SettingsViewModel, actions: SettingsActions) {
    val arcadeBiosDisplayName = uiState.biosPath
        ?.let(DocumentPathResolver::getFallbackDisplayName)
        ?: stringResource(R.string.settings_not_set)
    SettingsSection(title = stringResource(R.string.settings_bios_path)) {
        SettingsItem(
            icon = Icons.Rounded.FolderOpen,
            label = stringResource(R.string.settings_bios_path),
            value = arcadeBiosDisplayName,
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
        SettingsInlineNote(stringResource(R.string.naomi_guide_step_bios))
    }
}

@Composable
private fun ArcadeCoversSection() {
    SettingsSection(title = stringResource(R.string.settings_covers_tab)) {
        SettingsInlineNote(stringResource(R.string.naomi_guide_step_covers))
    }
}
