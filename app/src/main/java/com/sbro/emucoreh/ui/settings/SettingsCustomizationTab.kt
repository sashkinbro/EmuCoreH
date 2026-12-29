// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.settings

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.clickable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.sbro.emucoreh.ui.theme.style.IconButton
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedVisibility
import com.sbro.emucoreh.data.DrawerGroupId
import com.sbro.emucoreh.ui.memorycards.VmuIcon
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.sbro.emucoreh.R
import com.sbro.emucoreh.core.LocalTvUiEnvironment
import com.sbro.emucoreh.core.UiSoundManager
import com.sbro.emucoreh.core.staysWhenScaled
import com.sbro.emucoreh.data.AppPreferences
import com.sbro.emucoreh.data.CustomTouchControlLibrary
import com.sbro.emucoreh.data.DrawerItemId
import com.sbro.emucoreh.data.EmulationSideArtwork
import com.sbro.emucoreh.data.EmulationSideArtworkRepository
import com.sbro.emucoreh.data.HomeBackgroundPreset
import com.sbro.emucoreh.data.HomeBackgroundRepository
import com.sbro.emucoreh.data.HomeBackgroundType
import com.sbro.emucoreh.data.TouchControlPressEffect
import com.sbro.emucoreh.data.UiSoundKind
import com.sbro.emucoreh.data.UiSoundPresets
import com.sbro.emucoreh.data.UiSoundSettings
import com.sbro.emucoreh.data.store.StoreKind
import com.sbro.emucoreh.data.store.StoreSoundPacks
import com.sbro.emucoreh.data.store.StoreWallpapers
import com.sbro.emucoreh.ui.common.EmulationSideArtworkOverlay
import com.sbro.emucoreh.ui.common.EmulationSideArtworkThumbnail
import com.sbro.emucoreh.ui.common.FadingLazyRow
import com.sbro.emucoreh.ui.common.GameCoverAspectRatio
import com.sbro.emucoreh.ui.common.LocalControlSkin
import com.sbro.emucoreh.ui.common.NameAndChoices
import com.sbro.emucoreh.ui.common.ProPromoCard
import com.sbro.emucoreh.ui.common.ProPromoVariant
import com.sbro.emucoreh.ui.common.TitleWithHelp
import com.sbro.emucoreh.ui.common.VectorAnalogStick
import com.sbro.emucoreh.ui.common.VectorOverlayButton
import com.sbro.emucoreh.ui.common.calculateSideArtworkPreviewLayout
import com.sbro.emucoreh.ui.common.focusFrame
import com.sbro.emucoreh.ui.common.premiumFilterChipColors
import com.sbro.emucoreh.ui.common.rememberAppliedControlSkin
import com.sbro.emucoreh.ui.common.tvChosen
import com.sbro.emucoreh.ui.common.tvFocusGroup
import com.sbro.emucoreh.ui.common.tvGamepadFocusableCard
import com.sbro.emucoreh.ui.customization.HomeBackgroundMedia
import com.sbro.emucoreh.ui.home.calculateHomeGridColumnCount
import com.sbro.emucoreh.ui.store.StoreEntryButton
import com.sbro.emucoreh.ui.theme.ScreenHorizontalPadding
import com.sbro.emucoreh.ui.theme.neon.neonChipShape
import com.sbro.emucoreh.ui.theme.neon.neonShape
import com.sbro.emucoreh.ui.theme.style.FilterChip
import com.sbro.emucoreh.ui.theme.style.Surface
import com.sbro.emucoreh.ui.theme.style.Switch
import kotlin.math.roundToInt
import com.sbro.emucoreh.ui.theme.style.CircularProgressIndicator
import androidx.annotation.StringRes
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Swipe
import com.sbro.emucoreh.core.AnimationSpeeds
import com.sbro.emucoreh.core.MotionKind

internal fun LazyListScope.customizationTab(uiState: SettingsUiState, viewModel: SettingsViewModel, actions: SettingsActions) {
    settingsPart("customization-pro") {
        ProPromoCard(
            variant = ProPromoVariant.THEMES,
            modifier = Modifier.padding(horizontal = ScreenHorizontalPadding),
            onLearnMore = actions.onOpenProTab
        )
    }
    settingsPart("customization-preview") { HomePreviewSection(uiState) }
    // Directly under the preview so the row count and card size update while
    // the slider is being dragged.
    settingsPart("customization-library") { LibraryGridSection(uiState, viewModel) }
    settingsPart("customization-background") { HomeBackgroundSection(uiState, viewModel, actions) }
    settingsPart("customization-side-artwork") { SideArtworkSection(uiState, viewModel, actions) }
    settingsPart("customization-drawer") { DrawerSection(uiState, viewModel) }
    settingsPart("customization-touch") { TouchLookSection(uiState, viewModel, actions) }
    settingsPart("customization-text") { TextSection(uiState, viewModel, actions) }
    settingsPart("customization-animations") { AnimationSection(viewModel) }
    settingsPart("customization-music") {
        UiSoundSettingsSection(
            kind = UiSoundKind.BACKGROUND_MUSIC,
            icon = Icons.Rounded.GraphicEq,
            sectionTitle = stringResource(R.string.settings_customization_music_section),
            enableSubtitle = stringResource(R.string.settings_customization_music_desc),
            helpText = stringResource(R.string.settings_customization_music_help),
            uiState = uiState,
            viewModel = viewModel,
            onPickSound = actions.launchCustomSoundPicker
        )
    }
    settingsPart("customization-click-sound") {
        UiSoundSettingsSection(
            kind = UiSoundKind.BUTTON_CLICK,
            icon = Icons.Rounded.TouchApp,
            sectionTitle = stringResource(R.string.settings_customization_click_sound_section),
            enableSubtitle = stringResource(R.string.settings_customization_click_sound_desc),
            helpText = stringResource(R.string.settings_customization_click_sound_help),
            uiState = uiState,
            viewModel = viewModel,
            onPickSound = actions.launchCustomSoundPicker
        )
    }
    settingsPart("customization-menu-sound") {
        UiSoundSettingsSection(
            kind = UiSoundKind.GAME_MENU,
            icon = Icons.Rounded.Gamepad,
            sectionTitle = stringResource(R.string.settings_customization_menu_sound_section),
            enableSubtitle = stringResource(R.string.settings_customization_menu_sound_desc),
            helpText = stringResource(R.string.settings_customization_menu_sound_help),
            uiState = uiState,
            viewModel = viewModel,
            onPickSound = actions.launchCustomSoundPicker
        )
    }
    settingsPart("customization-reset") { CustomizationResetSection(viewModel) }
}

