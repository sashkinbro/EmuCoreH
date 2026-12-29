// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.settings

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.StayPrimaryPortrait
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sbro.emucoreh.R
import com.sbro.emucoreh.core.LocalTvUiEnvironment
import com.sbro.emucoreh.core.TvInterfaceMode
import com.sbro.emucoreh.core.TvUiPolicy
import com.sbro.emucoreh.data.AppPreferences
import com.sbro.emucoreh.data.CustomThemeConfig
import com.sbro.emucoreh.data.CustomThemeLibrary
import com.sbro.emucoreh.data.theme.InstalledThemePackage
import com.sbro.emucoreh.data.theme.ThemePackageRepository
import com.sbro.emucoreh.ui.store.StoreEntryButton
import com.sbro.emucoreh.ui.theme.ThemeMode

internal fun LazyListScope.generalTab(uiState: SettingsUiState, viewModel: SettingsViewModel, actions: SettingsActions) {
    settingsPart("general") { GeneralSection(uiState, viewModel, actions) }
}

@Composable
private fun GeneralSection(uiState: SettingsUiState, viewModel: SettingsViewModel, actions: SettingsActions) {
    val context = LocalContext.current
    val defaults = SettingsDefaults
    val touch = touchSettingsShown()
    val screenTurns = !LocalTvUiEnvironment.current.launchedFromTv
    val orientationLock by viewModel.orientationLock.collectAsState()
    val emulationAllowsBothOrientations by viewModel.emulationAllowsBothOrientations.collectAsState()
    SettingsSection(title = stringResource(R.string.settings_general_tab)) {
        SettingsItem(
            icon = Icons.Rounded.Language,
            label = stringResource(R.string.settings_language),
            value = languageLabel(uiState.languageTag),
            onClick = actions.openLanguageSheet,
            helpText = stringResource(R.string.help_app_language)
        )
        val systemTelevision = remember(context) {
            TvUiPolicy.isSystemTelevision(context)
        }
        ChoiceSection(
            title = stringResource(R.string.settings_tv_interface),
            options = listOf(
                TvInterfaceMode.AUTO.preferenceValue to stringResource(R.string.settings_tv_interface_auto),
                TvInterfaceMode.STANDARD.preferenceValue to stringResource(R.string.settings_tv_interface_standard),
                TvInterfaceMode.TV.preferenceValue to stringResource(R.string.settings_tv_interface_tv)
            ),
            selectedValue = uiState.tvInterfaceMode.preferenceValue,
            onSelect = { value ->
                viewModel.setTvInterfaceMode(TvInterfaceMode.fromPreference(value))
            },
            helpText = stringResource(R.string.settings_help_tv_interface),
            onResetToDefault = { viewModel.setTvInterfaceMode(TvInterfaceMode.AUTO) }
        )
        SettingsInlineNote(
            stringResource(
                if (systemTelevision) {
                    R.string.settings_tv_interface_detected_tv
                } else {
                    R.string.settings_tv_interface_detected_standard
                }
            )
        )
        if (screenTurns) ChoiceSection(
            title = stringResource(R.string.settings_orientation_lock),
            options = listOf(
                AppPreferences.ORIENTATION_LOCK_AUTO to
                    stringResource(R.string.settings_orientation_lock_auto),
                AppPreferences.ORIENTATION_LOCK_PORTRAIT to
                    stringResource(R.string.settings_orientation_lock_portrait),
                AppPreferences.ORIENTATION_LOCK_LANDSCAPE to
                    stringResource(R.string.settings_orientation_lock_landscape)
            ),
            selectedValue = orientationLock,
            onSelect = viewModel::setOrientationLock,
            helpText = stringResource(R.string.settings_help_orientation_lock),
            onResetToDefault = {
                viewModel.setOrientationLock(AppPreferences.ORIENTATION_LOCK_AUTO)
            }
        )
        val installedThemePackages by remember {
            ThemePackageRepository.getInstance(context)
        }.installed.collectAsState()
        val themePackageId by viewModel.themePackageId.collectAsState(initial = null)
        ThemeSelector(
            selected = uiState.themeMode,
            isProUnlocked = uiState.isProUnlocked,
            customThemeLibrary = uiState.customThemeLibrary,
            themePackages = installedThemePackages,
            activeThemePackageId = themePackageId,
            onSelected = viewModel::setThemeMode,
            onThemePackageSelected = { pkg ->
                if (pkg.spec.requiresPro && !uiState.isProUnlocked) {
                    (context as? Activity)?.let { viewModel.purchasePro(it, source = "theme_package") }
                } else {
                    viewModel.applyThemePackage(pkg.id, pkg.spec.requiresPro)
                }
            },
            onCustomThemeSelected = { themeId ->
                viewModel.saveCustomThemeLibrary(
                    uiState.customThemeLibrary.copy(activeThemeId = themeId),
                    activate = true
                )
            },
            onProLockedSelected = {
                (context as? Activity)?.let { viewModel.purchasePro(it, source = "settings") }
            }
        )
        StoreEntryButton(tab = "themes")
        LiveThemeBackgroundsToggle()
        SettingsItem(
            icon = Icons.Rounded.Palette,
            label = stringResource(R.string.settings_theme_manager),
            value = if (uiState.isProUnlocked) {
                if (uiState.customTheme.name == CustomThemeConfig.DEFAULT_NAME) {
                    stringResource(R.string.theme_manager_default_name)
                } else {
                    uiState.customTheme.name
                }
            } else {
                stringResource(R.string.settings_theme_manager_locked)
            },
            onClick = { actions.onOpenThemeManager?.invoke() },
            helpText = stringResource(R.string.settings_theme_manager_desc),
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            )
        )
        ToggleItem(
            icon = Icons.Rounded.StayPrimaryPortrait,
            title = stringResource(R.string.settings_keep_screen_on),
            subtitle = stringResource(R.string.settings_keep_screen_on_desc),
            checked = uiState.keepScreenOn,
            onCheckedChange = viewModel::setKeepScreenOn,
            helpText = stringResource(R.string.settings_help_keep_screen_on),
            onResetToDefault = { viewModel.setKeepScreenOn(defaults.keepScreenOn) }
        )
        if (screenTurns) ToggleItem(
            icon = Icons.Rounded.ScreenRotation,
            title = stringResource(R.string.settings_emulation_both_orientations),
            subtitle = stringResource(R.string.settings_emulation_both_orientations_desc),
            checked = emulationAllowsBothOrientations,
            onCheckedChange = viewModel::setEmulationAllowsBothOrientations,
            helpText = stringResource(R.string.settings_help_emulation_both_orientations),
            onResetToDefault = { viewModel.setEmulationAllowsBothOrientations(false) }
        )
        if (screenTurns) ToggleItem(
            icon = Icons.Rounded.PhoneAndroid,
            title = stringResource(R.string.settings_respect_display_cutout),
            subtitle = stringResource(R.string.settings_respect_display_cutout_desc),
            checked = uiState.respectDisplayCutout,
            onCheckedChange = viewModel::setRespectDisplayCutout,
            helpText = stringResource(R.string.settings_help_respect_display_cutout),
            onResetToDefault = { viewModel.setRespectDisplayCutout(defaults.respectDisplayCutout) }
        )
        ToggleItem(
            icon = Icons.Rounded.Save,
            title = stringResource(R.string.settings_confirm_save_load_actions),
            subtitle = stringResource(R.string.settings_confirm_save_load_actions_desc),
            checked = uiState.confirmSaveLoadActions,
            onCheckedChange = viewModel::setConfirmSaveLoadActions,
            helpText = stringResource(R.string.settings_help_confirm_save_load_actions),
            onResetToDefault = { viewModel.setConfirmSaveLoadActions(defaults.confirmSaveLoadActions) }
        )
        if (touch) ToggleItem(
            icon = Icons.Rounded.Save,
            title = stringResource(R.string.settings_floating_quick_actions),
            subtitle = stringResource(R.string.settings_floating_quick_actions_desc),
            checked = uiState.floatingQuickActionsEnabled,
            onCheckedChange = viewModel::setFloatingQuickActionsEnabled,
            helpText = stringResource(R.string.settings_help_floating_quick_actions),
            onResetToDefault = { viewModel.setFloatingQuickActionsEnabled(false) }
        )
        ToggleItem(
            icon = Icons.Rounded.Visibility,
            title = stringResource(R.string.settings_show_recent_games),
            subtitle = stringResource(R.string.settings_show_recent_games_desc),
            checked = uiState.showRecentGames,
            onCheckedChange = viewModel::setShowRecentGames,
            helpText = stringResource(R.string.settings_help_recent_games),
            onResetToDefault = { viewModel.setShowRecentGames(defaults.showRecentGames) }
        )
        ToggleItem(
            icon = Icons.Rounded.Search,
            title = stringResource(R.string.settings_show_home_search),
            subtitle = stringResource(R.string.settings_show_home_search_desc),
            checked = uiState.showHomeSearch,
            onCheckedChange = viewModel::setShowHomeSearch,
            helpText = stringResource(R.string.settings_help_home_search),
            onResetToDefault = { viewModel.setShowHomeSearch(defaults.showHomeSearch) }
        )
        ToggleItem(
            icon = Icons.Rounded.Language,
            title = stringResource(R.string.settings_prefer_english_game_titles),
            subtitle = stringResource(R.string.settings_prefer_english_game_titles_desc),
            checked = uiState.preferEnglishGameTitles,
            onCheckedChange = viewModel::setPreferEnglishGameTitles,
            helpText = stringResource(R.string.settings_help_prefer_english_game_titles),
            onResetToDefault = { viewModel.setPreferEnglishGameTitles(defaults.preferEnglishGameTitles) }
        )
    }
}

