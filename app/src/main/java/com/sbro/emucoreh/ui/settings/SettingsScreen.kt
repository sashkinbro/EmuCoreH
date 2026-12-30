// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.settings

import androidx.compose.foundation.lazy.LazyListScope
import com.sbro.emucoreh.core.ConsoleCoreOptions
import com.sbro.emucoreh.tv.TvPageStart
import com.sbro.emucoreh.ui.common.tvFocusOnShow
import com.sbro.emucoreh.ui.common.tvFocusFrame
import com.sbro.emucoreh.ui.common.sliderHelp
import com.sbro.emucoreh.ui.common.SliderFocus
import com.sbro.emucoreh.ui.common.tvDialogContent
import com.sbro.emucoreh.ui.common.dialogCutoutPadding
import com.sbro.emucoreh.ui.common.NameAndChoices
import com.sbro.emucoreh.ui.common.nameFocus
import com.sbro.emucoreh.ui.common.sliderCardFocus
import com.sbro.emucoreh.ui.common.showNoDocumentPickerMessage
import com.sbro.emucoreh.ui.common.safeLaunch
import com.sbro.emucoreh.ui.common.FadingLazyRow
import com.sbro.emucoreh.ui.emulation.rememberSecondaryDisplay
import com.sbro.emucoreh.ui.common.SyncedSlider
import com.sbro.emucoreh.ui.theme.style.HeaderSurface
import com.sbro.emucoreh.ui.theme.LocalThemeExtras
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SaveAs
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Checkbox
import com.sbro.emucoreh.ui.theme.style.Button
import com.sbro.emucoreh.ui.theme.style.DropdownMenu
import com.sbro.emucoreh.ui.theme.style.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import com.sbro.emucoreh.ui.theme.style.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import com.sbro.emucoreh.ui.theme.style.IconButton
import com.sbro.emucoreh.ui.theme.style.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SliderDefaults
import com.sbro.emucoreh.ui.theme.style.Surface
import com.sbro.emucoreh.ui.theme.style.Switch
import androidx.compose.material3.Text
import com.sbro.emucoreh.ui.theme.style.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sbro.emucoreh.ui.common.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sbro.emucoreh.R
import com.sbro.emucoreh.core.UiSoundManager
import com.sbro.emucoreh.core.EmulatorStorage
import com.sbro.emucoreh.core.GamepadManager
import com.sbro.emucoreh.core.NativeApp
import com.sbro.emucoreh.core.EchDcCoreOptions
import com.sbro.emucoreh.core.EmulationPlatform
import com.sbro.emucoreh.core.LocalTvUiEnvironment
import com.sbro.emucoreh.data.AppPreferences
import com.sbro.emucoreh.data.UiSoundKind
import com.sbro.emucoreh.data.CheatRepository
import com.sbro.emucoreh.data.PerGameSettingsRepository
import com.sbro.emucoreh.data.RetroArchShaderPreset
import com.sbro.emucoreh.data.SettingsBackupRepository
import com.sbro.emucoreh.data.ShaderPackInstallProgress
import com.sbro.emucoreh.data.ShaderPackInstallStage
import com.sbro.emucoreh.ui.common.EmulatorDataLocationDialog
import com.sbro.emucoreh.ui.common.NavigationBackButton
import com.sbro.emucoreh.ui.common.NaomiArcadeGuideContent
import com.sbro.emucoreh.ui.common.ProvideGamepadShoulderActions
import com.sbro.emucoreh.ui.common.RequestFocusOnResume
import com.sbro.emucoreh.ui.common.ScreenTopBar
import com.sbro.emucoreh.ui.common.ScrollableFilterTabRow
import com.sbro.emucoreh.ui.common.TitleWithHelp
import com.sbro.emucoreh.ui.common.StickyTabHeader
import com.sbro.emucoreh.ui.common.rememberStickyTabHeaderPinned
import com.sbro.emucoreh.ui.common.stickyTabTopInset
import com.sbro.emucoreh.ui.common.SettingsStyledDialog
import com.sbro.emucoreh.ui.common.TvStoragePickerHost
import com.sbro.emucoreh.ui.common.TvStorageRequest
import com.sbro.emucoreh.ui.common.appScreenTopPadding
import com.sbro.emucoreh.ui.common.gamepadActionLabel
import com.sbro.emucoreh.ui.common.gamepadFocusableCard
import com.sbro.emucoreh.ui.common.premiumFilterChipColors
import com.sbro.emucoreh.ui.common.navigationBarsHorizontalPaddingValues
import com.sbro.emucoreh.ui.common.rememberDebouncedClick
import com.sbro.emucoreh.ui.common.skipGamepadTextFieldFocus
import com.sbro.emucoreh.ui.common.tvFocusGroup
import com.sbro.emucoreh.ui.common.tvGamepadFocusableCard
import com.sbro.emucoreh.ui.profile.CloudProfilesDialog
import com.sbro.emucoreh.ui.theme.ScreenHorizontalPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.sbro.emucoreh.ui.common.AppAlertDialog as AlertDialog
import com.sbro.emucoreh.ui.theme.neon.LocalNeonTheme
import com.sbro.emucoreh.ui.theme.neon.neonAccentColor
import com.sbro.emucoreh.ui.theme.neon.neonChipShape
import com.sbro.emucoreh.ui.theme.neon.neonCornerAccent
import com.sbro.emucoreh.ui.theme.neon.neonShape
import com.sbro.emucoreh.ui.common.FadingLazyColumn
import com.sbro.emucoreh.ui.common.fadingVerticalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.ui.platform.LocalResources
import com.sbro.emucoreh.ui.theme.style.CircularProgressIndicator

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    initialTab: String = "general",
    onBackClick: (() -> Unit)? = null,
    onOpenLanguageScreen: (() -> Unit)? = null,
    onOpenControlsLayoutEditor: ((EmulationPlatform) -> Unit)? = null,
    onOpenFileManager: (() -> Unit)? = null,
    onOpenThemeManager: (() -> Unit)? = null,
    onOpenTouchControlCreator: (() -> Unit)? = null,
    onOpenGpuDriverManager: (() -> Unit)? = null,
    viewModel: SettingsViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val gamepadDeviceAssignments by GamepadManager.gamepadDeviceAssignmentsState.collectAsState()
    val ignoredGamepadDevices by GamepadManager.ignoredGamepadDevicesState.collectAsState()
    val context = LocalContext.current
    val gpuSnapshot by com.sbro.emucoreh.core.DeviceGpuInfoProvider.snapshot.collectAsState()
    val gpuDriverSupported = gpuSnapshot?.model?.let(com.sbro.emucoreh.core.GpuDriverCompatibility::vendorOfGpu)
        ?.takeIf { it != com.sbro.emucoreh.core.GpuDriverVendor.UNKNOWN }?.supportsCustomDrivers
        ?: com.sbro.emucoreh.core.GpuDriverCompatibility.supportsCustomDrivers(context)
    LaunchedEffect(context) {
        withContext(Dispatchers.IO) { com.sbro.emucoreh.core.DeviceGpuInfoProvider.preload(context) }
        viewModel.refreshInstalledGpuDrivers()
    }
    val tvUiEnabled = LocalTvUiEnvironment.current.enabled
    val topInset = appScreenTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val horizontalSystemBarPadding = navigationBarsHorizontalPaddingValues()
    val secondaryDisplay = rememberSecondaryDisplay()
    // The pager's position is the only record of the open tab, on a TV too, where nothing is swiped.
    val pages = rememberSettingsPagesState(initialTab.toSettingsTab(), direct = initialTab != "general")
    val tabsState = pages.tabs
    val pendingGamepadActionId = remember { mutableStateOf<String?>(null) }
    var pendingGamepadPadIndex by rememberSaveable { mutableIntStateOf(0) }
    // 0 = Dreamcast (console), 1 = arcade. Only selects which mapping the
    // editor shows; the running game picks its profile automatically.
    val gamepadProfileState = rememberSaveable { mutableIntStateOf(0) }
    var selectedGamepadProfile by gamepadProfileState
    var showGamepadAssignmentDialog by rememberSaveable { mutableStateOf(false) }
    var showTopBarMenu by remember { mutableStateOf(false) }
    val showResetAllSettingsDialog = remember { mutableStateOf(false) }
    var showBackupExportDialog by rememberSaveable { mutableStateOf(false) }
    var showDriveBackupDialog by rememberSaveable { mutableStateOf(false) }
    var includeSaveStatesInBackup by rememberSaveable { mutableStateOf(false) }
    var showClearCoverCacheDialog by rememberSaveable { mutableStateOf(false) }
    var showResetCustomCoversDialog by rememberSaveable { mutableStateOf(false) }
    var showEmulatorDataLocationDialog by remember { mutableStateOf(false) }
    var showNaomiArcadeGuide by rememberSaveable { mutableStateOf(false) }
    // Null while nothing is searched for.
    var search by remember { mutableStateOf<String?>(null) }
    // The option a search result has just led to.
    var searchJump by remember { mutableStateOf<SettingsJump?>(null) }
    val selectedTabFocusRequester = remember { FocusRequester() }
    val shouldRequestGamepadFocus = tvUiEnabled || remember { GamepadManager.isGamepadConnected() }
    val scope = rememberCoroutineScope()
    val backupRepository = remember(context) {
        SettingsBackupRepository(
            context = context,
            preferences = AppPreferences(context),
            perGameSettingsRepository = PerGameSettingsRepository(context),
            cheatRepository = CheatRepository(context)
        )
    }
    val backupExportSuccessMessage = stringResource(R.string.settings_backup_export_success)
    val backupExportFailureMessage = stringResource(R.string.settings_backup_export_failed)
    val backupRestoreSuccessMessage = stringResource(R.string.settings_backup_restore_success)
    val backupRestoreFailureMessage = stringResource(R.string.settings_backup_restore_failed)
    val coverCacheClearedMessage = stringResource(R.string.settings_clear_cover_cache_success)
    val coverCachePartiallyClearedMessage = stringResource(R.string.settings_clear_cover_cache_partial)
    val customCoversResetMessage = stringResource(R.string.settings_reset_custom_covers_success)
    val customCoversResetFailedMessage = stringResource(R.string.settings_reset_custom_covers_partial)
    stringResource(R.string.settings_not_set)
    val settingsListState = rememberLazyListState()
    val stickyTabInset = stickyTabTopInset()
    val settingsTabsPinned = rememberStickyTabHeaderPinned(settingsListState, "settings-tabs")
    val proPurchaseMessage = uiState.proPurchaseMessageResId?.let { stringResource(it) }
    LaunchedEffect(proPurchaseMessage) {
        val message = proPurchaseMessage ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        viewModel.clearProPurchaseMessage()
    }
    val customizationMessage = uiState.customizationMessageResId?.let { stringResource(it) }
    LaunchedEffect(customizationMessage) {
        val message = customizationMessage ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        viewModel.clearCustomizationMessage()
    }
    val shaderPackMessage = uiState.shaderPackMessageResId?.let { stringResource(it) }
    LaunchedEffect(shaderPackMessage) {
        val message = shaderPackMessage ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        viewModel.clearShaderPackMessage()
    }
    LaunchedEffect(uiState.isLoaded) {
        // Recovery path when the first snapshot was lost to a concurrent state write.
        if (!uiState.isLoaded) viewModel.ensureSettingsLoaded()
    }
    val savedLook by viewModel.settingsLook.collectAsState()
    if (!uiState.isLoaded || savedLook == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
        return
    }

    LaunchedEffect(Unit) {
        viewModel.checkMediatekCompatibilityNotice()
    }

    val gamePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? -> uri?.let(viewModel::setGamePath) }

    val biosPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? -> uri?.let(viewModel::setBiosPath) }

    val homeBackgroundPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? -> uri?.let(viewModel::installHomeBackground) }

    val sideArtworkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? -> uri?.let(viewModel::installEmulationSideArtwork) }

    val customFontPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? -> uri?.let(viewModel::installCustomFont) }

    var pendingSoundKindId by rememberSaveable { mutableStateOf<String?>(null) }
    val customSoundPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val kind = UiSoundKind.fromId(pendingSoundKindId)
        pendingSoundKindId = null
        if (uri != null && kind != null) viewModel.installUiSound(kind, uri)
    }

    val shaderPackPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? -> uri?.let(viewModel::importShaderPack) }

    var tvStorageRequest by remember { mutableStateOf<TvStorageRequest?>(null) }
    TvStoragePickerHost(
        request = tvStorageRequest,
        onDismiss = { tvStorageRequest = null },
        onBiosSelected = viewModel::setBiosPath,
        onGameFolderSelected = viewModel::setGamePath
    )
    val launchGamePicker = rememberDebouncedClick(
        onClick = {
            if (tvUiEnabled) tvStorageRequest = TvStorageRequest.GAME_FOLDER
            else gamePicker.safeLaunch(null) { context.showNoDocumentPickerMessage() }
        }
    )
    val launchBiosPicker = rememberDebouncedClick(
        onClick = {
            if (tvUiEnabled) tvStorageRequest = TvStorageRequest.BIOS_FOLDER
            else biosPicker.safeLaunch(null) { context.showNoDocumentPickerMessage() }
        }
    )
    val openEmulatorDataLocationDialog = rememberDebouncedClick(
        onClick = {
            viewModel.refreshEmulatorDataLocations()
            showEmulatorDataLocationDialog = true
        }
    )
    val openLanguageSheet = rememberDebouncedClick(onClick = { onOpenLanguageScreen?.invoke() })
    var selectedPlatformName by rememberSaveable { mutableStateOf(if (initialTab.equals("saturn", true)) EmulationPlatform.SATURN.name else com.sbro.emucoreh.core.CoreRuntime.platform.name) }
    val selectedPlatform = EmulationPlatform.valueOf(selectedPlatformName)
    val look = if (tvUiEnabled) SettingsLook.TABS else savedLook ?: SettingsLook.TABS
    val settingsTabs = remember(selectedPlatform, secondaryDisplay != null, tabsState) {
        // The pages get them before they are laid out, so that a tab this console does not have never shows.
        SettingsTab.entries.filter {
            if (it == SettingsTab.DualScreen) secondaryDisplay != null
            else selectedPlatform.coreId == 0 || segaSettingsTabAvailable(it.name)
        }.also { available ->
            val open = tabsState.aimedAt
            tabsState.update(available)
            if (open !in available) tabsState.snapTo(SettingsTab.Emulation)
        }
    }
    fun openTab(tab: SettingsTab) {
        if (tvUiEnabled) tabsState.snapTo(tab) else tabsState.goTo(tab, scope)
    }
    /** From outside the tabs: in the list of sections it opens the section too. */
    fun openSection(tab: SettingsTab) {
        if (look == SettingsLook.SECTIONS && !pages.sectionOpen) {
            tabsState.snapTo(tab)
            pages.openedDirectly = false
            pages.sectionOpen = true
        } else {
            openTab(tab)
        }
    }
    fun selectRelativeTab(offset: Int) {
        val currentIndex = settingsTabs.indexOf(tabsState.aimedAt).coerceAtLeast(0)
        // From inside a page the focus goes up first, to the tabs.
        if (!tvUiEnabled && look == SettingsLook.TABS) {
            val _ = runCatching { selectedTabFocusRequester.requestFocus() }
        }
        openTab(settingsTabs[(currentIndex + offset + settingsTabs.size) % settingsTabs.size])
        search = null
    }

    if (showEmulatorDataLocationDialog) {
        EmulatorDataLocationDialog(
            selectedLocation = EmulatorStorage.selectedStandardLocation(
                uiState.emulatorDataPath,
                uiState.sdCardDataPath
            ),
            sdCardAvailable = uiState.sdCardDataPath != null,
            onSelect = { location ->
                showEmulatorDataLocationDialog = false
                viewModel.setEmulatorDataLocation(location)
            },
            onDismiss = { showEmulatorDataLocationDialog = false }
        )
    }

    LaunchedEffect(tabsState, look, pages.sectionOpen, shouldRequestGamepadFocus) {
        if (!shouldRequestGamepadFocus || tvUiEnabled || look == SettingsLook.SECTIONS && pages.sectionOpen) return@LaunchedEffect
        snapshotFlow { tabsState.current }.collect {
            withFrameNanos { }
            val _ = runCatching { selectedTabFocusRequester.requestFocus() }
        }
    }
    // A shader pack can be downloaded from the in-game Shaders tab; re-read
    // presets when the Graphics tab opens so both stay in sync.
    LaunchedEffect(tabsState) {
        snapshotFlow { tabsState.settled }.collect { tab ->
            if (tab == SettingsTab.Graphics) viewModel.refreshShaderPresets()
        }
    }
    RequestFocusOnResume(
        focusRequester = selectedTabFocusRequester,
        enabled = shouldRequestGamepadFocus && (look == SettingsLook.TABS || !pages.sectionOpen)
    )
    DisposableEffect(pendingGamepadActionId.value) {
        val actionId = pendingGamepadActionId.value
        if (actionId != null) {
            GamepadManager.startBindingCapture(pendingGamepadPadIndex) { keyCode ->
                viewModel.setGamepadBinding(
                    pendingGamepadPadIndex,
                    actionId,
                    keyCode,
                    arcade = selectedGamepadProfile == 1
                )
                pendingGamepadActionId.value = null
            }
        } else {
            GamepadManager.cancelBindingCapture()
        }
        onDispose {
            GamepadManager.cancelBindingCapture()
        }
    }

    val settingsBackupExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val success = withContext(Dispatchers.IO) {
                backupRepository.backup(
                    destination = uri,
                    includeSaveStates = includeSaveStatesInBackup
                )
            }
            Toast.makeText(
                context,
                if (success) backupExportSuccessMessage else backupExportFailureMessage,
                Toast.LENGTH_SHORT
            ).show()
        }
    }
    val settingsBackupImporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val success = withContext(Dispatchers.IO) {
                backupRepository.restore(uri)
            }
            Toast.makeText(
                context,
                if (success) backupRestoreSuccessMessage else backupRestoreFailureMessage,
                Toast.LENGTH_SHORT
            ).show()
        }
    }
    ProvideGamepadShoulderActions(
        enabled = search == null && (look == SettingsLook.TABS || pages.sectionOpen),
        onPrevious = { selectRelativeTab(-1) },
        onNext = { selectRelativeTab(1) }
    )

    val tabState = rememberSettingsTabState(gamepadProfileState)
    val actions = remember(
        initialTab, pages, launchGamePicker, launchBiosPicker, openEmulatorDataLocationDialog, openLanguageSheet,
        onOpenControlsLayoutEditor, onOpenGpuDriverManager, onOpenFileManager, onOpenThemeManager, onOpenTouchControlCreator
    ) {
        SettingsActions(
            launchGamePicker = launchGamePicker,
            launchBiosPicker = launchBiosPicker,
            openEmulatorDataLocationDialog = openEmulatorDataLocationDialog,
            openLanguageSheet = openLanguageSheet,
            launchHomeBackgroundPicker = {
                homeBackgroundPicker.safeLaunch(arrayOf("image/*", "video/*")) { context.showNoDocumentPickerMessage() }
            },
            launchSideArtworkPicker = {
                sideArtworkPicker.safeLaunch(arrayOf("image/*")) { context.showNoDocumentPickerMessage() }
            },
            launchCustomFontPicker = {
                customFontPicker.safeLaunch(
                    arrayOf(
                        "font/ttf",
                        "font/otf",
                        "application/x-font-ttf",
                        "application/x-font-opentype",
                        "application/vnd.ms-opentype",
                        "application/octet-stream"
                    )
                ) { context.showNoDocumentPickerMessage() }
            },
            launchCustomSoundPicker = { kind ->
                pendingSoundKindId = kind.id
                customSoundPicker.safeLaunch(arrayOf("audio/*", "application/ogg")) { context.showNoDocumentPickerMessage() }
            },
            launchShaderPackPicker = {
                shaderPackPicker.safeLaunch(arrayOf("application/zip", "application/octet-stream")) { context.showNoDocumentPickerMessage() }
            },
            onClearCoverCache = { showClearCoverCacheDialog = true },
            onResetCustomCovers = { showResetCustomCoversDialog = true },
            launchSettingsBackupExport = {
                includeSaveStatesInBackup = false
                showBackupExportDialog = true
            },
            launchSettingsBackupImport = { settingsBackupImporter.safeLaunch(arrayOf("application/zip", "*/*")) { context.showNoDocumentPickerMessage() } },
            launchCloudBackup = { showDriveBackupDialog = true },
            onRequestGamepadBinding = { padIndex, actionId ->
                pendingGamepadPadIndex = padIndex
                pendingGamepadActionId.value = actionId
            },
            onOpenGamepadAssignment = { showGamepadAssignmentDialog = true },
            onOpenNaomiGuide = { showNaomiArcadeGuide = true },
            onOpenProTab = { openTab(SettingsTab.Pro) },
            onOpenControlsLayoutEditor = onOpenControlsLayoutEditor,
            onOpenGpuDriverManager = onOpenGpuDriverManager,
            onOpenFileManager = onOpenFileManager,
            onOpenThemeManager = onOpenThemeManager,
            onOpenTouchControlCreator = onOpenTouchControlCreator
        )
    }
    val absentTitles = absentSettingTitles()
    val searchEntries = if (search != null) {
        rememberSettingsSearchEntries(selectedPlatform, secondaryDisplay != null).filter { entry ->
            entry.titleRes !in absentTitles && settingsSearchEntryAvailable(selectedPlatform, entry.tab.name, entry.titleRes)
        }
    } else {
        emptyList()
    }
    // What a tab holds, as list items.
    val content: LazyListScope.(SettingsTab) -> Unit = { tab ->
        when (tab) {
            SettingsTab.General -> generalTab(uiState, viewModel, actions)
            SettingsTab.Customization -> customizationTab(uiState, viewModel, actions)
            SettingsTab.GameMenu -> gameMenuTab(uiState, selectedPlatform, viewModel)
            SettingsTab.Audio -> audioTab(uiState, selectedPlatform, viewModel)
            SettingsTab.Controls -> controlsTab(uiState, selectedPlatform, viewModel, actions, tabState)
            SettingsTab.Library -> libraryTab(uiState, viewModel, actions)
            SettingsTab.Graphics -> graphicsTab(uiState, selectedPlatform, gpuDriverSupported, viewModel, actions)
            SettingsTab.DualScreen -> dualScreenTab(secondaryDisplay)
            SettingsTab.Emulation -> emulationTab(uiState, selectedPlatform, viewModel)
            SettingsTab.Network -> networkTab()
            SettingsTab.Updates -> updatesTab(uiState, viewModel)
            SettingsTab.Pro -> proTab(uiState, viewModel)
            SettingsTab.Arcade -> arcadeTab(uiState, viewModel, actions)
            SettingsTab.About -> aboutTab(uiState)
        }
    }

    val choosePlatform: (EmulationPlatform) -> Unit = { platform ->
        if (platform != selectedPlatform) {
            selectedPlatformName = platform.name
            // The sections of a console hold other options now.
            SettingsTab.entries.filter { it.ofConsole }.forEach { tabsState.list(it).requestScrollToItem(0) }
            if (search != null) search = ""
        }
    }

    // A section another screen led to goes back to that screen; one opened here goes back to the list.
    val toSections = look == SettingsLook.SECTIONS && pages.sectionOpen && !pages.openedDirectly
    val closeSection = { pages.sectionOpen = false }
    BackHandler(enabled = toSections) { closeSection() }

    val sectionList = look == SettingsLook.SECTIONS && !pages.sectionOpen
    val topBar: @Composable () -> Unit = {
        SettingsCompactTopBar(
            title = if (look == SettingsLook.SECTIONS && !sectionList) tabsState.current.label() else stringResource(R.string.settings_title),
            subtitle = when {
                tvUiEnabled && search != null -> stringResource(R.string.settings_search_subtitle)
                sectionList -> stringResource(R.string.settings_sections_hint)
                look == SettingsLook.SECTIONS -> stringResource(R.string.settings_title)
                else -> tabsState.current.label()
            },
            topInset = (topInset - stickyTabInset).coerceAtLeast(0.dp),
            onBackClick = if (toSections) closeSection else onBackClick,
            menuExpanded = showTopBarMenu,
            onMenuExpandedChange = { showTopBarMenu = it },
            onResetAllSettingsClick = {
                showTopBarMenu = false
                showResetAllSettingsDialog.value = true
            },
            // On a phone the search comes up in a sheet of its own.
            searchEnabled = tvUiEnabled && search != null,
            searchQuery = search.orEmpty(),
            onSearchEnabledChange = { search = if (it) "" else null },
            onSearchQueryChange = { search = it },
            menu = if (tvUiEnabled) null else SettingsMenuActions(
                themes = onOpenThemeManager,
                language = openLanguageSheet.takeIf { onOpenLanguageScreen != null },
                backup = actions.launchSettingsBackupExport,
                restore = actions.launchSettingsBackupImport,
                drive = actions.launchCloudBackup,
                updates = { openSection(SettingsTab.Updates) },
                about = { openSection(SettingsTab.About) },
                resetAll = { showResetAllSettingsDialog.value = true }
            ),
            look = if (tvUiEnabled) null else look,
            onLookChange = { chosen ->
                // From the tabs to the list of sections, and back to the tab that was open in it.
                pages.sectionOpen = false
                pages.bar.show()
                viewModel.setSettingsLook(chosen)
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontalSystemBarPadding)
    ) {
        if (tvUiEnabled) {
            val activeTab = tabsState.current
            FadingLazyColumn(
                state = settingsListState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = stickyTabInset)
            ) {
                item(key = "settings-top-bar") { topBar() }

                stickyHeader(key = "settings-tabs") {
                    StickyTabHeader(
                        showDivider = settingsTabsPinned
                    ) {
                        Column {
                            PlatformSelector(selectedPlatform, choosePlatform)
                            SettingsTabRow(
                                tabs = settingsTabs,
                                selectedTab = activeTab,
                                onSelected = ::openTab,
                                selectedTabFocusRequester = selectedTabFocusRequester
                            )
                        }
                    }
                }

                item(key = "settings-top-space") { Spacer(Modifier.height(12.dp)) }
                val query = search
                if (!query.isNullOrBlank()) {
                    settingsPart("search-results") {
                        SettingsSearchResults(
                            query = query,
                            entries = searchEntries,
                            onOpen = { tab ->
                                openTab(tab)
                                search = null
                            }
                        )
                    }
                } else {
                    content(activeTab)
                }
                item(key = "settings-bottom-space") {
                    Column {
                        Spacer(modifier = Modifier.imePadding().height(10.dp))
                        Spacer(modifier = Modifier.height(bottomInset))
                    }
                }
            }
            // Back from another page a TV shows the tab where it was left, the remote stands there.
            var shownTab by rememberSaveable { mutableStateOf("") }
            LaunchedEffect(activeTab) {
                val returned = shownTab == activeTab.name
                shownTab = activeTab.name
                if (!returned) settingsListState.scrollToItem(0)
            }
        } else {
            SettingsPages(
                state = pages,
                look = look,
                onTab = ::openTab,
                onOpenSection = { tab ->
                    if (tab != tabsState.current) tabsState.snapTo(tab)
                    pages.openedDirectly = false
                    pages.sectionOpen = true
                },
                jump = searchJump,
                focusRequester = selectedTabFocusRequester,
                bottomInset = bottomInset,
                modifier = Modifier.fillMaxSize().padding(top = stickyTabInset),
                topBar = topBar,
                consoleChips = { PlatformSelector(selectedPlatform, choosePlatform) },
                content = content
            )
        }
    }

    val query = search
    if (query != null && !tvUiEnabled) {
        val found by viewModel.settingsFound.collectAsState()
        SettingsSearchSheet(
            query = query,
            onQueryChange = { search = it },
            hits = remember(searchEntries, query) { if (query.isBlank()) emptyList() else findSettings(searchEntries, query) },
            recent = found.mapNotNull { ref -> searchEntries.find { it.ref == ref } },
            names = remember(searchEntries) { searchEntries.map { it.title } },
            onForgetRecent = { viewModel.forgetFoundSettings() },
            onOpen = { entry ->
                tabsState.snapTo(entry.tab)
                pages.sectionOpen = true
                pages.openedDirectly = false
                searchJump = SettingsJump(entry.tab, entry.title)
                viewModel.rememberFoundSetting(entry.ref)
            },
            onDismiss = { search = null }
        )
    }

    if (showGamepadAssignmentDialog) {
        GamepadAssignmentDialog(
            assignments = gamepadDeviceAssignments,
            ignoredDevices = ignoredGamepadDevices,
            onAssign = viewModel::setGamepadDeviceAssignment,
            onIgnore = viewModel::setGamepadDeviceIgnored,
            onReset = viewModel::resetGamepadDeviceAssignments,
            onDismiss = { showGamepadAssignmentDialog = false }
        )
    }

    if (uiState.showMediatekCompatibilityNotice) {
        AlertDialog(
            onDismissRequest = viewModel::dismissMediatekCompatibilityNotice,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary
                )
            },
            title = {
                Text(stringResource(R.string.settings_mediatek_notice_title))
            },
            text = {
                Text(stringResource(R.string.settings_mediatek_notice_message))
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissMediatekCompatibilityNotice) {
                    Text(stringResource(android.R.string.ok))
                }
            }
        )
    }

    if (pendingGamepadActionId.value != null) {
        val dialogFocusRequester = remember { FocusRequester() }

        LaunchedEffect(Unit) {
            dialogFocusRequester.requestFocus()
        }

        AlertDialog(
            onDismissRequest = { pendingGamepadActionId.value = null },
            modifier = Modifier
                .focusRequester(dialogFocusRequester)
                .focusable()
                .onPreviewKeyEvent { keyEvent ->
                    GamepadManager.handleBindingCapture(keyEvent.nativeKeyEvent)
                },
            title = {
                Text(stringResource(R.string.settings_gamepad_mapping_listening_title))
            },
            text = {
                Text(
                    stringResource(
                        R.string.settings_gamepad_mapping_listening_player_desc,
                        gamepadPlayerLabel(pendingGamepadPadIndex),
                        gamepadActionLabel(
                            pendingGamepadActionId.value.orEmpty(),
                            arcade = selectedGamepadProfile == 1
                        )
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = { pendingGamepadActionId.value = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        )
    }

    if (showResetAllSettingsDialog.value) {
        com.sbro.emucoreh.ui.common.DestructiveConfirmDialog(
            title = stringResource(R.string.settings_reset_all_title),
            message = stringResource(R.string.settings_reset_all_confirm),
            confirmLabel = stringResource(R.string.settings_reset_all_confirm_button),
            onConfirm = {
                showResetAllSettingsDialog.value = false
                viewModel.resetAllSettings()
            },
            onDismissRequest = { showResetAllSettingsDialog.value = false }
        )
    }

    if (showClearCoverCacheDialog) {
        AlertDialog(
            onDismissRequest = { showClearCoverCacheDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text(stringResource(R.string.settings_clear_cover_cache_confirm_title)) },
            text = { Text(stringResource(R.string.settings_clear_cover_cache_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearCoverCacheDialog = false
                        viewModel.clearCoverCache { result ->
                            Toast.makeText(
                                context,
                                if (result.fullyCleared) coverCacheClearedMessage else coverCachePartiallyClearedMessage,
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                ) {
                    Text(stringResource(R.string.settings_clear_cover_cache_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearCoverCacheDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        )
    }

    if (showResetCustomCoversDialog) {
        AlertDialog(
            onDismissRequest = { showResetCustomCoversDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text(stringResource(R.string.settings_reset_custom_covers_confirm_title)) },
            text = { Text(stringResource(R.string.settings_reset_custom_covers_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetCustomCoversDialog = false
                        viewModel.resetCustomCovers { result ->
                            Toast.makeText(
                                context,
                                if (result) customCoversResetMessage else customCoversResetFailedMessage,
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                ) {
                    Text(stringResource(R.string.settings_reset_custom_covers_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetCustomCoversDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        )
    }

    if (showNaomiArcadeGuide) {
        SettingsStyledDialog(
            title = stringResource(R.string.naomi_guide_title),
            eyebrow = stringResource(R.string.app_name),
            icon = Icons.Rounded.SportsEsports,
            onDismissRequest = { showNaomiArcadeGuide = false }
        ) {
            Text(
                text = stringResource(R.string.naomi_guide_subtitle),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            NaomiArcadeGuideContent()
            Button(
                onClick = { showNaomiArcadeGuide = false },
                modifier = Modifier.fillMaxWidth(),
                shape = neonShape(18.dp)
            ) {
                Text(
                    text = stringResource(R.string.close),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            }
        }
    }

    if (showDriveBackupDialog) {
        CloudProfilesDialog(onDismiss = { showDriveBackupDialog = false }, firebaseAvailable = false, initialDrive = true)
    }

    if (showBackupExportDialog) {
        SettingsStyledDialog(
            title = stringResource(R.string.settings_backup_export_title),
            eyebrow = stringResource(R.string.settings_backup_section_title),
            icon = Icons.Rounded.Save,
            onDismissRequest = { showBackupExportDialog = false },
        ) {
            Text(
                text = stringResource(R.string.settings_backup_export_desc),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .tvFocusFrame(neonShape(18.dp))
                    .clickable {
                        includeSaveStatesInBackup = !includeSaveStatesInBackup
                    },
                shape = neonShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.26f),
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SaveAs,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_backup_include_save_states),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.settings_backup_include_save_states_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = includeSaveStatesInBackup,
                        onCheckedChange = { includeSaveStatesInBackup = it }
                    )
                }
            }

            Button(
                onClick = {
                    showBackupExportDialog = false
                    settingsBackupExporter.safeLaunch("emucoreh-settings-backup.zip") { context.showNoDocumentPickerMessage() }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = neonShape(18.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_backup_export_action),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            }
            TextButton(
                onClick = { showBackupExportDialog = false },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(android.R.string.cancel))
            }
        }
    }

}

@Composable
private fun SettingsCompactTopBar(
    title: String,
    subtitle: String,
    topInset: androidx.compose.ui.unit.Dp,
    onBackClick: (() -> Unit)?,
    menuExpanded: Boolean,
    onMenuExpandedChange: (Boolean) -> Unit,
    onResetAllSettingsClick: () -> Unit,
    searchEnabled: Boolean,
    searchQuery: String,
    onSearchEnabledChange: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    /** The longer menu of a phone or a tablet; without it the menu only resets. */
    menu: SettingsMenuActions? = null,
    look: SettingsLook? = null,
    onLookChange: (SettingsLook) -> Unit = {}
) {
    HeaderSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = ScreenHorizontalPadding,
                end = ScreenHorizontalPadding,
                top = topInset,
                bottom = 4.dp
            ),
        shape = neonShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
        tonalElevation = 1.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBackClick != null) {
                NavigationBackButton(
                    onClick = onBackClick
                )
            } else {
                Spacer(modifier = Modifier.width(12.dp))
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp, end = 8.dp)
            ) {
                if (searchEnabled) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .skipGamepadTextFieldFocus()
                            .tvFocusOnShow(),
                        singleLine = true,
                        shape = neonShape(18.dp),
                        placeholder = { Text(stringResource(R.string.settings_search_placeholder)) }
                    )
                } else {
                    Text(
                        text = com.sbro.emucoreh.ui.theme.style.themedTitleCase(title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        // Next to three buttons a long word is made smaller rather than cut.
                        autoSize = if (look == null) null else TextAutoSize.StepBased(
                            minFontSize = 13.sp,
                            maxFontSize = MaterialTheme.typography.titleLarge.fontSize,
                            stepSize = 1.sp
                        ),
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = { onSearchEnabledChange(!searchEnabled) }) {
                Icon(
                    imageVector = if (searchEnabled) Icons.Rounded.Close else Icons.Rounded.Search,
                    contentDescription = stringResource(R.string.settings_search),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (look != null) {
                val other = if (look == SettingsLook.TABS) SettingsLook.SECTIONS else SettingsLook.TABS
                IconButton(onClick = { onLookChange(other) }) {
                    Icon(
                        imageVector = if (other == SettingsLook.SECTIONS) Icons.Rounded.ViewAgenda else Icons.Rounded.ViewCarousel,
                        contentDescription = stringResource(
                            if (other == SettingsLook.SECTIONS) R.string.settings_look_sections else R.string.settings_look_tabs
                        ),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Box {
                IconButton(onClick = { onMenuExpandedChange(true) }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.settings_more_options),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (menu != null) {
                    SettingsMenu(expanded = menuExpanded, onDismiss = { onMenuExpandedChange(false) }, actions = menu)
                } else DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { onMenuExpandedChange(false) },
                    shape = neonShape(20.dp)
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.settings_reset_all_action)) },
                        onClick = onResetAllSettingsClick
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsTabRow(
    tabs: List<SettingsTab>,
    selectedTab: SettingsTab,
    onSelected: (SettingsTab) -> Unit,
    selectedTabFocusRequester: FocusRequester
) {
    ScrollableFilterTabRow(
        tabs = tabs,
        selectedTab = selectedTab,
        onSelected = onSelected,
        key = SettingsTab::name,
        label = SettingsTab::label,
        icon = SettingsTab::icon,
        selectedTabFocusRequester = selectedTabFocusRequester,
        verticalPadding = 0.dp
    )
}

// Compiled once: the settings search normalizes every entry on each keystroke.
private val SETTINGS_SEARCH_SEPARATORS = Regex("[^\\p{L}\\p{N}]+")

private fun normalizeSettingsSearchToken(value: String): String {
    return value
        .lowercase()
        .replace(SETTINGS_SEARCH_SEPARATORS, " ")
        .trim()
}

@Composable
internal fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    val neon = LocalNeonTheme.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = if (neon) title.uppercase() else title,
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.SemiBold,
                letterSpacing = if (neon) 1.2.sp else MaterialTheme.typography.titleLarge.letterSpacing
            ),
            color = if (neon) LocalThemeExtras.current.accent1 else MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = ScreenHorizontalPadding).settingsJumpAnchor(title)
        )
        if (neon) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ScreenHorizontalPadding)
                    .height(1.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(LocalThemeExtras.current.accent3, LocalThemeExtras.current.accent1, Color.Transparent)
                        )
                    )
            ) {
                Box(modifier = Modifier.fillMaxWidth())
            }
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScreenHorizontalPadding),
            shape = neonShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            border = if (neon) {
                BorderStroke(1.dp, LocalThemeExtras.current.accent1.copy(alpha = 0.14f))
            } else {
                null
            }
        ) {
            Column(
                modifier = Modifier.padding(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content
            )
        }
    }
}

@Composable
internal fun SettingsItem(
    icon: ImageVector,
    label: String,
    value: String,
    onClick: () -> Unit,
    helpText: String? = null,
    border: BorderStroke? = null,
    enabled: Boolean = true,
    progressVisible: Boolean = false,
    progress: Float? = null,
    progressLabel: String? = null,
    horizontalPadding: Dp = 16.dp
) {
    val debouncedClick = rememberDebouncedClick(onClick = onClick)
    val interactionSource = remember { MutableInteractionSource() }
    val tvUiEnabled = LocalTvUiEnvironment.current.enabled
    val itemFocusRequester = remember { FocusRequester() }
    val helpFocusRequester = remember { FocusRequester() }
    val shape = neonShape(18.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .settingsJumpAnchor(label)
            .neonCornerAccent(
                accent = neonAccentColor(label.hashCode().mod(3)),
                markSize = 9.dp
            )
            .then(
                if (tvUiEnabled && helpText != null) {
                    Modifier
                        .focusRequester(itemFocusRequester)
                        .focusProperties { right = helpFocusRequester }
                } else {
                    Modifier
                }
            )
            .gamepadFocusableCard(
                enabled = enabled,
                shape = shape,
                interactionSource = interactionSource,
                addFocusTarget = false
            ),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
        border = border,
        interactionSource = interactionSource,
        enabled = enabled,
        onClick = debouncedClick
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                val iconShape = com.sbro.emucoreh.ui.theme.style.themedIconContainerShape(neonShape(12.dp))
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(iconShape ?: androidx.compose.ui.graphics.RectangleShape)
                        .then(
                            if (iconShape == null) {
                                Modifier
                            } else if (LocalNeonTheme.current) {
                                Modifier
                                    .background(if (enabled) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.background.copy(alpha = 0.6f))
                                    .border(
                                        1.dp,
                                        LocalThemeExtras.current.accent2.copy(alpha = if (enabled) 0.35f else 0.18f),
                                        neonShape(12.dp)
                                    )
                            } else {
                                Modifier.background(
                                    MaterialTheme.colorScheme.primary.copy(alpha = if (enabled) 0.1f else 0.05f)
                                )
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (LocalNeonTheme.current) {
                            LocalThemeExtras.current.accent2.copy(alpha = if (enabled) 1f else 0.5f)
                        } else {
                            MaterialTheme.colorScheme.primary.copy(alpha = if (enabled) 1f else 0.5f)
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TitleWithHelp(
                            text = label,
                            helpText = helpText,
                            focusRequester = helpFocusRequester,
                            returnFocusRequester = itemFocusRequester,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.6f)
                    )
                }
            }
            if (progressVisible) {
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                progressLabel?.let { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.End
                    )
                }
            }
        }
    }
}

internal data class SettingsSearchEntry(
    val tab: SettingsTab,
    val title: String,
    val summary: String,
    @param:StringRes val titleRes: Int,
    /** Names the option in the list of the ones found before, whatever the language. */
    val ref: String
)

@Composable
private fun rememberSettingsSearchEntries(platform: EmulationPlatform, hasSecondaryDisplay: Boolean): List<SettingsSearchEntry> {
    val resources = LocalResources.current
    @Composable
    fun entry(tab: SettingsTab, @StringRes titleRes: Int): SettingsSearchEntry {
        return SettingsSearchEntry(
            tab = tab,
            title = stringResource(titleRes),
            summary = tab.label(),
            titleRes = titleRes,
            ref = "${tab.name}:${resources.getResourceEntryName(titleRes)}"
        )
    }
    // The options of the core, from the same lists the tabs are made of.
    @Composable
    fun coreEntries(tab: SettingsTab, options: List<EchDcCoreOptions.Option>) = options.map { entry(tab, it.labelRes) }
    val core = if (platform.coreId == 0) {
        coreEntries(SettingsTab.Graphics, EchDcCoreOptions.videoOptions() + EchDcCoreOptions.performanceOptions()) +
            coreEntries(SettingsTab.Emulation, EchDcCoreOptions.systemOptions() + EchDcCoreOptions.hacksOptions() + EchDcCoreOptions.vmuOptions()) +
            coreEntries(SettingsTab.Controls, EchDcCoreOptions.inputOptions() + EchDcCoreOptions.expansionsOptions()) +
            coreEntries(SettingsTab.Network, EchDcCoreOptions.networkOptions())
    } else {
        val options = ConsoleCoreOptions.options(platform)
        coreEntries(SettingsTab.Graphics, options.filter { it.category == "video" }) +
            coreEntries(SettingsTab.Emulation, options.filter { it.category == "system" }) +
            if (platform.isSega) coreEntries(SettingsTab.Audio, options.filter { it.category == "audio" }) else emptyList()
    }
    return (listOfNotNull(
        entry(SettingsTab.General, R.string.settings_language),
        entry(SettingsTab.General, R.string.settings_tv_interface),
        entry(SettingsTab.General, R.string.settings_theme),
        entry(SettingsTab.General, R.string.settings_theme_manager),
        entry(SettingsTab.General, R.string.settings_live_theme_background),
        entry(SettingsTab.Pro, R.string.settings_pro_title),
        entry(SettingsTab.Customization, R.string.settings_customization_background),
        entry(SettingsTab.Customization, R.string.settings_customization_side_artwork_section),
        entry(SettingsTab.Customization, R.string.settings_customization_grid_size),
        entry(SettingsTab.Customization, R.string.settings_customization_font),
        entry(SettingsTab.Customization, R.string.settings_customization_import_font),
        entry(SettingsTab.Customization, R.string.settings_customization_font_size),
        entry(SettingsTab.Customization, R.string.settings_customization_interface_scale),
        entry(SettingsTab.Customization, R.string.settings_animation_speed),
        entry(SettingsTab.Customization, R.string.settings_animation_separate),
        entry(SettingsTab.Customization, R.string.settings_customization_music_section),
        entry(SettingsTab.Customization, R.string.settings_customization_click_sound_section),
        entry(SettingsTab.Customization, R.string.settings_customization_menu_sound_section),
        entry(SettingsTab.Customization, R.string.settings_customization_touch_controls_style),
        entry(SettingsTab.Customization, R.string.settings_customization_drawer_style),
        entry(SettingsTab.Customization, R.string.settings_customization_touch_press_effect),
        entry(SettingsTab.Customization, R.string.touch_control_creator_settings_entry),
        entry(SettingsTab.Customization, R.string.settings_customization_reset),
        entry(SettingsTab.GameMenu, R.string.game_menu_edge_handle),
        entry(SettingsTab.GameMenu, R.string.game_menu_handle_gestures),
        entry(SettingsTab.GameMenu, R.string.game_menu_handle_side),
        entry(SettingsTab.GameMenu, R.string.game_menu_handle_size),
        entry(SettingsTab.GameMenu, R.string.game_menu_handle_opacity),
        entry(SettingsTab.GameMenu, R.string.settings_game_menu_tabs_section),
        entry(SettingsTab.GameMenu, R.string.settings_game_menu_layout_section),
        entry(SettingsTab.GameMenu, R.string.settings_game_menu_reset),
        entry(SettingsTab.General, R.string.settings_keep_screen_on),
        entry(SettingsTab.General, R.string.settings_emulation_both_orientations),
        entry(SettingsTab.General, R.string.settings_respect_display_cutout),
        entry(SettingsTab.General, R.string.settings_orientation_lock),
        entry(SettingsTab.General, R.string.settings_confirm_save_load_actions),
        entry(SettingsTab.General, R.string.settings_floating_quick_actions),
        entry(SettingsTab.General, R.string.settings_show_recent_games),
        entry(SettingsTab.General, R.string.settings_show_home_search),
        entry(SettingsTab.General, R.string.settings_prefer_english_game_titles),
        entry(SettingsTab.Audio, R.string.settings_audio_volume),
        entry(SettingsTab.Audio, R.string.settings_audio_mute),
        entry(SettingsTab.Audio, R.string.settings_audio_output_latency),
        entry(SettingsTab.Audio, R.string.settings_audio_minimal_latency),
        entry(SettingsTab.Controls, R.string.settings_overlay_scale),
        entry(SettingsTab.Controls, R.string.settings_edit_global_controls),
        entry(SettingsTab.Controls, R.string.settings_overlay_opacity),
        entry(SettingsTab.Controls, R.string.settings_touchscreen_left_stick),
        entry(SettingsTab.Controls, R.string.settings_touchscreen_left_stick_sensitivity),
        entry(SettingsTab.Controls, R.string.settings_touchscreen_right_stick),
        entry(SettingsTab.Controls, R.string.settings_touchscreen_right_stick_sensitivity),
        entry(SettingsTab.Controls, R.string.settings_racing_mode),
        entry(SettingsTab.Controls, R.string.settings_left_stick_sensitivity),
        entry(SettingsTab.Controls, R.string.settings_right_stick_sensitivity),
        entry(SettingsTab.Controls, R.string.settings_invert_left_stick),
        entry(SettingsTab.Controls, R.string.settings_invert_left_stick_horizontal),
        entry(SettingsTab.Controls, R.string.settings_invert_right_stick),
        entry(SettingsTab.Controls, R.string.settings_invert_right_stick_horizontal),
        entry(SettingsTab.Controls, R.string.settings_gamepad_mode),
        entry(SettingsTab.Controls, R.string.settings_gamepad_external_player_one),
        entry(SettingsTab.Controls, R.string.settings_gamepad_left_stick_negative_deadzone),
        entry(SettingsTab.Controls, R.string.settings_gamepad_right_stick_negative_deadzone),
        entry(SettingsTab.Controls, R.string.settings_gamepad_left_stick_anti_deadzone),
        entry(SettingsTab.Controls, R.string.settings_gamepad_right_stick_anti_deadzone),
        entry(SettingsTab.Controls, R.string.settings_gamepad_left_stick_curve),
        entry(SettingsTab.Controls, R.string.settings_gamepad_right_stick_curve),
        entry(SettingsTab.Controls, R.string.settings_gamepad_assignment_title),
        entry(SettingsTab.Controls, R.string.settings_gamepad_hide_overlay),
        entry(SettingsTab.Controls, R.string.settings_touch_haptics),
        entry(SettingsTab.Controls, R.string.settings_touch_haptics_preset),
        entry(SettingsTab.Controls, R.string.settings_touch_haptics_strength),
        entry(SettingsTab.Controls, R.string.settings_touch_haptics_test),
        entry(SettingsTab.Controls, R.string.settings_gamepad_button_haptics),
        entry(SettingsTab.Controls, R.string.settings_gyro_mode),
        entry(SettingsTab.Controls, R.string.settings_gyro_mode_light_gun),
        entry(SettingsTab.Controls, R.string.settings_gyro_stick),
        entry(SettingsTab.Controls, R.string.settings_arcade_device_player_1),
        entry(SettingsTab.Controls, R.string.settings_arcade_device_player_2),
        entry(SettingsTab.Controls, R.string.settings_light_gun_aim),
        entry(SettingsTab.Controls, R.string.settings_light_gun_cursor),
        entry(SettingsTab.Controls, R.string.settings_gyro_sensitivity),
        entry(SettingsTab.Controls, R.string.settings_gyro_smoothing),
        entry(SettingsTab.Controls, R.string.settings_gyro_invert_x),
        entry(SettingsTab.Controls, R.string.settings_gyro_invert_y),
        entry(SettingsTab.Controls, R.string.settings_gamepad_stick_deadzone),
        entry(SettingsTab.Controls, R.string.settings_gamepad_left_stick_sensitivity),
        entry(SettingsTab.Controls, R.string.settings_gamepad_right_stick_sensitivity),
        entry(SettingsTab.Controls, R.string.controls_remap_title),
        entry(SettingsTab.Controls, R.string.controls_floating_left_stick),
        entry(SettingsTab.Controls, R.string.controls_floating_right_stick),
        entry(SettingsTab.Controls, R.string.controls_touch_stick_deadzone),
        entry(SettingsTab.Controls, R.string.controls_touch_stick_response),
        entry(SettingsTab.Controls, R.string.controls_touch_stick_smooth_deadzone),
        entry(SettingsTab.Controls, R.string.controls_touch_stick_snap8),
        entry(SettingsTab.Controls, R.string.controls_overlay_auto_dim),
        entry(SettingsTab.Controls, R.string.controls_hold_start),
        entry(SettingsTab.Controls, R.string.controls_hotkeys),
        entry(SettingsTab.Controls, R.string.settings_pad_vibration),
        entry(SettingsTab.Controls, R.string.settings_pad_vibration_strength),
        entry(SettingsTab.Controls, R.string.settings_pad_vibration_test),
        entry(SettingsTab.Controls, R.string.settings_pad_vibration_fallback),
        entry(SettingsTab.Controls, R.string.settings_keyboard_input),
        entry(SettingsTab.Controls, R.string.settings_mouse_input),
        entry(SettingsTab.Controls, R.string.settings_keyboard_mapping_title),
        entry(SettingsTab.Controls, R.string.settings_mouse_mapping_title),
        entry(SettingsTab.Controls, R.string.settings_mouse_aim_mode),
        entry(SettingsTab.Controls, R.string.settings_mouse_sensitivity),
        entry(SettingsTab.Controls, R.string.settings_mouse_capture),
        entry(SettingsTab.Library, R.string.settings_game_path),
        entry(SettingsTab.Library, R.string.emulator_data_location_title),
        entry(SettingsTab.Library, R.string.settings_bios_path),
        entry(SettingsTab.Library, R.string.files_title),
        entry(SettingsTab.Library, R.string.settings_cover_art_style),
        entry(SettingsTab.Library, R.string.settings_clear_cover_cache),
        entry(SettingsTab.Library, R.string.settings_reset_custom_covers),
        entry(SettingsTab.Library, R.string.settings_backup_export_title),
        entry(SettingsTab.Library, R.string.settings_backup_restore_title),
        entry(SettingsTab.Library, R.string.drive_title),
        entry(SettingsTab.Graphics, R.string.settings_renderer),
        entry(SettingsTab.Graphics, R.string.settings_gpu_driver_manager_title),
        entry(SettingsTab.Graphics, R.string.settings_upscale),
        entry(SettingsTab.Graphics, R.string.settings_aspect_ratio),
        entry(SettingsTab.Graphics, R.string.settings_display_crop),
        entry(SettingsTab.Graphics, R.string.settings_retroarch_shaders),
        entry(SettingsTab.Graphics, R.string.settings_shader_preset),
        entry(SettingsTab.Graphics, R.string.settings_shader_pack_download),
        entry(SettingsTab.Graphics, R.string.settings_shader_pack_import),
        entry(SettingsTab.Emulation, R.string.settings_show_fps),
        entry(SettingsTab.Emulation, R.string.settings_target_fps),
        entry(SettingsTab.Emulation, R.string.settings_fps_overlay_mode),
        entry(SettingsTab.Emulation, R.string.settings_fps_overlay_position),
        entry(SettingsTab.Emulation, R.string.settings_fps_overlay_scale),
        entry(SettingsTab.Emulation, R.string.settings_fps_overlay_metrics),
        entry(SettingsTab.Arcade, R.string.naomi_guide_title),
        entry(SettingsTab.Arcade, R.string.settings_bios_path),
        entry(SettingsTab.Arcade, R.string.settings_covers_tab),
        if (hasSecondaryDisplay) entry(SettingsTab.DualScreen, R.string.settings_dual_screen_tab) else null,
        if (hasSecondaryDisplay) entry(SettingsTab.DualScreen, R.string.settings_companion_display_mode) else null,
        if (hasSecondaryDisplay) entry(SettingsTab.DualScreen, R.string.settings_companion_show_performance) else null,
        entry(SettingsTab.Updates, R.string.settings_updates_tab)
    ) + core).distinctBy { it.ref }
}

/** The options whose name or tab has the words of [query]. */
private fun findSettings(entries: List<SettingsSearchEntry>, query: String): List<SettingsSearchEntry> {
    val wanted = normalizeSettingsSearchToken(query)
    return entries.filter { entry -> normalizeSettingsSearchToken("${entry.title} ${entry.summary}").contains(wanted) }
}

@Composable
private fun SettingsSearchResults(
    query: String,
    entries: List<SettingsSearchEntry>,
    onOpen: (SettingsTab) -> Unit
) {
    val filtered = remember(entries, query) { findSettings(entries, query) }
    SettingsSection(title = stringResource(R.string.settings_search_results_title)) {
        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.settings_search_no_results),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            filtered.forEach { entry ->
                SettingsItem(
                    icon = entry.tab.icon(),
                    label = entry.title,
                    value = entry.summary,
                    onClick = { onOpen(entry.tab) }
                )
            }
        }
    }
}

@Composable
internal fun ToggleItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    helpText: String? = null,
    onResetToDefault: (() -> Unit)? = null,
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val context = LocalContext.current
    val tvUiEnabled = LocalTvUiEnvironment.current.enabled
    val itemFocusRequester = remember { FocusRequester() }
    val helpFocusRequester = remember { FocusRequester() }
    val resetToast = stringResource(R.string.settings_reset_to_default_toast)
    val shape = neonShape(18.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = com.sbro.emucoreh.ui.common.LocalSettingItemInset.current)
            .settingsJumpAnchor(title)
            .then(
                if (tvUiEnabled && helpText != null) {
                    Modifier
                        .focusRequester(itemFocusRequester)
                        .focusProperties { right = helpFocusRequester }
                } else {
                    Modifier
                }
            )
            .gamepadFocusableCard(
                enabled = enabled,
                shape = shape,
                interactionSource = interactionSource,
                addFocusTarget = false
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = {
                    UiSoundManager.onUiInteraction()
                    onCheckedChange(!checked)
                },
                onLongClick = onResetToDefault?.let {
                    {
                        it()
                        Toast.makeText(context, resetToast, Toast.LENGTH_SHORT).show()
                    }
                }
        ),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(neonShape(12.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TitleWithHelp(
                        text = title,
                        helpText = helpText,
                        focusRequester = helpFocusRequester,
                        returnFocusRequester = itemFocusRequester,
                        onResetToDefault = onResetToDefault,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                modifier = Modifier.padding(end = 2.dp)
            )
        }
    }
}

@Composable
internal fun ActionItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionIcon: ImageVector,
    actionLabel: String,
    onClick: () -> Unit,
    helpText: String? = null,
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val tvUiEnabled = LocalTvUiEnvironment.current.enabled
    val itemFocusRequester = remember { FocusRequester() }
    val helpFocusRequester = remember { FocusRequester() }
    val shape = neonShape(18.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = com.sbro.emucoreh.ui.common.LocalSettingItemInset.current)
            .settingsJumpAnchor(title)
            .then(
                if (tvUiEnabled && helpText != null) {
                    Modifier
                        .focusRequester(itemFocusRequester)
                        .focusProperties { right = helpFocusRequester }
                } else {
                    Modifier
                }
            )
            .gamepadFocusableCard(
                enabled = enabled,
                shape = shape,
                interactionSource = interactionSource,
                addFocusTarget = false
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(neonShape(12.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TitleWithHelp(
                        text = title,
                        helpText = helpText,
                        focusRequester = helpFocusRequester,
                        returnFocusRequester = itemFocusRequester,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(
                onClick = onClick,
                enabled = enabled
            ) {
                Icon(
                    imageVector = actionIcon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(actionLabel)
            }
        }
    }
}

@Composable
internal fun SliderItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit,
    valueLabel: ((Float) -> String)? = null,
    onValueChangeLive: ((Float) -> Unit)? = null,
    onValueChangeFinished: ((Float) -> Unit)? = null,
    helpText: String? = null,
    onResetToDefault: (() -> Unit)? = null
) {
    var sliderValue by remember { mutableFloatStateOf(value) }
    val sliderFocus = remember { SliderFocus() }
    val interactionSource = remember { MutableInteractionSource() }
    val context = LocalContext.current
    val resetToast = stringResource(R.string.settings_reset_to_default_toast)

    LaunchedEffect(value) {
        sliderValue = value
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = com.sbro.emucoreh.ui.common.LocalSettingItemInset.current)
            .settingsJumpAnchor(title)
            .sliderCardFocus(sliderFocus)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {},
                onLongClick = onResetToDefault?.let {
                    {
                        it()
                        Toast.makeText(context, resetToast, Toast.LENGTH_SHORT).show()
                    }
                }
            ),
        shape = neonShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(neonShape(12.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TitleWithHelp(
                            text = title,
                            helpText = helpText,
                            onResetToDefault = onResetToDefault,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f).sliderHelp(sliderFocus)
                        )
                    }
                    Text(
                        text = valueLabel?.invoke(sliderValue) ?: subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            SyncedSlider(
                value = sliderValue,
                onValueChange = {
                    sliderValue = it
                    onValueChangeLive?.invoke(it)
                },
                onValueChangeFinished = {
                    onValueChange(sliderValue)
                    onValueChangeFinished?.invoke(sliderValue)
                },
                valueRange = range,
                steps = steps,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
internal fun ShaderPackDownloadItem(
    installed: Boolean,
    busy: Boolean,
    progress: ShaderPackInstallProgress?,
    onClick: () -> Unit
) {
    SettingsItem(
        icon = if (installed) {
            Icons.Rounded.CheckCircle
        } else {
            Icons.Rounded.SystemUpdateAlt
        },
        label = stringResource(R.string.settings_shader_pack_download),
        value = when {
            busy &&
                progress?.stage == ShaderPackInstallStage.DOWNLOADING ->
                stringResource(R.string.texture_download_status_downloading)
            busy -> stringResource(R.string.settings_shader_pack_working)
            installed -> stringResource(R.string.settings_shader_pack_installed)
            else -> stringResource(R.string.settings_shader_pack_download_desc)
        },
        onClick = onClick,
        enabled = !busy,
        progressVisible = busy,
        progress = progress?.fraction
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ShaderPresetSelector(
    title: String,
    presets: List<RetroArchShaderPreset>,
    selectedPath: String,
    onSelect: (String) -> Unit,
    helpText: String,
    leadingOptions: List<Pair<String, String>> = emptyList(),
    cardHorizontalPadding: Dp = 16.dp,
    onRemove: (suspend (Set<String>) -> Boolean)? = null
) {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var expandedCategoryKey by rememberSaveable { mutableStateOf<String?>(null) }
    var manageMode by remember { mutableStateOf(false) }
    var removalSelection by remember { mutableStateOf(emptySet<String>()) }
    var confirmRemoval by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    val removalScope = rememberCoroutineScope()
    val context = LocalContext.current
    val removalFailed = stringResource(R.string.settings_shader_presets_remove_failed)
    val removablePaths = remember(presets) { presets.map { it.absolutePath }.toSet() }
    LaunchedEffect(removablePaths) { removalSelection = removalSelection.intersect(removablePaths) }
    val categoryListState = rememberLazyListState()
    val noneLabel = stringResource(R.string.settings_shader_preset_none)
    val selectedLabel = leadingOptions.firstOrNull { (path, _) -> path == selectedPath }?.second
        ?: presets
            .firstOrNull { it.absolutePath == selectedPath }
            ?.label
            ?.substringAfterLast('/')
        ?: noneLabel

    SettingsItem(
        icon = Icons.Rounded.AutoFixHigh,
        label = title,
        value = selectedLabel,
        onClick = {
            query = ""
            searchExpanded = false
            expandedCategoryKey = null
            manageMode = false
            removalSelection = emptySet()
            showDialog = true
        },
        helpText = helpText,
        horizontalPadding = cardHorizontalPadding
    )

    if (showDialog) {
        val generalLabel = stringResource(R.string.settings_general_tab)
        val groups = remember(presets, noneLabel, generalLabel, leadingOptions, query) {
            buildShaderPresetDialogGroups(
                presets = presets,
                leadingOptions = leadingOptions,
                noneLabel = noneLabel,
                generalLabel = generalLabel,
                query = query
            )
        }
        val searchFocusRequester = remember { FocusRequester() }
        val keyboardController = LocalSoftwareKeyboardController.current

        LaunchedEffect(searchExpanded) {
            if (searchExpanded) searchFocusRequester.requestFocus()
        }

        LaunchedEffect(query) {
            expandedCategoryKey = null
        }

        Dialog(
            onDismissRequest = { if (!removing) showDialog = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .dialogCutoutPadding()
                    .imePadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                val isLandscape = maxWidth > maxHeight
                Surface(
                    modifier = Modifier
                        .fillMaxWidth(if (isLandscape) 0.82f else 0.94f)
                        .widthIn(max = if (isLandscape) 960.dp else 720.dp)
                        .fillMaxHeight(if (isLandscape) 0.94f else 0.86f),
                    shape = neonShape(30.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
                    )
                ) {
                    Column(modifier = Modifier.fillMaxSize().tvDialogContent()) {
                        Row(
                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Surface(
                                modifier = Modifier.size(if (isLandscape) 50.dp else 56.dp),
                                shape = neonShape(18.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoFixHigh,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(if (isLandscape) 27.dp else 30.dp)
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_retroarch_shaders),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(
                                onClick = {
                                    searchExpanded = !searchExpanded
                                    if (!searchExpanded) {
                                        query = ""
                                        keyboardController?.hide()
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = stringResource(R.string.settings_search),
                                    tint = if (searchExpanded) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }

                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
                        )

                        AnimatedVisibility(
                            visible = searchExpanded,
                            enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
                        ) {
                            OutlinedTextField(
                                value = query,
                                onValueChange = { query = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = 22.dp,
                                        top = 6.dp,
                                        end = 22.dp,
                                        bottom = 4.dp
                                    )
                                    .focusRequester(searchFocusRequester)
                                    .skipGamepadTextFieldFocus(),
                                label = { Text(title) },
                                singleLine = true,
                                leadingIcon = {
                                    Icon(imageVector = Icons.Rounded.Search, contentDescription = null)
                                },
                                trailingIcon = {
                                    IconButton(
                                        onClick = {
                                            query = ""
                                            searchExpanded = false
                                            keyboardController?.hide()
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.home_search_clear)
                                        )
                                    }
                                },
                                shape = neonShape(18.dp)
                            )
                        }

                        if (groups.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(R.string.home_empty_search_title),
                                    textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            AnimatedContent(
                                targetState = expandedCategoryKey,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                label = "shader-preset-category"
                            ) { categoryKey ->
                                val expandedGroup = groups.firstOrNull { it.key == categoryKey }
                                if (expandedGroup == null) {
                                    ShaderPresetCategoryList(
                                        groups = groups,
                                        selectedPath = selectedPath,
                                        listState = categoryListState,
                                        onOpenCategory = { expandedCategoryKey = it }
                                    )
                                } else {
                                    ShaderPresetCategoryOptions(
                                        group = expandedGroup,
                                        selectedPath = selectedPath,
                                        onCloseCategory = { expandedCategoryKey = null },
                                        removalSelection = if (manageMode) removalSelection else null,
                                        removablePaths = removablePaths,
                                        onSelect = { path ->
                                            if (manageMode) {
                                                if (path in removablePaths && !removing) {
                                                    removalSelection = if (path in removalSelection) removalSelection - path else removalSelection + path
                                                }
                                            } else {
                                                onSelect(path)
                                                showDialog = false
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
                        )
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            if (onRemove != null) {
                                TextButton(enabled = !removing, onClick = {
                                    manageMode = !manageMode
                                    removalSelection = emptySet()
                                }) { Text(stringResource(R.string.settings_shader_presets_manage)) }
                                if (manageMode) {
                                    TextButton(enabled = removalSelection.isNotEmpty() && !removing,
                                        onClick = { confirmRemoval = true }) { Text(stringResource(R.string.delete)) }
                                }
                            }
                            TextButton(enabled = !removing, onClick = { showDialog = false }) {
                                Text(stringResource(R.string.close))
                            }
                        }
                    }
                }
            }
        }
    }
    if (confirmRemoval) {
        AlertDialog(
            onDismissRequest = { confirmRemoval = false },
            title = { Text(stringResource(R.string.settings_shader_presets_remove_title)) },
            text = { Text(stringResource(R.string.settings_shader_presets_remove_body, removalSelection.size)) },
            confirmButton = {
                TextButton(onClick = {
                    val paths = removalSelection.intersect(removablePaths)
                    confirmRemoval = false
                    removing = true
                    removalScope.launch {
                        try {
                            if (paths.isNotEmpty() && onRemove?.invoke(paths) == true) {
                                removalSelection = emptySet()
                            } else Toast.makeText(context, removalFailed, Toast.LENGTH_SHORT).show()
                        } catch (error: kotlinx.coroutines.CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            Toast.makeText(context, removalFailed, Toast.LENGTH_SHORT).show()
                        } finally { removing = false }
                    }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmRemoval = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }

}

internal data class ShaderPresetDialogGroup(
    val key: String,
    val title: String,
    val options: List<Pair<String, String>>,
    val stripsCategoryPrefix: Boolean
)

private const val SHADER_PRESET_GENERAL_GROUP_KEY = "__shader_preset_general__"

internal fun buildShaderPresetDialogGroups(
    presets: List<RetroArchShaderPreset>,
    leadingOptions: List<Pair<String, String>>,
    noneLabel: String,
    generalLabel: String,
    query: String
): List<ShaderPresetDialogGroup> {
    val rootPresets = presets
        .filterNot { '/' in it.label }
        .map { it.absolutePath to it.label }
    val generalGroup = ShaderPresetDialogGroup(
        key = SHADER_PRESET_GENERAL_GROUP_KEY,
        title = generalLabel,
        options = leadingOptions + listOf("" to noneLabel) + rootPresets,
        stripsCategoryPrefix = false
    )
    val presetGroups = presets
        .filter { '/' in it.label }
        .groupBy { it.label.substringBefore('/') }
        .map { (category, categoryPresets) ->
            ShaderPresetDialogGroup(
                key = category,
                title = shaderPresetCategoryTitle(category),
                options = categoryPresets
                    .sortedBy { it.label.lowercase() }
                    .map { it.absolutePath to it.label },
                stripsCategoryPrefix = true
            )
        }
        .sortedBy { it.title.lowercase() }

    val normalizedQuery = query.trim()
    return (listOf(generalGroup) + presetGroups).mapNotNull { group ->
        if (normalizedQuery.isEmpty() || group.title.contains(normalizedQuery, ignoreCase = true)) {
            group
        } else {
            group.copy(
                options = group.options.filter { (_, label) ->
                    label.contains(normalizedQuery, ignoreCase = true)
                }
            ).takeIf { it.options.isNotEmpty() }
        }
    }
}

internal fun shaderPresetCategoryTitle(category: String): String {
    return category
        .replace('-', ' ')
        .replace('_', ' ')
        .split(' ')
        .filter(String::isNotBlank)
        .joinToString(" ") { word ->
            when (word.lowercase()) {
                "crt", "gba", "gb", "lcd", "nes", "ntsc", "pal", "snes", "vhs" -> word.uppercase()
                else -> word.replaceFirstChar { it.titlecase() }
            }
        }
}

@Composable
private fun ShaderPresetCategoryList(
    groups: List<ShaderPresetDialogGroup>,
    selectedPath: String,
    listState: LazyListState,
    onOpenCategory: (String) -> Unit
) {
    FadingLazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .tvFocusGroup(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(start = 22.dp, end = 22.dp, bottom = 10.dp)
    ) {
        items(items = groups, key = ShaderPresetDialogGroup::key) { group ->
            ShaderPresetCategoryCard(
                group = group,
                selected = group.options.any { (path, _) -> path == selectedPath },
                onClick = { onOpenCategory(group.key) }
            )
        }
    }
}

@Composable
private fun ShaderPresetCategoryOptions(
    group: ShaderPresetDialogGroup,
    selectedPath: String,
    onCloseCategory: () -> Unit,
    onSelect: (String) -> Unit,
    removalSelection: Set<String>? = null,
    removablePaths: Set<String> = emptySet()
) {
    val listState = rememberLazyListState()
    LaunchedEffect(group.key, selectedPath) {
        val selectedIndex = group.options.indexOfFirst { (path, _) -> path == selectedPath }
        if (selectedIndex >= 0) listState.scrollToItem(selectedIndex)
    }
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ShaderPresetCategoryCard(
            group = group,
            selected = group.options.any { (path, _) -> path == selectedPath },
            expanded = true,
            onClick = onCloseCategory,
            modifier = Modifier.padding(horizontal = 22.dp)
        )
        FadingLazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .tvFocusGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(start = 22.dp, end = 22.dp, bottom = 10.dp)
        ) {
            items(
                items = group.options,
                key = { (path, _) -> path.ifEmpty { "shader-preset-none" } }
            ) { (path, label) ->
                ShaderPresetDialogOption(
                    label = if (group.stripsCategoryPrefix) label.substringAfter('/') else label,
                    selected = path == selectedPath,
                    managementChecked = removalSelection?.let { path in it },
                    enabled = removalSelection == null || path in removablePaths,
                    onClick = { onSelect(path) }
                )
            }
        }
    }
}

@Composable
private fun ShaderPresetCategoryCard(
    group: ShaderPresetDialogGroup,
    selected: Boolean,
    expanded: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = neonShape(18.dp)
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .tvGamepadFocusableCard(
                shape = shape,
                interactionSource = interactionSource,
                addFocusTarget = false
            ),
        shape = shape,
        interactionSource = interactionSource,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.34f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)
        },
        border = BorderStroke(
            1.dp,
            if (selected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.58f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
            }
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.FolderOpen,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = group.title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Surface(
                shape = neonShape(999.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f))
            ) {
                Text(
                    text = group.options.size.toString(),
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun ShaderPresetDialogOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    managementChecked: Boolean? = null,
    enabled: Boolean = true
) {
    val shape = neonShape(16.dp)
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .tvGamepadFocusableCard(
                shape = shape,
                interactionSource = interactionSource,
                addFocusTarget = false
            ),
        shape = shape,
        interactionSource = interactionSource,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)
        },
        border = BorderStroke(
            1.dp,
            if (selected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.62f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
            }
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (managementChecked != null) {
                Checkbox(checked = managementChecked, onCheckedChange = null, enabled = enabled)
            } else if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
internal fun ChoiceSection(
    title: String,
    options: List<Pair<Int, String>>,
    selectedValue: Int,
    onSelect: (Int) -> Unit,
    helpText: String? = null,
    onResetToDefault: (() -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val context = LocalContext.current
    val resetToast = stringResource(R.string.settings_reset_to_default_toast)
    NameAndChoices(8.dp, Modifier.settingsJumpAnchor(title, inset = 8.dp)) {
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .nameFocus(helpText)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = {},
                    onLongClick = onResetToDefault?.let {
                        {
                            it()
                            Toast.makeText(context, resetToast, Toast.LENGTH_SHORT).show()
                        }
                    }
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TitleWithHelp(
                text = title,
                helpText = helpText,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
        }
        FadingLazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .tvFocusGroup(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(options) { (value, label) ->
                val optionInteractionSource = remember { MutableInteractionSource() }
                FilterChip(
                    shape = neonChipShape(),
                    selected = selectedValue == value,
                    onClick = { onSelect(value) },
                    interactionSource = optionInteractionSource,
                    colors = premiumFilterChipColors(),
                    label = { Text(text = label) }
                )
            }
        }
    }
}

@Suppress("UNUSED_EXPRESSION")
@Composable
internal fun CoreOptionSettingsRows(
    options: List<EchDcCoreOptions.Option>,
    version: Int,
    onValueChange: (String, String) -> Unit
) {
    version
    options.forEach { option ->
        val current = NativeApp.getCoreOption(option.key) ?: option.defaultValue
        val title = stringResource(option.labelRes)
        val help = stringResource(option.descriptionRes).takeIf { it.isNotBlank() }
        if (option.isBooleanToggle) {
            ToggleItem(
                icon = Icons.Rounded.Tune,
                title = title,
                subtitle = "",
                checked = option.isEnabled(current),
                onCheckedChange = { enabled -> onValueChange(option.key, option.valueForEnabled(enabled)) },
                helpText = help,
                onResetToDefault = { onValueChange(option.key, option.defaultValue) }
            )
        } else {
            CoreStringChoiceSection(
                title = title,
                options = option.choices.map { choice -> choice.value to stringResource(choice.labelRes) },
                selectedValue = current,
                onSelect = { value -> onValueChange(option.key, value) },
                helpText = help,
                onResetToDefault = { onValueChange(option.key, option.defaultValue) }
            )
        }
    }
}

@Composable
internal fun CoreStringChoiceSection(
    title: String,
    options: List<Pair<String, String>>,
    selectedValue: String,
    onSelect: (String) -> Unit,
    helpText: String? = null,
    onResetToDefault: (() -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val context = LocalContext.current
    val tvUiEnabled = LocalTvUiEnvironment.current.enabled
    val titleFocusRequester = remember { FocusRequester() }
    val helpFocusRequester = remember { FocusRequester() }
    val resetToast = stringResource(R.string.settings_reset_to_default_toast)
    NameAndChoices(8.dp, Modifier.settingsJumpAnchor(title, inset = 8.dp)) {
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .nameFocus(helpText)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = {},
                    onLongClick = onResetToDefault?.let {
                        {
                            it()
                            Toast.makeText(context, resetToast, Toast.LENGTH_SHORT).show()
                        }
                    }
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TitleWithHelp(
                text = title,
                helpText = helpText,
                onResetToDefault = onResetToDefault,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
        }
        FadingLazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .tvFocusGroup(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(options) { (value, label) ->
                val optionInteractionSource = remember { MutableInteractionSource() }
                FilterChip(
                    shape = neonChipShape(),
                    selected = selectedValue == value,
                    onClick = { onSelect(value) },
                    interactionSource = optionInteractionSource,
                    colors = premiumFilterChipColors(),
                    label = { Text(text = label) }
                )
            }
        }
    }
}

@Composable
internal fun SettingsInlineNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

@Composable
internal fun gamepadPlayerLabel(padIndex: Int): String {
    return stringResource(
        if (padIndex == 0) R.string.settings_gamepad_player_1 else R.string.settings_gamepad_player_2
    )
}

@Composable
private fun GamepadAssignmentDialog(
    assignments: Map<Int, String>,
    ignoredDevices: Set<String>,
    onAssign: (Int, String?) -> Unit,
    onIgnore: (String, Boolean) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val gamepads by GamepadManager.availableGamepadsState.collectAsState()
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Gamepad,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text(stringResource(R.string.settings_gamepad_assignment_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_gamepad_assignment_desc),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (gamepads.isEmpty()) {
                    SettingsInlineNote(text = stringResource(R.string.settings_gamepad_assignment_empty))
                } else {
                    for (gamepad in gamepads) {
                        GamepadAssignmentRow(
                            gamepad = gamepad,
                            assignments = assignments,
                            ignoredDevices = ignoredDevices,
                            onAssign = onAssign,
                            onIgnore = onIgnore
                        )
                    }
                    SettingsInlineNote(text = stringResource(R.string.settings_gamepad_assignment_note))
                }
            }
        },
        confirmButton = {
            if (gamepads.isNotEmpty() || assignments.isNotEmpty() || ignoredDevices.isNotEmpty()) {
                TextButton(onClick = onReset) {
                    Text(stringResource(R.string.settings_gamepad_assignment_reset))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close))
            }
        }
    )
}

@Composable
private fun GamepadAssignmentRow(
    gamepad: GamepadManager.AvailableGamepad,
    assignments: Map<Int, String>,
    ignoredDevices: Set<String>,
    onAssign: (Int, String?) -> Unit,
    onIgnore: (String, Boolean) -> Unit
) {
    val assignedPadIndex = assignments.entries.firstOrNull { it.value == gamepad.key }?.key
    val ignored = gamepad.key in ignoredDevices
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = neonShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.padding(start = 14.dp, top = 12.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Gamepad,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = gamepad.name,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(
                            if (gamepad.isExternal) {
                                R.string.settings_gamepad_assignment_external
                            } else {
                                R.string.settings_gamepad_assignment_built_in
                            }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            FadingLazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 12.dp),
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    GamepadAssignmentChip(
                        label = stringResource(R.string.settings_gamepad_assignment_auto),
                        selected = assignedPadIndex == null && !ignored,
                        onClick = {
                            assignedPadIndex?.let { onAssign(it, null) }
                            if (ignored) onIgnore(gamepad.key, false)
                        }
                    )
                }
                items(listOf(0, 1)) { padIndex ->
                    GamepadAssignmentChip(
                        label = gamepadPlayerLabel(padIndex),
                        selected = assignedPadIndex == padIndex && !ignored,
                        onClick = {
                            if (ignored) onIgnore(gamepad.key, false)
                            onAssign(padIndex, gamepad.key)
                        }
                    )
                }
                item {
                    GamepadAssignmentChip(
                        label = stringResource(R.string.settings_gamepad_assignment_off),
                        selected = ignored,
                        onClick = {
                            assignedPadIndex?.let { onAssign(it, null) }
                            onIgnore(gamepad.key, true)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun GamepadAssignmentChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    FilterChip(
        shape = neonChipShape(),
        selected = selected,
        onClick = onClick,
        interactionSource = interactionSource,
        colors = premiumFilterChipColors(),
        label = { Text(label) }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LanguageSettingsScreen(
    onBackClick: () -> Unit,
    viewModel: SettingsViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val topInset = appScreenTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val horizontalSystemBarPadding = navigationBarsHorizontalPaddingValues()
    val options = rememberLanguageOptions()
    // A TV starts at the chosen language.
    val chosenFocus = remember { FocusRequester() }
    TvPageStart(loading = !uiState.isLoaded) { chosenFocus.requestFocus() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontalSystemBarPadding)
            .fadingVerticalScroll(rememberScrollState())
    ) {
        ScreenTopBar(
            title = stringResource(R.string.settings_language),
            subtitle = stringResource(R.string.settings_language_screen_subtitle),
            onBackClick = onBackClick,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScreenHorizontalPadding, vertical = 0.dp)
                .padding(top = topInset, bottom = 10.dp),
            backContentColor = MaterialTheme.colorScheme.onSurface
        )

        Column(
            modifier = Modifier
                .padding(horizontal = ScreenHorizontalPadding, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            options.forEach { option ->
                LanguageOptionCard(
                    badgeText = option.badge,
                    title = stringResource(option.titleRes),
                    subtitle = option.subtitleRes?.let { stringResource(it) },
                    selected = uiState.languageTag == option.tag,
                    onClick = { viewModel.setLanguage(option.tag) },
                    modifier = if (uiState.languageTag == option.tag) Modifier.focusRequester(chosenFocus) else Modifier
                )
            }
            Spacer(modifier = Modifier.height(18.dp))
        }

        Spacer(modifier = Modifier.height(bottomInset))
    }
}

@Composable
private fun LanguageOptionCard(
    badgeText: String,
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = neonShape(20.dp)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .gamepadFocusableCard(
                shape = shape,
                interactionSource = interactionSource,
                addFocusTarget = false
            ),
        shape = shape,
        color = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        },
        interactionSource = interactionSource,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(neonShape(14.dp))
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                    subtitle?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(neonShape(999.dp))
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }
    }
}

private data class LanguageUiOption(
    val tag: String?,
    val badge: String,
    @param:StringRes val titleRes: Int,
    @param:StringRes val subtitleRes: Int? = null
)

@Composable
private fun rememberLanguageOptions(): List<LanguageUiOption> {
    return remember {
        listOf(
            LanguageUiOption(null, "SYS", R.string.settings_language_system, R.string.settings_language_system_subtitle),
            LanguageUiOption("en", "EN", R.string.settings_language_english, R.string.settings_language_native_english),
            LanguageUiOption("uk", "UA", R.string.settings_language_ukrainian, R.string.settings_language_native_ukrainian),
            LanguageUiOption("ru", "RU", R.string.settings_language_russian, R.string.settings_language_native_russian),
            LanguageUiOption("es", "ES", R.string.settings_language_spanish, R.string.settings_language_native_spanish),
            LanguageUiOption("fr", "FR", R.string.settings_language_french, R.string.settings_language_native_french),
            LanguageUiOption("de", "DE", R.string.settings_language_german, R.string.settings_language_native_german),
            LanguageUiOption("pt", "PT", R.string.settings_language_portuguese, R.string.settings_language_native_portuguese),
            LanguageUiOption("it", "IT", R.string.settings_language_italian, R.string.settings_language_native_italian),
            LanguageUiOption("id", "ID", R.string.settings_language_indonesian, R.string.settings_language_native_indonesian),
            LanguageUiOption("hi", "HI", R.string.settings_language_hindi, R.string.settings_language_native_hindi),
            LanguageUiOption("zh", "繁", R.string.settings_language_traditional_chinese, R.string.settings_language_native_traditional_chinese),
            LanguageUiOption("ar", "AR", R.string.settings_language_arabic, R.string.settings_language_native_arabic),
            LanguageUiOption("fa", "FA", R.string.settings_language_persian, R.string.settings_language_native_persian),
            LanguageUiOption("ja", "JA", R.string.settings_language_japanese, R.string.settings_language_native_japanese),
            LanguageUiOption("ko", "KO", R.string.settings_language_korean, R.string.settings_language_native_korean),
            LanguageUiOption("tr", "TR", R.string.settings_language_turkish, R.string.settings_language_native_turkish),
            LanguageUiOption("pl", "PL", R.string.settings_language_polish, R.string.settings_language_native_polish),
            LanguageUiOption("cs", "CS", R.string.settings_language_czech, R.string.settings_language_native_czech)
        )
    }
}