@Composable
private fun HomePreviewSection(uiState: SettingsUiState) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val windowSize = LocalWindowInfo.current.containerSize
    val windowWidthDp = with(density) { windowSize.width.toDp().value.roundToInt() }.coerceAtLeast(1)
    val windowHeightDp = with(density) { windowSize.height.toDp().value.roundToInt() }.coerceAtLeast(1)
    val previewColumns = calculateHomeGridColumnCount(
        screenWidthDp = windowWidthDp,
        screenHeightDp = windowHeightDp,
        smallestScreenWidthDp = minOf(windowWidthDp, windowHeightDp),
        gridScale = uiState.homeGridScale
    )
    val backgroundRepository = remember(context) { HomeBackgroundRepository(context) }
    val backgroundFile = backgroundRepository.existingFile(uiState.homeBackgroundType)
    SettingsSection(title = stringResource(R.string.settings_customization_preview)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(210.dp),
            shape = neonShape(22.dp),
            color = MaterialTheme.colorScheme.background,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                HomeBackgroundMedia(
                    type = uiState.homeBackgroundType,
                    file = backgroundFile,
                    preset = uiState.homeBackgroundPreset,
                    revision = uiState.homeBackgroundRevision,
                    modifier = Modifier.fillMaxSize()
                )
                if (uiState.homeBackgroundType != HomeBackgroundType.NONE) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                MaterialTheme.colorScheme.background.copy(
                                    alpha = uiState.homeBackgroundDim / 100f
                                )
                            )
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.app_name),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            shape = neonShape(999.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
                            )
                        ) {
                            Text(
                                text = pluralStringResource(
                                    R.plurals.settings_customization_games_per_row,
                                    previewColumns,
                                    previewColumns
                                ),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.settings_customization_preview_caption),
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.78f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        repeat(previewColumns) { index ->
                            Surface(
                                modifier = Modifier
                                    .width(52.dp * uiState.homeGridScale)
                                    .aspectRatio(GameCoverAspectRatio),
                                shape = neonShape(10.dp),
                                color = when (index % 3) {
                                    0 -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)
                                    1 -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f)
                                    else -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.92f)
                                },
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(6.dp),
                                    verticalArrangement = Arrangement.Bottom
                                ) {
                                    Spacer(modifier = Modifier.weight(1f))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(0.78f)
                                            .height(3.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.32f))
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(0.52f)
                                            .height(2.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f))
                                    )
                                }
                            }
                        }
                    }
                }
                if (uiState.isBackgroundImporting) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryGridSection(uiState: SettingsUiState, viewModel: SettingsViewModel) {
    SettingsSection(title = stringResource(R.string.settings_customization_library_section)) {
        SliderItem(
            icon = Icons.Rounded.Wallpaper,
            title = stringResource(R.string.settings_customization_grid_size),
            subtitle = "",
            value = uiState.homeGridScale,
            range = AppPreferences.MIN_HOME_GRID_SCALE..AppPreferences.MAX_HOME_GRID_SCALE,
            steps = 19,
            onValueChange = viewModel::setHomeGridScale,
            valueLabel = { "${(it * 100).roundToInt()}%" },
            helpText = stringResource(R.string.settings_customization_grid_size_help),
            onResetToDefault = {
                viewModel.setHomeGridScale(AppPreferences.DEFAULT_HOME_GRID_SCALE)
            }
        )
    }
}