@Composable
private fun ThemeSelector(
    selected: ThemeMode,
    isProUnlocked: Boolean,
    customThemeLibrary: CustomThemeLibrary,
    themePackages: List<InstalledThemePackage>,
    activeThemePackageId: String?,
    onSelected: (ThemeMode) -> Unit,
    onThemePackageSelected: (InstalledThemePackage) -> Unit,
    onCustomThemeSelected: (String) -> Unit,
    onProLockedSelected: () -> Unit
) {
    val customThemes = customThemeLibrary.sanitized().themes
    val customThemeOptionStart = 100
    val neonThemeOptionValue = 50
    val packageOptionStart = 1000
    val supportedPackages = themePackages.filter { it.isSupported }
    val localeTag = LocalConfiguration.current.locales[0]?.language ?: "en"
    val defaultThemeName = stringResource(R.string.theme_manager_default_name)
    val options = buildList {
        add(0 to stringResource(R.string.settings_theme_system))
        add(1 to stringResource(R.string.settings_theme_light))
        add(2 to stringResource(R.string.settings_theme_dark))
        add(neonThemeOptionValue to stringResource(R.string.settings_theme_neon))
        add(
            3 to if (isProUnlocked) {
                stringResource(R.string.settings_theme_pro)
            } else {
                stringResource(R.string.settings_theme_pro_locked)
            }
        )
        customThemes.forEachIndexed { index, savedTheme ->
            val name = savedTheme.config.name
                .takeUnless { it == CustomThemeConfig.DEFAULT_NAME }
                ?: defaultThemeName
            add((customThemeOptionStart + index) to name)
        }
        supportedPackages.forEachIndexed { index, pkg ->
            val name = pkg.spec.displayName(localeTag)
            add((packageOptionStart + index) to if (pkg.spec.requiresPro && !isProUnlocked) "$name (Pro)" else name)
        }
    }
    val activeCustomThemeIndex = customThemes.indexOfFirst {
        it.id == customThemeLibrary.activeThemeId
    }

    ChoiceSection(
        title = stringResource(R.string.settings_theme),
        options = options,
        helpText = stringResource(R.string.help_app_theme),
        selectedValue = when (selected) {
            ThemeMode.SYSTEM -> 0
            ThemeMode.LIGHT -> 1
            ThemeMode.DARK -> 2
            ThemeMode.PRO -> 3
            ThemeMode.NEON -> neonThemeOptionValue
            ThemeMode.CUSTOM -> if (activeCustomThemeIndex >= 0) {
                customThemeOptionStart + activeCustomThemeIndex
            } else {
                -1
            }
            ThemeMode.PACKAGE -> supportedPackages.indexOfFirst { it.id == activeThemePackageId }
                .let { index -> if (index >= 0) packageOptionStart + index else -1 }
        },
        onResetToDefault = { onSelected(ThemeMode.SYSTEM) },
        onSelect = { value ->
            when (value) {
                1 -> onSelected(ThemeMode.LIGHT)
                2 -> onSelected(ThemeMode.DARK)
                neonThemeOptionValue -> onSelected(ThemeMode.NEON)
                3 -> if (isProUnlocked) onSelected(ThemeMode.PRO) else onProLockedSelected()
                in customThemeOptionStart until customThemeOptionStart + customThemes.size -> {
                    if (isProUnlocked) {
                        onCustomThemeSelected(customThemes[value - customThemeOptionStart].id)
                    } else {
                        onProLockedSelected()
                    }
                }
                in packageOptionStart until packageOptionStart + supportedPackages.size -> {
                    onThemePackageSelected(supportedPackages[value - packageOptionStart])
                }
                else -> onSelected(ThemeMode.SYSTEM)
            }
        }
    )
}