@Composable
private fun HomeBackgroundSection(uiState: SettingsUiState, viewModel: SettingsViewModel, actions: SettingsActions) {
    val context = LocalContext.current
    val backgroundLabel = when (uiState.homeBackgroundType) {
        HomeBackgroundType.NONE -> stringResource(R.string.settings_customization_background_none)
        HomeBackgroundType.IMAGE -> stringResource(R.string.settings_customization_background_image)
        HomeBackgroundType.GIF -> stringResource(R.string.settings_customization_background_gif)
        HomeBackgroundType.VIDEO -> stringResource(R.string.settings_customization_background_video)
        HomeBackgroundType.BUILT_IN -> homeBackgroundPresetLabel(uiState.homeBackgroundPreset)
    }
    val chooseHubItem = rememberHubChooser()
    val wallpapers = rememberHubChoices(StoreKind.WALLPAPER) { app, id -> StoreWallpapers.image(app, id) }
    val appliedWallpaperId by produceState<String?>(null, wallpapers, uiState.homeBackgroundType, uiState.homeBackgroundRevision) {
        value = StoreWallpapers.appliedId(context, uiState.homeBackgroundType)
    }
    SettingsSection(title = stringResource(R.string.settings_customization_background_section)) {
        Text(
            text = stringResource(R.string.settings_customization_background_presets),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        FadingLazyRow(
            modifier = Modifier.fillMaxWidth().tvFocusGroup(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // No keys: with them the row would keep the first built-in picture in place and hide the Hub ones before it.
            items(wallpapers.orEmpty()) { wallpaper ->
                HomeBackgroundCard(
                    label = wallpaper.name,
                    selected = wallpaper.id == appliedWallpaperId,
                    onClick = { chooseHubItem(wallpaper, null) }
                ) {
                    AsyncImage(
                        model = wallpaper.content,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            items(HomeBackgroundPreset.entries) { preset ->
                HomeBackgroundCard(
                    label = homeBackgroundPresetLabel(preset),
                    selected = uiState.homeBackgroundType == HomeBackgroundType.BUILT_IN &&
                        uiState.homeBackgroundPreset == preset,
                    onClick = { viewModel.setHomeBackgroundPreset(preset) }
                ) {
                    HomeBackgroundMedia(
                        type = HomeBackgroundType.BUILT_IN,
                        file = null,
                        preset = preset,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
        StoreEntryButton(tab = "wallpapers")
        SettingsItem(
            icon = Icons.Rounded.Wallpaper,
            label = stringResource(R.string.settings_customization_background),
            value = backgroundLabel,
            onClick = actions.launchHomeBackgroundPicker,
            helpText = stringResource(R.string.settings_customization_background_help)
        )
        if (uiState.homeBackgroundType != HomeBackgroundType.NONE) {
            SliderItem(
                icon = Icons.Rounded.Visibility,
                title = stringResource(R.string.settings_customization_background_dim),
                subtitle = "",
                value = uiState.homeBackgroundDim.toFloat(),
                range = 0f..85f,
                steps = 16,
                onValueChange = { viewModel.setHomeBackgroundDim(it.roundToInt()) },
                valueLabel = { "${it.roundToInt()}%" },
                helpText = stringResource(R.string.help_app_background_dim),
                onResetToDefault = {
                    viewModel.setHomeBackgroundDim(AppPreferences.DEFAULT_HOME_BACKGROUND_DIM)
                }
            )
            SettingsItem(
                icon = Icons.Rounded.DeleteOutline,
                label = stringResource(R.string.settings_customization_remove_background),
                value = stringResource(R.string.settings_customization_remove_background_desc),
                onClick = viewModel::clearHomeBackground
            )
        }
    }
}

@Composable
private fun SideArtworkSection(uiState: SettingsUiState, viewModel: SettingsViewModel, actions: SettingsActions) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val windowSize = LocalWindowInfo.current.containerSize
    val windowWidthDp = with(density) { windowSize.width.toDp().value.roundToInt() }.coerceAtLeast(1)
    val windowHeightDp = with(density) { windowSize.height.toDp().value.roundToInt() }.coerceAtLeast(1)
    val sideArtworkPreviewLayout = calculateSideArtworkPreviewLayout(windowWidthDp, windowHeightDp)
    val sideArtworkRepository = remember(context) { EmulationSideArtworkRepository(context) }
    val hasCustomSideArtwork = sideArtworkRepository.existingCustomFile() != null
    val sideArtworkOptions = listOf(
        EmulationSideArtwork.NONE.preferenceValue to stringResource(R.string.settings_customization_side_artwork_none),
        EmulationSideArtwork.OLYMPUS.preferenceValue to stringResource(R.string.settings_customization_side_artwork_olympus),
        EmulationSideArtwork.NIGHT_RACING.preferenceValue to stringResource(R.string.settings_customization_side_artwork_night_racing),
        EmulationSideArtwork.JUNGLE.preferenceValue to stringResource(R.string.settings_customization_side_artwork_jungle),
        EmulationSideArtwork.COLOSSUS.preferenceValue to stringResource(R.string.settings_customization_side_artwork_colossus),
        EmulationSideArtwork.GOTHIC.preferenceValue to stringResource(R.string.settings_customization_side_artwork_gothic),
        EmulationSideArtwork.STEALTH.preferenceValue to stringResource(R.string.settings_customization_side_artwork_stealth),
        EmulationSideArtwork.SAMURAI.preferenceValue to stringResource(R.string.settings_customization_side_artwork_samurai),
        EmulationSideArtwork.WEST_COAST.preferenceValue to stringResource(R.string.settings_customization_side_artwork_west_coast),
        EmulationSideArtwork.CRYSTAL.preferenceValue to stringResource(R.string.settings_customization_side_artwork_crystal)
    ) + if (hasCustomSideArtwork) {
        listOf(EmulationSideArtwork.CUSTOM.preferenceValue to stringResource(R.string.settings_customization_side_artwork_custom))
    } else {
        emptyList()
    }
    SettingsSection(title = stringResource(R.string.settings_customization_side_artwork_section)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(sideArtworkPreviewLayout.heightDp.dp),
            shape = neonShape(18.dp),
            color = Color.Black,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                EmulationSideArtworkOverlay(
                    artwork = uiState.emulationSideArtwork,
                    revision = uiState.emulationSideArtworkRevision,
                    aspectRatioMode = 2,
                    modifier = Modifier.fillMaxSize(),
                    preview = true,
                    previewContentFraction = sideArtworkPreviewLayout.contentFraction,
                    dimPercent = uiState.emulationSideArtworkDim
                )
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(sideArtworkPreviewLayout.contentFraction)
                        .align(Alignment.Center)
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF071A33), Color(0xFF142B46), Color(0xFF301B46), Color(0xFF081524))
                            )
                        )
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color(0xFF4A86E8).copy(alpha = 0.24f), Color.Transparent)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Gamepad,
                            contentDescription = null,
                            modifier = Modifier.size(30.dp),
                            tint = Color.White.copy(alpha = 0.72f)
                        )
                        Text(
                            text = stringResource(R.string.settings_customization_side_artwork_preview),
                            textAlign = TextAlign.Center,
                            color = Color.White.copy(alpha = 0.88f),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
                if (uiState.isSideArtworkImporting) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }
        }
        SideArtworkPicker(
            title = stringResource(R.string.settings_customization_side_artwork),
            options = sideArtworkOptions,
            selectedValue = uiState.emulationSideArtwork.preferenceValue,
            revision = uiState.emulationSideArtworkRevision,
            onSelect = { value ->
                viewModel.setEmulationSideArtwork(EmulationSideArtwork.fromPreference(value))
            },
            helpText = stringResource(R.string.settings_customization_side_artwork_help)
        )
        if (uiState.emulationSideArtwork != EmulationSideArtwork.NONE) {
            SliderItem(
                icon = Icons.Rounded.Visibility,
                title = stringResource(R.string.settings_customization_background_dim),
                subtitle = "",
                value = uiState.emulationSideArtworkDim.toFloat(),
                range = 0f..85f,
                steps = 16,
                onValueChange = { viewModel.setEmulationSideArtworkDim(it.roundToInt()) },
                valueLabel = { "${it.roundToInt()}%" },
                helpText = stringResource(R.string.help_app_side_artwork_dim),
                onResetToDefault = {
                    viewModel.setEmulationSideArtworkDim(AppPreferences.DEFAULT_EMULATION_SIDE_ARTWORK_DIM)
                }
            )
        }
        SettingsItem(
            icon = Icons.Rounded.Wallpaper,
            label = stringResource(R.string.settings_customization_side_artwork_import),
            value = stringResource(R.string.settings_customization_side_artwork_import_desc),
            onClick = actions.launchSideArtworkPicker
        )
        if (hasCustomSideArtwork) {
            SettingsItem(
                icon = Icons.Rounded.DeleteOutline,
                label = stringResource(R.string.settings_customization_side_artwork_remove),
                value = stringResource(R.string.settings_customization_side_artwork_remove_desc),
                onClick = viewModel::clearCustomEmulationSideArtwork
            )
        }
    }
}

@Composable
private fun DrawerSection(uiState: SettingsUiState, viewModel: SettingsViewModel) {
    val drawerItemOrder by viewModel.drawerItemOrder.collectAsState()
    SettingsSection(title = stringResource(R.string.settings_customization_drawer_section)) {
        SettingsInlineNote(stringResource(R.string.settings_customization_drawer_summary))
        DrawerVisualStylePicker(
            selected = uiState.drawerVisualStyle,
            onSelect = viewModel::setDrawerVisualStyle
        )
        DrawerGroupId.entries.forEach { group ->
            val items = group.ordered(drawerItemOrder)
            FoldingListCard(
                key = group.name,
                icon = group.icon,
                title = stringResource(group.title),
                summary = stringResource(R.string.game_dock_actions_count, items.count { it !in uiState.hiddenDrawerItems }, items.size)
            ) {
                items.forEachIndexed { index, item ->
                    DrawerItemEditorRow(
                        icon = drawerItemIcon(item),
                        title = drawerItemLabel(item),
                        visible = item !in uiState.hiddenDrawerItems,
                        required = item.required,
                        canMoveUp = index > 0,
                        canMoveDown = index < items.lastIndex,
                        onVisibleChange = { viewModel.setDrawerItemVisible(item, it) },
                        onMove = { viewModel.moveDrawerItem(item, it) }
                    )
                }
            }
        }
        SettingsInlineNote(stringResource(R.string.settings_customization_drawer_required_note))
    }
}

@Composable
private fun TouchLookSection(uiState: SettingsUiState, viewModel: SettingsViewModel, actions: SettingsActions) {
    if (touchSettingsShown()) SettingsSection(title = stringResource(R.string.settings_customization_touch_controls_section)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(124.dp),
            shape = neonShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val controlSkin = rememberAppliedControlSkin()
                if (controlSkin.loaded) CompositionLocalProvider(LocalControlSkin provides controlSkin.bitmaps) {
                VectorAnalogStick(
                    analogSize = 76.dp,
                    visualStyle = uiState.touchControlVisualStyle,
                    pressEffect = uiState.touchControlPressEffect,
                    pressed = true,
                    interactive = false
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VectorOverlayButton(
                        drawableRes = R.drawable.ic_controller_square_button,
                        width = 44.dp,
                        height = 44.dp,
                        visualStyle = uiState.touchControlVisualStyle,
                        pressEffect = uiState.touchControlPressEffect,
                        interactive = false
                    )
                    VectorOverlayButton(
                        drawableRes = R.drawable.ic_controller_cross_button,
                        width = 44.dp,
                        height = 44.dp,
                        visualStyle = uiState.touchControlVisualStyle,
                        pressEffect = uiState.touchControlPressEffect,
                        pressed = true,
                        interactive = false
                    )
                }
                }
            }
        }
        TouchControlStyleChoice(
            style = uiState.touchControlVisualStyle,
            onSelectStyle = { viewModel.setTouchControlVisualStyle(it) }
        )
        StoreEntryButton(tab = "controls")
        ChoiceSection(
            title = stringResource(R.string.settings_customization_touch_press_effect),
            options = listOf(
                TouchControlPressEffect.GROW.preferenceValue to stringResource(R.string.settings_customization_touch_press_effect_grow),
                TouchControlPressEffect.SHRINK.preferenceValue to stringResource(R.string.settings_customization_touch_press_effect_shrink),
                TouchControlPressEffect.SPRING.preferenceValue to stringResource(R.string.settings_customization_touch_press_effect_spring),
                TouchControlPressEffect.GLOW.preferenceValue to stringResource(R.string.settings_customization_touch_press_effect_glow)
            ),
            selectedValue = uiState.touchControlPressEffect.preferenceValue,
            onSelect = { value ->
                viewModel.setTouchControlPressEffect(TouchControlPressEffect.fromPreference(value))
            },
            helpText = stringResource(R.string.settings_customization_touch_press_effect_help),
            onResetToDefault = { viewModel.setTouchControlPressEffect(TouchControlPressEffect.GROW) }
        )
        if (uiState.customTouchControls.controls.isNotEmpty()) {
            CustomControlsQuickSelector(
                library = uiState.customTouchControls,
                onEnabledChange = { controlId, enabled ->
                    viewModel.saveCustomTouchControls(
                        uiState.customTouchControls.copy(
                            controls = uiState.customTouchControls.controls.map { control ->
                                if (control.id == controlId) {
                                    control.copy(enabled = enabled)
                                } else {
                                    control
                                }
                            }
                        )
                    )
                }
            )
        }
        ActionItem(
            icon = Icons.Rounded.Gamepad,
            title = stringResource(R.string.touch_control_creator_settings_entry),
            subtitle = stringResource(R.string.touch_control_creator_settings_desc),
            actionIcon = Icons.Rounded.Tune,
            actionLabel = stringResource(R.string.touch_control_creator_open),
            onClick = { actions.onOpenTouchControlCreator?.invoke() },
            enabled = actions.onOpenTouchControlCreator != null
        )
    }
}

@Composable
private fun TextSection(uiState: SettingsUiState, viewModel: SettingsViewModel, actions: SettingsActions) {
    SettingsSection(title = stringResource(R.string.settings_customization_text_section)) {
        AppFontChoiceRow(
            font = uiState.appFontChoice,
            customFontName = uiState.customFontName,
            onSelectFont = { viewModel.setAppFontChoice(it) }
        )
        SettingsItem(
            icon = Icons.Rounded.FolderOpen,
            label = stringResource(R.string.settings_customization_import_font),
            value = uiState.customFontName
                ?: stringResource(R.string.settings_customization_import_font_desc),
            onClick = actions.launchCustomFontPicker,
            helpText = stringResource(R.string.settings_customization_import_font_help)
        )
        StoreEntryButton(tab = "fonts")
        if (uiState.customFontName != null) {
            SettingsItem(
                icon = Icons.Rounded.DeleteOutline,
                label = stringResource(R.string.settings_customization_remove_font),
                value = stringResource(R.string.settings_customization_remove_font_desc),
                onClick = viewModel::clearCustomFont
            )
        }
        SliderItem(
            icon = Icons.Rounded.FormatSize,
            title = stringResource(R.string.settings_customization_font_size),
            subtitle = "",
            value = uiState.appFontScale,
            range = AppPreferences.MIN_APP_FONT_SCALE..AppPreferences.MAX_APP_FONT_SCALE,
            steps = 14,
            onValueChange = viewModel::setAppFontScale,
            valueLabel = { "${(it * 100).roundToInt()}%" },
            helpText = stringResource(R.string.settings_customization_font_size_help),
            onResetToDefault = {
                viewModel.setAppFontScale(AppPreferences.DEFAULT_APP_FONT_SCALE)
            }
        )
        Box(Modifier.staysWhenScaled()) {
            SliderItem(
                icon = Icons.Rounded.ZoomOutMap,
                title = stringResource(R.string.settings_customization_interface_scale),
                subtitle = "",
                value = uiState.interfaceScale,
                range = AppPreferences.MIN_INTERFACE_SCALE..AppPreferences.MAX_INTERFACE_SCALE,
                steps = 19,
                onValueChange = viewModel::setInterfaceScale,
                valueLabel = { "${(it * 100).roundToInt()}%" },
                helpText = stringResource(R.string.settings_customization_interface_scale_help),
                onResetToDefault = {
                    viewModel.setInterfaceScale(AppPreferences.DEFAULT_INTERFACE_SCALE)
                }
            )
        }
    }
}