@Composable
private fun languageLabel(tag: String?): String {
    return when (tag) {
        "en" -> stringResource(R.string.settings_language_english)
        "uk" -> stringResource(R.string.settings_language_ukrainian)
        "ru" -> stringResource(R.string.settings_language_russian)
        "es" -> stringResource(R.string.settings_language_spanish)
        "fr" -> stringResource(R.string.settings_language_french)
        "de" -> stringResource(R.string.settings_language_german)
        "pt" -> stringResource(R.string.settings_language_portuguese)
        "it" -> stringResource(R.string.settings_language_italian)
        "id", "id-ID", "in", "in-ID" -> stringResource(R.string.settings_language_indonesian)
        "hi" -> stringResource(R.string.settings_language_hindi)
        "zh", "zh-TW", "zh-Hant", "zh-Hant-TW" -> stringResource(R.string.settings_language_traditional_chinese)
        "ar" -> stringResource(R.string.settings_language_arabic)
        "fa", "fa-IR" -> stringResource(R.string.settings_language_persian)
        "ja" -> stringResource(R.string.settings_language_japanese)
        "ko" -> stringResource(R.string.settings_language_korean)
        "tr" -> stringResource(R.string.settings_language_turkish)
        "pl" -> stringResource(R.string.settings_language_polish)
        "cs" -> stringResource(R.string.settings_language_czech)
        else -> stringResource(R.string.settings_language_system)
    }
}