@Composable
private fun AnimationSection(viewModel: SettingsViewModel) {
    val speeds by viewModel.animationSpeeds.collectAsState()
    SettingsSection(title = stringResource(R.string.settings_animations_section)) {
        val names = listOf(
            R.string.settings_animation_off, R.string.settings_animation_very_fast, R.string.settings_animation_fast,
            R.string.settings_animation_normal, R.string.settings_animation_slow, R.string.settings_animation_very_slow
        )
        ChoiceSection(
            title = stringResource(R.string.settings_animation_speed),
            options = AnimationSpeeds.PRESETS.indices.map { it to stringResource(names[it]) },
            selectedValue = AnimationSpeeds.PRESETS.indexOf(speeds.all),
            onSelect = { viewModel.setAnimationSpeed(AnimationSpeeds.PRESETS[it]) },
            helpText = stringResource(R.string.settings_animation_speed_help),
            onResetToDefault = { viewModel.setAnimationSpeed(AnimationSpeeds.NORMAL) }
        )
        val changed = MotionKind.entries.count { speeds.of(it) != AnimationSpeeds.NORMAL }
        FoldingListCard(
            key = "animation-separate",
            icon = Icons.Rounded.Speed,
            title = stringResource(R.string.settings_animation_separate),
            summary = if (changed == 0) stringResource(R.string.settings_animation_separate_none)
            else stringResource(R.string.settings_animation_separate_changed, changed)
        ) {
            val off = stringResource(R.string.settings_animation_off)
            MotionKind.entries.forEach { kind ->
                SliderItem(
                    icon = kind.icon,
                    title = stringResource(kind.title),
                    subtitle = "",
                    value = speeds.of(kind),
                    range = 0f..AnimationSpeeds.MAX,
                    steps = 11,
                    onValueChange = { viewModel.setAnimationSpeed(kind, it) },
                    valueLabel = { if (it == 0f) off else "${formatTimes(it)}x" },
                    helpText = stringResource(kind.help),
                    onResetToDefault = { viewModel.setAnimationSpeed(kind, AnimationSpeeds.NORMAL) }
                )
            }
        }
    }
}

private val MotionKind.icon: ImageVector
    get() = when (this) {
        MotionKind.SCREENS -> Icons.Rounded.Layers
        MotionKind.PAGES -> Icons.Rounded.Swipe
        MotionKind.WINDOWS -> Icons.AutoMirrored.Rounded.OpenInNew
        MotionKind.GAME_MENU -> Icons.Rounded.Gamepad
        MotionKind.DECORATIONS -> Icons.Rounded.AutoAwesome
    }

@get:StringRes
private val MotionKind.title: Int
    get() = when (this) {
        MotionKind.SCREENS -> R.string.settings_animation_screens
        MotionKind.PAGES -> R.string.settings_animation_pages
        MotionKind.WINDOWS -> R.string.settings_animation_windows
        MotionKind.GAME_MENU -> R.string.settings_animation_game_menu
        MotionKind.DECORATIONS -> R.string.settings_animation_decorations
    }

@get:StringRes
private val MotionKind.help: Int
    get() = when (this) {
        MotionKind.SCREENS -> R.string.settings_animation_screens_help
        MotionKind.PAGES -> R.string.settings_animation_pages_help
        MotionKind.WINDOWS -> R.string.settings_animation_windows_help
        MotionKind.GAME_MENU -> R.string.settings_animation_game_menu_help
        MotionKind.DECORATIONS -> R.string.settings_animation_decorations_help
    }

/** 1, 1.5, 0.25: no zeros that say nothing. */
private fun formatTimes(value: Float): String =
    ((value * 100).roundToInt() / 100.0).toBigDecimal().stripTrailingZeros().toPlainString()

@Composable
private fun CustomizationResetSection(viewModel: SettingsViewModel) {
    SettingsSection(title = stringResource(R.string.settings_customization_reset_section)) {
        SettingsItem(
            icon = Icons.Rounded.Restore,
            label = stringResource(R.string.settings_customization_reset),
            value = stringResource(R.string.settings_customization_reset_desc),
            onClick = viewModel::resetCustomization
        )
    }
}

@Composable
private fun UiSoundSettingsSection(
    kind: UiSoundKind,
    icon: ImageVector,
    sectionTitle: String,
    enableSubtitle: String,
    helpText: String,
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    onPickSound: (UiSoundKind) -> Unit
) {
    val setting = uiState.uiSounds[kind]
    SettingsSection(title = sectionTitle) {
        ToggleItem(
            icon = icon,
            title = sectionTitle,
            subtitle = enableSubtitle,
            checked = setting.enabled,
            onCheckedChange = { viewModel.setUiSoundEnabled(kind, it) },
            helpText = helpText,
            onResetToDefault = { viewModel.setUiSoundEnabled(kind, false) }
        )
        val presets = UiSoundPresets.forKind(kind)
        val customIndex = presets.size
        val packs = rememberHubChoices(StoreKind.SOUNDS, part = kind) { app, id ->
            val part = when (kind) {
                UiSoundKind.BACKGROUND_MUSIC -> "music"
                UiSoundKind.BUTTON_CLICK -> "click"
                UiSoundKind.GAME_MENU -> "menu"
            }
            id.takeIf { part in StoreSoundPacks.contents(app, id) }
        }
        val chooseHubItem = rememberHubChooser()
        fun selectPreset(presetId: String) {
            viewModel.selectUiSoundPreset(kind, presetId)
            UiSoundManager.previewPreset(kind, presetId, setting.volume)
        }
        ChoiceSection(
            title = stringResource(R.string.settings_customization_sound_file),
            options = packs.asOptions() +
                presets.mapIndexed { index, preset -> index to stringResource(preset.labelRes) } +
                (customIndex to stringResource(R.string.ui_sound_preset_custom)),
            selectedValue = if (setting.usesCustom) {
                customIndex
            } else {
                packs.selectedValue(
                    id = UiSoundPresets.packIdOf(setting.preset),
                    builtIn = presets.indexOfFirst { it.id == setting.preset }.coerceAtLeast(0)
                )
            },
            onSelect = { index ->
                val pack = packs?.getOrNull(index - HUB_CHOICE_BASE)
                when {
                    pack != null -> chooseHubItem(pack) { selectPreset(UiSoundPresets.packPresetId(pack.id)) }
                    index >= customIndex -> onPickSound(kind)
                    else -> selectPreset(presets[index].id)
                }
            },
            helpText = stringResource(R.string.settings_customization_sound_file_help),
            onResetToDefault = { viewModel.selectUiSoundPreset(kind, UiSoundPresets.DEFAULT_ID) }
        )
        StoreEntryButton(tab = "sounds")
        if (setting.usesCustom) {
            SettingsItem(
                icon = Icons.Rounded.FolderOpen,
                label = stringResource(R.string.ui_sound_preset_custom),
                value = setting.customName ?: stringResource(R.string.settings_customization_sound_custom_unnamed),
                onClick = { onPickSound(kind) }
            )
        }
        SliderItem(
            icon = Icons.AutoMirrored.Rounded.VolumeUp,
            title = stringResource(R.string.settings_customization_sound_volume),
            subtitle = "",
            value = setting.volume.toFloat(),
            range = UiSoundSettings.MIN_VOLUME.toFloat()..UiSoundSettings.MAX_VOLUME.toFloat(),
            steps = 19,
            onValueChange = { viewModel.setUiSoundVolume(kind, it.roundToInt()) },
            onValueChangeFinished = { UiSoundManager.preview(kind, it.roundToInt()) },
            valueLabel = { "${it.roundToInt()}%" },
            helpText = stringResource(R.string.help_app_ui_sound_volume),
            onResetToDefault = {
                viewModel.setUiSoundVolume(kind, UiSoundSettings.DEFAULT_VOLUME)
            }
        )
    }
}

@Composable
private fun homeBackgroundPresetLabel(preset: HomeBackgroundPreset): String = stringResource(
    when (preset) {
        HomeBackgroundPreset.OLYMPUS -> R.string.settings_customization_background_preset_olympus
        HomeBackgroundPreset.NEON_RACING -> R.string.settings_customization_background_preset_neon_racing
        HomeBackgroundPreset.TROPICAL_RUINS -> R.string.settings_customization_background_preset_tropical_ruins
        HomeBackgroundPreset.COLOSSUS_VALLEY -> R.string.settings_customization_background_preset_colossus_valley
        HomeBackgroundPreset.STEALTH_JUNGLE -> R.string.settings_customization_background_preset_stealth_jungle
        HomeBackgroundPreset.GOTHIC_CITY -> R.string.settings_customization_background_preset_gothic_city
        HomeBackgroundPreset.WEST_COAST -> R.string.settings_customization_background_preset_west_coast
        HomeBackgroundPreset.SAMURAI_NIGHT -> R.string.settings_customization_background_preset_samurai_night
        HomeBackgroundPreset.CRYSTAL_PILGRIMAGE -> R.string.settings_customization_background_preset_crystal_pilgrimage
    }
)

@Composable
private fun CustomControlsQuickSelector(
    library: CustomTouchControlLibrary,
    onEnabledChange: (controlId: String, enabled: Boolean) -> Unit
) {
    val controls = library.sanitized().controls
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.touch_control_creator_library),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        FadingLazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .tvFocusGroup(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(
                items = controls,
                key = { it.id }
            ) { control ->
                val interactionSource = remember { MutableInteractionSource() }
                FilterChip(
                    shape = neonChipShape(),
                    selected = control.enabled,
                    onClick = { onEnabledChange(control.id, !control.enabled) },
                    interactionSource = interactionSource,
                    colors = premiumFilterChipColors(),
                    label = {
                        Text(
                            text = control.name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun SideArtworkPicker(
    title: String,
    options: List<Pair<Int, String>>,
    selectedValue: Int,
    revision: Int,
    onSelect: (Int) -> Unit,
    helpText: String
) {
    NameAndChoices(8.dp) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TitleWithHelp(
                text = title,
                helpText = helpText,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        FadingLazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .tvFocusGroup(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(options, key = { it.first }) { (value, label) ->
                val artwork = EmulationSideArtwork.fromPreference(value)
                val selected = selectedValue == value
                val interactionSource = remember { MutableInteractionSource() }
                Surface(
                    onClick = { onSelect(value) },
                    modifier = Modifier
                        .tvChosen(selected)
                        .width(156.dp)
                        .aspectRatio(16f / 9f)
                        .tvGamepadFocusableCard(
                            shape = neonShape(14.dp),
                            interactionSource = interactionSource,
                            addFocusTarget = false
                        ),
                    shape = neonShape(14.dp),
                    color = Color.Black,
                    interactionSource = interactionSource,
                    border = BorderStroke(
                        if (selected) 2.dp else 1.dp,
                        if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        EmulationSideArtworkThumbnail(
                            artwork = artwork,
                            revision = revision,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.42f to Color.Transparent,
                                        1f to Color.Black.copy(alpha = 0.86f)
                                    )
                                )
                        )
                        Text(
                            text = label,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerItemEditorRow(
    icon: ImageVector,
    title: String,
    visible: Boolean,
    required: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onVisibleChange: (Boolean) -> Unit,
    onMove: (Int) -> Unit
) {
    // With a remote the whole row is the switch.
    val rowSwitch = LocalTvUiEnvironment.current.enabled && !required
    val shape = neonShape(18.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .then(
                if (rowSwitch) {
                    Modifier.focusFrame(shape).toggleable(
                        value = visible,
                        interactionSource = null,
                        indication = null,
                        role = Role.Switch,
                        onValueChange = onVisibleChange
                    )
                } else {
                    Modifier
                }
            ),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = if (rowSwitch) 13.dp else 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = title,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
                style = MaterialTheme.typography.bodyLarge
            )
            if (!LocalTvUiEnvironment.current.enabled) {
                IconButton(onClick = { onMove(-1) }, enabled = canMoveUp) {
                    Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.settings_move_up))
                }
                IconButton(onClick = { onMove(1) }, enabled = canMoveDown) {
                    Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.settings_move_down))
                }
            }
            if (required) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = stringResource(R.string.settings_game_menu_required),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(12.dp)
                        .size(20.dp)
                )
            } else {
                Switch(checked = visible, onCheckedChange = onVisibleChange.takeUnless { rowSwitch })
            }
        }
    }
}

internal fun drawerItemIcon(item: DrawerItemId): ImageVector = when (item) {
    // The same icons as the drawer itself, so the list to customise it matches what it shows.
    DrawerItemId.LIBRARY -> Icons.Rounded.Home
    DrawerItemId.CATALOG_SEARCH -> Icons.Rounded.Search
    DrawerItemId.HUB -> Icons.Rounded.Newspaper
    DrawerItemId.LAUNCH_GAME -> Icons.Rounded.PlayArrow
    DrawerItemId.LAUNCH_BIOS -> Icons.Rounded.DeveloperBoard
    DrawerItemId.GAME_SETTINGS -> Icons.Rounded.Tune
    DrawerItemId.DATA_TRANSFER -> Icons.Rounded.SwapVert
    DrawerItemId.RESET_SETTINGS -> Icons.Rounded.Restore
    DrawerItemId.MEMORY_CARDS -> VmuIcon
    DrawerItemId.SUPPORTED_FORMATS -> Icons.Rounded.Description
    DrawerItemId.TEXTURE_MANAGER -> Icons.Rounded.FolderZip
    DrawerItemId.CHEAT_MANAGER -> Icons.Rounded.SportsEsports
    DrawerItemId.ACHIEVEMENTS -> Icons.Rounded.EmojiEvents
    DrawerItemId.SAVE_STATES -> Icons.Rounded.Save
    DrawerItemId.APP_SETTINGS -> Icons.Rounded.Settings
    DrawerItemId.FEEDBACK -> Icons.Rounded.RateReview
    DrawerItemId.DISCORD -> Icons.Rounded.Forum
    DrawerItemId.PROFILE -> Icons.Rounded.Person
    DrawerItemId.PLAY_TIME -> Icons.Rounded.Timer
    DrawerItemId.PROJECTS -> Icons.Rounded.Apps
}

internal val DrawerGroupId.title: Int
    get() = when (this) {
        DrawerGroupId.QUICK -> R.string.shell_quick_actions
        DrawerGroupId.LAUNCH -> R.string.shell_executables_section
        DrawerGroupId.TOOLS -> R.string.shell_tools_section
        DrawerGroupId.APP -> R.string.shell_app_section
    }

internal val DrawerGroupId.icon: ImageVector
    get() = when (this) {
        DrawerGroupId.QUICK -> Icons.Rounded.Home
        DrawerGroupId.LAUNCH -> Icons.Rounded.PlayArrow
        DrawerGroupId.TOOLS -> Icons.Rounded.Tune
        DrawerGroupId.APP -> Icons.Rounded.Settings
    }


@Composable
internal fun drawerItemLabel(item: DrawerItemId): String = when (item) {
    DrawerItemId.LIBRARY -> stringResource(R.string.shell_library)
    DrawerItemId.CATALOG_SEARCH -> stringResource(R.string.shell_catalog_search)
    DrawerItemId.HUB -> stringResource(R.string.hub_title)
    DrawerItemId.LAUNCH_GAME -> stringResource(R.string.shell_launch_game)
    DrawerItemId.LAUNCH_BIOS -> stringResource(R.string.shell_launch_bios)
    DrawerItemId.GAME_SETTINGS -> stringResource(R.string.shell_game_settings_manager)
    DrawerItemId.DATA_TRANSFER -> stringResource(R.string.shell_data_transfer)
    DrawerItemId.RESET_SETTINGS -> stringResource(R.string.settings_reset_all_action)
    DrawerItemId.MEMORY_CARDS -> stringResource(R.string.shell_memory_cards)
    DrawerItemId.TEXTURE_MANAGER -> stringResource(R.string.shell_texture_manager)
    DrawerItemId.CHEAT_MANAGER -> stringResource(R.string.shell_cheat_manager)
    DrawerItemId.ACHIEVEMENTS -> stringResource(R.string.shell_achievements)
    DrawerItemId.SAVE_STATES -> stringResource(R.string.shell_save_states)
    DrawerItemId.APP_SETTINGS -> stringResource(R.string.shell_app_settings)
    DrawerItemId.SUPPORTED_FORMATS -> stringResource(R.string.shell_supported_formats)
    DrawerItemId.FEEDBACK -> stringResource(R.string.feedback_title)
    DrawerItemId.DISCORD -> stringResource(R.string.discord_title)
    DrawerItemId.PROFILE -> stringResource(R.string.profile_title)
    DrawerItemId.PLAY_TIME -> stringResource(R.string.nav_play_time)
    DrawerItemId.PROJECTS -> stringResource(R.string.projects_title)
}

/** A card with a list that would take a whole screen: a press unfolds it, and it stays as it was left. */
@Composable
internal fun FoldingListCard(
    key: String,
    icon: ImageVector,
    title: String,
    summary: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    var open by rememberSaveable(key) { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "fold")
    val shape = neonShape(20.dp)
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusFrame(shape)
                    .clip(shape)
                    .clickable { open = !open }
                    .semantics { stateDescription = summary }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(
                    Icons.Rounded.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.graphicsLayer { rotationZ = turn }
                )
            }
            AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = content
                )
            }
        }
    }
}
