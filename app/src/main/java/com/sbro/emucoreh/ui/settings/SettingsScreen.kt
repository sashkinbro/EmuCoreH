package com.sbro.emucoreh.ui.settings

import com.sbro.emucoreh.ui.common.dialogCutoutPadding
import com.sbro.emucoreh.ui.common.showNoDocumentPickerMessage
import com.sbro.emucoreh.ui.common.safeLaunch
import com.sbro.emucoreh.ui.common.FadingLazyRow
import com.sbro.emucoreh.ui.emulation.SecondaryDisplaySettingsRows
import com.sbro.emucoreh.ui.emulation.rememberSecondaryDisplay
import androidx.compose.material.icons.rounded.OndemandVideo
import android.view.Display
import com.sbro.emucoreh.ui.common.SyncedSlider
import com.sbro.emucoreh.ui.theme.style.HeaderSurface
import androidx.compose.ui.platform.LocalConfiguration
import com.sbro.emucoreh.data.theme.ThemePackageRepository
import com.sbro.emucoreh.data.theme.InstalledThemePackage
import com.sbro.emucoreh.ui.theme.LocalThemeExtras
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SaveAs
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SettingsSuggest
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StayPrimaryPortrait
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Checkbox
import com.sbro.emucoreh.ui.store.StoreEntryButton
import com.sbro.emucoreh.ui.theme.style.Button
import androidx.compose.material3.CircularProgressIndicator
import com.sbro.emucoreh.ui.theme.style.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import com.sbro.emucoreh.ui.theme.style.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.sbro.emucoreh.ui.theme.style.OutlinedButton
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sbro.emucoreh.R
import com.sbro.emucoreh.core.AndroidGyroscopeInput
import com.sbro.emucoreh.core.AudioDefaults
import com.sbro.emucoreh.core.DocumentPathResolver
import com.sbro.emucoreh.core.EmulatorBridge
import com.sbro.emucoreh.core.UiSoundManager
import com.sbro.emucoreh.core.EmulatorStorage
import com.sbro.emucoreh.core.GamepadManager
import com.sbro.emucoreh.core.NativeApp
import com.sbro.emucoreh.core.supportsInternalResolution
import com.sbro.emucoreh.core.normalizeUpscaleForPlatform
import com.sbro.emucoreh.core.buildUpscaleOptions
import com.sbro.emucoreh.core.upscaleKeyToMultiplier
import com.sbro.emucoreh.core.upscaleMultiplierKey
import com.sbro.emucoreh.core.FlycastCoreOptions
import com.sbro.emucoreh.core.EmulationPlatform
import com.sbro.emucoreh.core.LocalTvUiEnvironment
import com.sbro.emucoreh.core.RendererDefaults
import com.sbro.emucoreh.core.TvInterfaceMode
import com.sbro.emucoreh.core.TvUiPolicy
import com.sbro.emucoreh.data.AppFontChoice
import com.sbro.emucoreh.data.AppPreferences
import com.sbro.emucoreh.data.UiSoundKind
import com.sbro.emucoreh.data.UiSoundPresets
import com.sbro.emucoreh.data.UiSoundSettings
import com.sbro.emucoreh.data.AppPreferences.Companion.FPS_OVERLAY_MODE_DETAILED
import com.sbro.emucoreh.data.AppPreferences.Companion.FPS_OVERLAY_MODE_SIMPLE
import com.sbro.emucoreh.data.CheatRepository
import com.sbro.emucoreh.data.CustomThemeConfig
import com.sbro.emucoreh.data.CustomThemeLibrary
import com.sbro.emucoreh.data.CustomTouchControlLibrary
import com.sbro.emucoreh.data.DisplayCrop
import com.sbro.emucoreh.data.DrawerItemId
import com.sbro.emucoreh.data.DrawerVisualStyle
import com.sbro.emucoreh.data.EmulationSideArtwork
import com.sbro.emucoreh.data.EmulationSideArtworkRepository
import com.sbro.emucoreh.data.GameMenuLayoutStyle
import com.sbro.emucoreh.data.GameMenuSectionId
import com.sbro.emucoreh.data.GameMenuTabId
import com.sbro.emucoreh.core.ProPurchaseTier
import com.sbro.emucoreh.core.availableProSupportOffers
import com.sbro.emucoreh.data.HomeBackgroundPreset
import com.sbro.emucoreh.data.HomeBackgroundRepository
import com.sbro.emucoreh.data.HomeBackgroundType
import com.sbro.emucoreh.data.OverlayLayoutSnapshot
import com.sbro.emucoreh.data.PerGameSettingsRepository
import com.sbro.emucoreh.data.PerformanceOverlayMetrics
import com.sbro.emucoreh.data.RetroArchShaderPreset
import com.sbro.emucoreh.data.SettingsBackupRepository
import com.sbro.emucoreh.data.SettingsSnapshot
import com.sbro.emucoreh.data.ShaderPackInstallProgress
import com.sbro.emucoreh.data.ShaderPackInstallStage
import com.sbro.emucoreh.data.TouchControlPressEffect
import com.sbro.emucoreh.data.TouchControlVisualStyle
import com.sbro.emucoreh.ui.common.EmulationSideArtworkOverlay
import com.sbro.emucoreh.ui.common.EmulationSideArtworkThumbnail
import com.sbro.emucoreh.ui.common.EmulatorDataLocationDialog
import com.sbro.emucoreh.ui.common.GameCoverAspectRatio
import com.sbro.emucoreh.ui.common.NavigationBackButton
import com.sbro.emucoreh.ui.common.NaomiArcadeGuideContent
import com.sbro.emucoreh.ui.common.ProvideGamepadShoulderActions
import com.sbro.emucoreh.ui.common.ProSupportOptionsDialog
import com.sbro.emucoreh.ui.common.RequestFocusOnResume
import com.sbro.emucoreh.ui.common.ScreenTopBar
import com.sbro.emucoreh.ui.common.ScrollableFilterTabRow
import com.sbro.emucoreh.ui.common.SettingHelpButton
import com.sbro.emucoreh.ui.common.StickyTabHeader
import com.sbro.emucoreh.ui.common.rememberStickyTabHeaderPinned
import com.sbro.emucoreh.ui.common.stickyTabTopInset
import com.sbro.emucoreh.ui.common.SettingsStyledDialog
import com.sbro.emucoreh.ui.common.TvStoragePickerHost
import com.sbro.emucoreh.ui.common.TvStorageRequest
import com.sbro.emucoreh.ui.common.VectorAnalogStick
import com.sbro.emucoreh.ui.common.VectorOverlayButton
import com.sbro.emucoreh.ui.common.appScreenTopPadding
import com.sbro.emucoreh.ui.common.calculateSideArtworkPreviewLayout
import com.sbro.emucoreh.ui.common.gamepadActionLabel
import com.sbro.emucoreh.ui.common.gamepadFocusableCard
import com.sbro.emucoreh.ui.common.orderedForArcadeDisplay
import com.sbro.emucoreh.ui.common.premiumFilterChipColors
import com.sbro.emucoreh.ui.common.navigationBarsHorizontalPaddingValues
import com.sbro.emucoreh.ui.common.rememberDebouncedClick
import com.sbro.emucoreh.ui.common.skipGamepadTextFieldFocus
import com.sbro.emucoreh.ui.common.tvFocusGroup
import com.sbro.emucoreh.ui.common.tvGamepadFocusableCard
import com.sbro.emucoreh.ui.customization.HomeBackgroundMedia
import com.sbro.emucoreh.ui.home.calculateHomeGridColumnCount
import com.sbro.emucoreh.ui.profile.CloudProfilesDialog
import com.sbro.emucoreh.ui.common.ProPromoCard
import com.sbro.emucoreh.ui.common.ProPromoVariant
import com.sbro.emucoreh.ui.theme.ScreenHorizontalPadding
import com.sbro.emucoreh.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import com.sbro.emucoreh.ui.common.AppAlertDialog as AlertDialog
import com.sbro.emucoreh.ui.theme.neon.LocalNeonTheme
import com.sbro.emucoreh.ui.theme.neon.neonAccentColor
import com.sbro.emucoreh.ui.theme.neon.neonChipShape
import com.sbro.emucoreh.ui.theme.neon.neonCornerAccent
import com.sbro.emucoreh.ui.theme.neon.neonShape
import com.sbro.emucoreh.ui.theme.neon.neonShapeCorners

private enum class SettingsTab {
    General, Graphics, DualScreen, Controls, Emulation, Network, Audio, Library, Customization, GameMenu, Updates, Pro, Arcade, About
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    initialTab: String = "general",
    onBackClick: (() -> Unit)? = null,
    onOpenLanguageScreen: (() -> Unit)? = null,
    onOpenMemoryCardManager: (() -> Unit)? = null,
    onOpenControlsLayoutEditor: ((EmulationPlatform) -> Unit)? = null,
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
    var selectedTab by rememberSaveable(initialTab) { mutableStateOf(initialTab.toSettingsTab()) }
    val pendingGamepadActionId = remember { mutableStateOf<String?>(null) }
    var pendingGamepadPadIndex by rememberSaveable { mutableIntStateOf(0) }
    // 0 = Dreamcast (console), 1 = arcade. Only selects which mapping the
    // editor shows; the running game picks its profile automatically.
    var selectedGamepadProfile by rememberSaveable { mutableIntStateOf(0) }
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
    var searchEnabled by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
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
    if (!uiState.isLoaded) {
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
    val settingsTabs = remember(selectedPlatform, secondaryDisplay != null) {
        SettingsTab.entries.filter {
            if (it == SettingsTab.DualScreen) secondaryDisplay != null
            else selectedPlatform.coreId == 0 || segaSettingsTabAvailable(it.name)
        }
    }
    LaunchedEffect(settingsTabs) {
        if (selectedTab !in settingsTabs) selectedTab = SettingsTab.Emulation
    }
    fun selectRelativeTab(offset: Int) {
        val currentIndex = settingsTabs.indexOf(selectedTab).coerceAtLeast(0)
        selectedTab = settingsTabs[(currentIndex + offset + settingsTabs.size) % settingsTabs.size]
        searchEnabled = false
        searchQuery = ""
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

    LaunchedEffect(selectedTab, shouldRequestGamepadFocus) {
        if (shouldRequestGamepadFocus) {
            selectedTabFocusRequester.requestFocus()
        }
    }
    RequestFocusOnResume(
        focusRequester = selectedTabFocusRequester,
        enabled = shouldRequestGamepadFocus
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
        enabled = !searchEnabled,
        onPrevious = { selectRelativeTab(-1) },
        onNext = { selectRelativeTab(1) }
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontalSystemBarPadding)
    ) {
        LazyColumn(
            state = settingsListState,
            modifier = Modifier
                .fillMaxSize()
                .padding(top = stickyTabInset)
        ) {
            item(key = "settings-top-bar") {
            SettingsCompactTopBar(
                title = stringResource(R.string.settings_title),
                subtitle = if (searchEnabled) stringResource(R.string.settings_search_subtitle) else selectedTab.label(),
                topInset = (topInset - stickyTabInset).coerceAtLeast(0.dp),
                onBackClick = onBackClick,
                menuExpanded = showTopBarMenu,
                onMenuExpandedChange = { showTopBarMenu = it },
                onResetAllSettingsClick = {
                    showTopBarMenu = false
                    showResetAllSettingsDialog.value = true
                },
                searchEnabled = searchEnabled,
                searchQuery = searchQuery,
                onSearchEnabledChange = {
                    searchEnabled = it
                    if (!it) searchQuery = ""
                },
                onSearchQueryChange = { searchQuery = it }
            )
            }

            stickyHeader(key = "settings-tabs") {
                StickyTabHeader(
                    showDivider = settingsTabsPinned
                ) {
                    Column {
                    PlatformSelector(selectedPlatform) { selectedPlatformName = it.name; searchQuery = "" }
                    SettingsTabRow(
                        tabs = settingsTabs,
                        selectedTab = selectedTab,
                        onSelected = { tab ->
                            if (selectedTab == tab) return@SettingsTabRow
                            selectedTab = tab
                        },
                        selectedTabFocusRequester = selectedTabFocusRequester
                    )
                    }
                }
            }

            item(key = "settings-content") {
                Column(modifier = Modifier.fillMaxWidth()) {
            SettingsContent(
    uiState = uiState,
    selectedTab = selectedTab,
    secondaryDisplay = secondaryDisplay,
    platform = selectedPlatform,
    context = context,
    launchGamePicker = launchGamePicker,
    launchBiosPicker = launchBiosPicker,
    onOpenNaomiGuide = { showNaomiArcadeGuide = true },
    openEmulatorDataLocationDialog = openEmulatorDataLocationDialog,
                launchHomeBackgroundPicker = {
                    homeBackgroundPicker.safeLaunch(arrayOf("image/*", "video/*")) { context.showNoDocumentPickerMessage() }
                },
                launchSideArtworkPicker = {
                    sideArtworkPicker.safeLaunch(arrayOf("image/*")) { context.showNoDocumentPickerMessage() }
                },
                launchCustomSoundPicker = { kind ->
                    pendingSoundKindId = kind.id
                    customSoundPicker.safeLaunch(arrayOf("audio/*", "application/ogg")) { context.showNoDocumentPickerMessage() }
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
                openLanguageSheet = openLanguageSheet,
                onRequestGamepadBinding = { padIndex, actionId ->
                    pendingGamepadPadIndex = padIndex
                    pendingGamepadActionId.value = actionId
                },
                selectedGamepadProfile = selectedGamepadProfile,
                onGamepadProfileChange = { selectedGamepadProfile = it },
                onOpenGamepadAssignment = { showGamepadAssignmentDialog = true },
                searchQuery = searchQuery,
                onOpenProTab = { selectedTab = SettingsTab.Pro },
                onSearchResultSelected = { tab ->
                    selectedTab = tab
                    searchEnabled = false
                    searchQuery = ""
                },
                onOpenMemoryCardManager = onOpenMemoryCardManager,
                onOpenControlsLayoutEditor = onOpenControlsLayoutEditor,
                onOpenThemeManager = onOpenThemeManager,
                onOpenTouchControlCreator = onOpenTouchControlCreator,
                onOpenGpuDriverManager = onOpenGpuDriverManager,
                gpuDriverSupported = gpuDriverSupported,
                viewModel = viewModel,
                topInset = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(bottomInset))
                }
            }
        }
        LaunchedEffect(selectedTab) {
            settingsListState.scrollToItem(0)
            // A shader pack can be downloaded from the in-game Shaders tab;
            // re-read presets when the Graphics tab opens so both stay in sync.
            if (selectedTab == SettingsTab.Graphics) {
                viewModel.refreshShaderPresets()
            }
        }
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
    onSearchQueryChange: (String) -> Unit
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
                            .skipGamepadTextFieldFocus(),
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
            Box {
                IconButton(onClick = { onMenuExpandedChange(true) }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.settings_more_options),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(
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

@Composable
private fun SettingsContent(
    uiState: SettingsUiState,
    selectedTab: SettingsTab,
    secondaryDisplay: Display?,
    platform: EmulationPlatform,
    searchQuery: String,
    context: android.content.Context,
    launchGamePicker: () -> Unit,
    launchBiosPicker: () -> Unit,
    onOpenNaomiGuide: () -> Unit,
    openEmulatorDataLocationDialog: () -> Unit,
    launchHomeBackgroundPicker: () -> Unit,
    launchSideArtworkPicker: () -> Unit,
    launchCustomFontPicker: () -> Unit,
    launchCustomSoundPicker: (UiSoundKind) -> Unit,
    launchShaderPackPicker: () -> Unit,
    onClearCoverCache: () -> Unit,
    onResetCustomCovers: () -> Unit,
    launchSettingsBackupExport: () -> Unit,
    launchSettingsBackupImport: () -> Unit,
    launchCloudBackup: () -> Unit,
    openLanguageSheet: () -> Unit,
    onRequestGamepadBinding: (Int, String) -> Unit,
    selectedGamepadProfile: Int,
    onGamepadProfileChange: (Int) -> Unit,
    onOpenGamepadAssignment: () -> Unit,
    onSearchResultSelected: (SettingsTab) -> Unit,
    viewModel: SettingsViewModel,
    topInset: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    onOpenMemoryCardManager: (() -> Unit)? = null,
    onOpenControlsLayoutEditor: ((EmulationPlatform) -> Unit)? = null,
    onOpenThemeManager: (() -> Unit)? = null,
    onOpenTouchControlCreator: (() -> Unit)? = null,
    onOpenGpuDriverManager: (() -> Unit)? = null,
    gpuDriverSupported: Boolean = false,
    onOpenProTab: () -> Unit = {}
) {
    val gamepadActions = remember { GamepadManager.mappableButtonActions() }
    val gamepadDeviceAssignments by GamepadManager.gamepadDeviceAssignmentsState.collectAsState()
    val ignoredGamepadDevices by GamepadManager.ignoredGamepadDevicesState.collectAsState()
    val defaults = remember { SettingsSnapshot() }
    val overlayDefaults = remember { OverlayLayoutSnapshot() }
    val settingsPreferences = remember(context) { AppPreferences(context) }
    val touchscreenLeftStick by settingsPreferences.touchscreenLeftStick.collectAsState(
        initial = AppPreferences.DEFAULT_TOUCHSCREEN_LEFT_STICK
    )
    val touchscreenLeftStickSensitivity by settingsPreferences.touchscreenLeftStickSensitivity.collectAsState(
        initial = AppPreferences.DEFAULT_TOUCHSCREEN_LEFT_STICK_SENSITIVITY
    )
    val searchEntries = rememberSettingsSearchEntries(secondaryDisplay != null)
    val orientationLock by viewModel.orientationLock.collectAsState()
    val emulationAllowsBothOrientations by viewModel.emulationAllowsBothOrientations.collectAsState()
    val notSetLabel = stringResource(R.string.settings_not_set)
    var selectedGamepadPadIndex by rememberSaveable { mutableIntStateOf(0) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = topInset + 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (platform.isModel3 && searchQuery.isBlank() &&
                selectedTab == SettingsTab.Emulation) {
                Model3SettingsInfo(
                    showNativeVideo = false,
                    showCabinetSetup = selectedTab == SettingsTab.Emulation
                )
            }
            if (searchQuery.isNotBlank()) {
                SettingsSearchResults(
                    query = searchQuery,
                    entries = searchEntries.filter { entry ->
                        settingsSearchEntryAvailable(platform, entry.tab.name, entry.titleRes)
                    },
                    onOpen = onSearchResultSelected
                )
            } else when (selectedTab) {
                SettingsTab.General -> {
                    SettingsSection(title = stringResource(R.string.settings_general_tab)) {
                        SettingsItem(
                            icon = Icons.Rounded.Language,
                            label = stringResource(R.string.settings_language),
                            value = languageLabel(uiState.languageTag),
                            onClick = openLanguageSheet,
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
                        ChoiceSection(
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
                            onClick = { onOpenThemeManager?.invoke() },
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
                        ToggleItem(
                            icon = Icons.Rounded.ScreenRotation,
                            title = stringResource(R.string.settings_emulation_both_orientations),
                            subtitle = stringResource(R.string.settings_emulation_both_orientations_desc),
                            checked = emulationAllowsBothOrientations,
                            onCheckedChange = viewModel::setEmulationAllowsBothOrientations,
                            helpText = stringResource(R.string.settings_help_emulation_both_orientations),
                            onResetToDefault = { viewModel.setEmulationAllowsBothOrientations(false) }
                        )
                        ToggleItem(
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
                        ToggleItem(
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

                SettingsTab.Customization -> {
                    ProPromoCard(
                        variant = ProPromoVariant.THEMES,
                        modifier = Modifier.padding(horizontal = ScreenHorizontalPadding),
                        onLearnMore = onOpenProTab
                    )
                    CustomizationSettingsTab(
                        uiState = uiState,
                        platform = platform,
                        onPickBackground = launchHomeBackgroundPicker,
                        onPickSideArtwork = launchSideArtworkPicker,
                        onPickCustomFont = launchCustomFontPicker,
                        onPickCustomSound = launchCustomSoundPicker,
                        onOpenTouchControlCreator = onOpenTouchControlCreator,
                        viewModel = viewModel
                    )
                }

                SettingsTab.GameMenu -> {
                    GameMenuSettingsTab(uiState = uiState, platform = platform, viewModel = viewModel)
                }

                SettingsTab.Audio -> {
                    if (platform.isSega) SegaCoreOptionRows(platform, category = "audio")
                    SettingsSection(title = stringResource(R.string.settings_audio_control)) {
                        ToggleItem(
                            icon = Icons.AutoMirrored.Rounded.VolumeOff,
                            title = stringResource(R.string.settings_audio_mute),
                            subtitle = stringResource(R.string.settings_audio_mute_desc),
                            checked = uiState.audioMuted,
                            onCheckedChange = viewModel::setAudioMuted,
                            helpText = stringResource(R.string.settings_help_audio_mute),
                            onResetToDefault = { viewModel.setAudioMuted(defaults.audioMuted) }
                        )
                        SliderItem(
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            title = stringResource(R.string.settings_audio_volume),
                            subtitle = "${uiState.audioVolume}%",
                            value = uiState.audioVolume.toFloat(),
                            range = AudioDefaults.VOLUME_MIN.toFloat()..AudioDefaults.VOLUME_MAX.toFloat(),
                            steps = 0,
                            onValueChange = { viewModel.setAudioVolume(it.roundToInt()) },
                            valueLabel = { "${it.roundToInt()}%" },
                            helpText = stringResource(R.string.settings_help_audio_volume),
                            onResetToDefault = { viewModel.setAudioVolume(defaults.audioVolume) }
                        )
                    }

                    SettingsSection(title = stringResource(R.string.settings_audio_output)) {
                        SliderItem(
                            icon = Icons.Rounded.GraphicEq,
                            title = stringResource(R.string.settings_audio_output_latency),
                            subtitle = "${uiState.audioOutputLatencyMs} ms",
                            value = uiState.audioOutputLatencyMs.toFloat(),
                            range = AudioDefaults.OUTPUT_LATENCY_MS_MIN.toFloat()..
                                AudioDefaults.OUTPUT_LATENCY_MS_MAX.toFloat(),
                            steps = 0,
                            onValueChange = { viewModel.setAudioOutputLatencyMs(it.roundToInt()) },
                            valueLabel = { "${it.roundToInt()} ms" },
                            helpText = stringResource(R.string.settings_help_audio_output_latency),
                            onResetToDefault = {
                                viewModel.setAudioOutputLatencyMs(defaults.audioOutputLatencyMs)
                            }
                        )
                        ToggleItem(
                            icon = Icons.Rounded.Speed,
                            title = stringResource(R.string.settings_audio_minimal_latency),
                            subtitle = stringResource(R.string.settings_audio_minimal_latency_desc),
                            checked = uiState.audioMinimalOutputLatency,
                            onCheckedChange = viewModel::setAudioMinimalOutputLatency,
                            helpText = stringResource(R.string.settings_help_audio_minimal_latency),
                            onResetToDefault = {
                                viewModel.setAudioMinimalOutputLatency(defaults.audioMinimalOutputLatency)
                            }
                        )
                    }

                }

                SettingsTab.Controls -> {
                    ProPromoCard(
                        variant = ProPromoVariant.CONTROLS,
                        modifier = Modifier.padding(horizontal = ScreenHorizontalPadding),
                        onLearnMore = onOpenProTab
                    )
                    SettingsSection(title = stringResource(R.string.settings_touch_controls)) {
                        ActionItem(
                            icon = Icons.Rounded.Tune,
                            title = stringResource(R.string.settings_edit_global_controls),
                            subtitle = stringResource(R.string.settings_edit_global_controls_desc),
                            actionIcon = Icons.Rounded.Gamepad,
                            actionLabel = stringResource(R.string.settings_edit_controls_action),
                            onClick = { onOpenControlsLayoutEditor?.invoke(platform) },
                            enabled = onOpenControlsLayoutEditor != null
                        )
                        SliderItem(
                            icon = Icons.Rounded.TouchApp,
                            title = stringResource(R.string.settings_overlay_scale),
                            subtitle = "${uiState.overlayScale}%",
                            value = uiState.overlayScale.toFloat(),
                            range = 50f..150f,
                            steps = 9,
                            onValueChange = { viewModel.setOverlayScale(it.toInt()) },
                            helpText = stringResource(R.string.settings_help_overlay_scale),
                            onResetToDefault = { viewModel.setOverlayScale(overlayDefaults.overlayScale) }
                        )
                        SliderItem(
                            icon = Icons.Rounded.Visibility,
                            title = stringResource(R.string.settings_overlay_opacity),
                            subtitle = "${uiState.overlayOpacity}%",
                            value = uiState.overlayOpacity.toFloat(),
                            range = AppPreferences.OVERLAY_OPACITY_MIN.toFloat()..
                                AppPreferences.OVERLAY_OPACITY_MAX.toFloat(),
                            steps = AppPreferences.OVERLAY_OPACITY_MAX -
                                AppPreferences.OVERLAY_OPACITY_MIN - 1,
                            onValueChange = { viewModel.setOverlayOpacity(it.toInt()) },
                            helpText = stringResource(R.string.settings_help_overlay_opacity),
                            onResetToDefault = { viewModel.setOverlayOpacity(overlayDefaults.overlayOpacity) }
                        )
                        if ((!platform.isSega && !platform.isSaturn)) {
                        ToggleItem(
                            icon = Icons.Rounded.TouchApp,
                            title = stringResource(R.string.settings_touchscreen_left_stick),
                            subtitle = stringResource(R.string.settings_touchscreen_left_stick_desc),
                            checked = touchscreenLeftStick,
                            onCheckedChange = viewModel::setTouchscreenLeftStick,
                            helpText = stringResource(R.string.settings_help_touchscreen_left_stick),
                            onResetToDefault = {
                                viewModel.setTouchscreenLeftStick(
                                    AppPreferences.DEFAULT_TOUCHSCREEN_LEFT_STICK
                                )
                            }
                        )
                        }
                        if (platform.supportsAnalogControlSettings() && touchscreenLeftStick) {
                            SliderItem(
                                icon = Icons.Rounded.TouchApp,
                                title = stringResource(R.string.settings_touchscreen_left_stick_sensitivity),
                                subtitle = "${touchscreenLeftStickSensitivity}%",
                                value = touchscreenLeftStickSensitivity.toFloat(),
                                range = AppPreferences.TOUCHSCREEN_RIGHT_STICK_SENSITIVITY_MIN.toFloat()..
                                    AppPreferences.TOUCHSCREEN_RIGHT_STICK_SENSITIVITY_MAX.toFloat(),
                                steps = AppPreferences.TOUCHSCREEN_RIGHT_STICK_SENSITIVITY_MAX -
                                    AppPreferences.TOUCHSCREEN_RIGHT_STICK_SENSITIVITY_MIN - 1,
                                onValueChange = {
                                    viewModel.setTouchscreenLeftStickSensitivity(it.roundToInt())
                                },
                                helpText = stringResource(
                                    R.string.settings_help_touchscreen_left_stick_sensitivity
                                ),
                                onResetToDefault = {
                                    viewModel.setTouchscreenLeftStickSensitivity(
                                        AppPreferences.DEFAULT_TOUCHSCREEN_LEFT_STICK_SENSITIVITY
                                    )
                                }
                            )
                        }
                        if ((!platform.isSega && !platform.isSaturn)) {
                        ToggleItem(
                            icon = Icons.Rounded.TouchApp,
                            title = stringResource(R.string.settings_touchscreen_right_stick),
                            subtitle = stringResource(R.string.settings_touchscreen_right_stick_desc),
                            checked = uiState.touchscreenRightStick,
                            onCheckedChange = viewModel::setTouchscreenRightStick,
                            helpText = stringResource(R.string.settings_help_touchscreen_right_stick),
                            onResetToDefault = {
                                viewModel.setTouchscreenRightStick(
                                    AppPreferences.DEFAULT_TOUCHSCREEN_RIGHT_STICK
                                )
                            }
                        )
                        }
                        if (platform.supportsAnalogControlSettings() && uiState.touchscreenRightStick) {
                            SliderItem(
                                icon = Icons.Rounded.TouchApp,
                                title = stringResource(R.string.settings_touchscreen_right_stick_sensitivity),
                                subtitle = "${uiState.touchscreenRightStickSensitivity}%",
                                value = uiState.touchscreenRightStickSensitivity.toFloat(),
                                range = AppPreferences.TOUCHSCREEN_RIGHT_STICK_SENSITIVITY_MIN.toFloat()..
                                    AppPreferences.TOUCHSCREEN_RIGHT_STICK_SENSITIVITY_MAX.toFloat(),
                                steps = AppPreferences.TOUCHSCREEN_RIGHT_STICK_SENSITIVITY_MAX -
                                    AppPreferences.TOUCHSCREEN_RIGHT_STICK_SENSITIVITY_MIN - 1,
                                onValueChange = {
                                    viewModel.setTouchscreenRightStickSensitivity(it.roundToInt())
                                },
                                helpText = stringResource(
                                    R.string.settings_help_touchscreen_right_stick_sensitivity
                                ),
                                onResetToDefault = {
                                    viewModel.setTouchscreenRightStickSensitivity(
                                        AppPreferences.DEFAULT_TOUCHSCREEN_RIGHT_STICK_SENSITIVITY
                                    )
                                }
                            )
                        }
                        if (platform.coreId == 0) {
                        ToggleItem(
                            icon = Icons.Rounded.TouchApp,
                            title = stringResource(R.string.settings_racing_mode),
                            subtitle = stringResource(R.string.settings_racing_mode_desc),
                            checked = uiState.racingMode,
                            onCheckedChange = viewModel::setRacingMode,
                            helpText = stringResource(R.string.settings_help_racing_mode),
                            onResetToDefault = { viewModel.setRacingMode(defaults.racingMode) }
                        )
                        }
                        StickyButtonsSelector(
                            platform = platform,
                            selected = uiState.stickyButtons,
                            onSelectionChange = viewModel::setStickyButtons,
                            helpText = stringResource(R.string.settings_help_sticky_buttons),
                            onResetToDefault = { viewModel.setStickyButtons(defaults.stickyButtons) }
                        )
                        ToggleItem(
                            icon = Icons.Rounded.Vibration,
                            title = stringResource(R.string.settings_touch_haptics),
                            subtitle = stringResource(R.string.settings_touch_haptics_desc),
                            checked = uiState.touchHaptics,
                            onCheckedChange = viewModel::setTouchHaptics,
                            helpText = stringResource(R.string.settings_help_touch_haptics),
                            onResetToDefault = { viewModel.setTouchHaptics(defaults.touchHaptics) }
                        )
                        // Preset, strength and test only matter while touch haptics are on.
                        if (uiState.touchHaptics) {
                            ChoiceSection(
                                title = stringResource(R.string.settings_touch_haptics_preset),
                                options = touchHapticsPresetOptions(),
                                selectedValue = uiState.touchHapticsPreset,
                                onSelect = viewModel::setTouchHapticsPreset,
                                helpText = stringResource(R.string.settings_help_touch_haptics_preset),
                                onResetToDefault = { viewModel.setTouchHapticsPreset(defaults.touchHapticsPreset) }
                            )
                            SettingsInlineNote(text = stringResource(R.string.settings_touch_haptics_preset_desc))
                            SliderItem(
                                icon = Icons.Rounded.Vibration,
                                title = stringResource(R.string.settings_touch_haptics_strength),
                                subtitle = "${uiState.touchHapticsStrength}%",
                                valueLabel = { "${it.roundToInt()}%" },
                                value = uiState.touchHapticsStrength.toFloat(),
                                range = 10f..100f,
                                steps = 8,
                                onValueChange = { viewModel.setTouchHapticsStrength(it.roundToInt()) },
                                helpText = stringResource(R.string.settings_help_touch_haptics_strength),
                                onResetToDefault = { viewModel.setTouchHapticsStrength(defaults.touchHapticsStrength) }
                            )
                            ActionItem(
                                icon = Icons.Rounded.Vibration,
                                title = stringResource(R.string.settings_touch_haptics_test),
                                subtitle = stringResource(R.string.settings_touch_haptics_test_desc),
                                actionIcon = Icons.Rounded.PlayArrow,
                                actionLabel = stringResource(R.string.settings_pad_vibration_test_action),
                                onClick = {
                                    viewModel.testTouchHaptics(
                                        strengthPercent = uiState.touchHapticsStrength,
                                        preset = uiState.touchHapticsPreset
                                    )
                                },
                                helpText = stringResource(R.string.settings_help_touch_haptics_test)
                            )
                        }
                        if (platform.coreId == 0) {
                        ChoiceSection(
                            title = stringResource(R.string.settings_gyro_mode),
                            options = gyroModeOptions(uiState.gyroStickTarget),
                            selectedValue = uiState.gyroMode,
                            onSelect = viewModel::setGyroMode,
                            helpText = stringResource(R.string.settings_help_gyro_mode),
                            onResetToDefault = { viewModel.setGyroMode(defaults.gyroMode) }
                        )
                        }
                        if (platform.coreId == 0 && uiState.gyroMode == AppPreferences.GYRO_MODE_AIM) {
                            ChoiceSection(
                                title = stringResource(R.string.settings_gyro_stick),
                                helpText = stringResource(R.string.settings_help_gyro_stick),
                                options = gyroStickTargetOptions(),
                                selectedValue = uiState.gyroStickTarget,
                                onSelect = viewModel::setGyroStickTarget,
                                onResetToDefault = { viewModel.setGyroStickTarget(defaults.gyroStickTarget) }
                            )
                        }
                        if (platform.coreId == 0) {
                        ChoiceSection(
                            title = stringResource(R.string.settings_arcade_device_player_1),
                            helpText = stringResource(R.string.settings_help_arcade_device),
                            options = arcadeDeviceOptions(),
                            selectedValue = uiState.arcadeDevice1,
                            onSelect = viewModel::setArcadeDevice1,
                            onResetToDefault = { viewModel.setArcadeDevice1(defaults.arcadeDevice1) }
                        )
                        }
                        if (platform.coreId == 0) {
                        ChoiceSection(
                            title = stringResource(R.string.settings_arcade_device_player_2),
                            helpText = stringResource(R.string.settings_help_arcade_device),
                            options = arcadeDeviceOptions(),
                            selectedValue = uiState.arcadeDevice2,
                            onSelect = viewModel::setArcadeDevice2,
                            onResetToDefault = { viewModel.setArcadeDevice2(defaults.arcadeDevice2) }
                        )
                        }
                        if (platform.coreId == 0) {
                        ChoiceSection(
                            title = stringResource(R.string.settings_light_gun_aim),
                            helpText = stringResource(R.string.settings_help_light_gun_aim),
                            options = lightGunAimSourceOptions(),
                            selectedValue = uiState.lightGunAimSource,
                            onSelect = viewModel::setLightGunAimSource,
                            onResetToDefault = { viewModel.setLightGunAimSource(defaults.lightGunAimSource) }
                        )
                        }
                        if (platform.coreId == 0) {
                        ToggleItem(
                            icon = Icons.Rounded.Gamepad,
                            title = stringResource(R.string.settings_light_gun_cursor),
                            subtitle = stringResource(R.string.settings_light_gun_cursor_desc),
                            checked = uiState.lightGunCursorEnabled,
                            onCheckedChange = viewModel::setLightGunCursorEnabled,
                            helpText = stringResource(R.string.settings_help_light_gun_cursor),
                            onResetToDefault = { viewModel.setLightGunCursorEnabled(defaults.lightGunCursorEnabled) }
                        )
                        }
                        val gunUsesGyro = uiState.lightGunAimSource == AppPreferences.LIGHT_GUN_AIM_GYRO
                        val sensorControlsVisible = gunUsesGyro ||
                            uiState.gyroMode == AppPreferences.GYRO_MODE_AIM ||
                            uiState.gyroMode == AppPreferences.GYRO_MODE_STEERING
                        val sensorMode = if (uiState.gyroMode == AppPreferences.GYRO_MODE_OFF && gunUsesGyro) {
                            AppPreferences.GYRO_MODE_LIGHT_GUN
                        } else uiState.gyroMode
                        if (platform.coreId == 0 && sensorControlsVisible &&
                            !AndroidGyroscopeInput.isModeAvailable(context, sensorMode)
                        ) {
                            SettingsInlineNote(text = stringResource(R.string.settings_gyro_unavailable))
                        }
                        if (platform.coreId == 0 && sensorControlsVisible) {
                            SliderItem(
                                icon = Icons.Rounded.ScreenRotation,
                                title = stringResource(R.string.settings_gyro_sensitivity),
                                subtitle = "${uiState.gyroSensitivity}%",
                                valueLabel = { "${it.roundToInt()}%" },
                                value = uiState.gyroSensitivity.toFloat(),
                                range = 25f..300f,
                                steps = 10,
                                onValueChange = { viewModel.setGyroSensitivity(it.roundToInt()) },
                                helpText = stringResource(R.string.settings_help_gyro_sensitivity),
                                onResetToDefault = { viewModel.setGyroSensitivity(defaults.gyroSensitivity) }
                            )
                            SliderItem(
                                icon = Icons.Rounded.Tune,
                                title = stringResource(R.string.settings_gyro_smoothing),
                                subtitle = "${uiState.gyroSmoothing}%",
                                valueLabel = { "${it.roundToInt()}%" },
                                value = uiState.gyroSmoothing.toFloat(),
                                range = 0f..90f,
                                steps = 8,
                                onValueChange = { viewModel.setGyroSmoothing(it.roundToInt()) },
                                helpText = stringResource(R.string.settings_help_gyro_smoothing),
                                onResetToDefault = { viewModel.setGyroSmoothing(defaults.gyroSmoothing) }
                            )
                            ToggleItem(
                                icon = Icons.Rounded.SwapHoriz,
                                title = stringResource(R.string.settings_gyro_invert_x),
                                subtitle = stringResource(R.string.settings_gyro_invert_x_desc),
                                checked = uiState.gyroInvertX,
                                onCheckedChange = viewModel::setGyroInvertX,
                                helpText = stringResource(R.string.settings_help_gyro_invert_x),
                                onResetToDefault = { viewModel.setGyroInvertX(defaults.gyroInvertX) }
                            )
                            if (gunUsesGyro || uiState.gyroMode == AppPreferences.GYRO_MODE_AIM) {
                                ToggleItem(
                                    icon = Icons.Rounded.SwapVert,
                                    title = stringResource(R.string.settings_gyro_invert_y),
                                    subtitle = stringResource(R.string.settings_gyro_invert_y_desc),
                                    checked = uiState.gyroInvertY,
                                    onCheckedChange = viewModel::setGyroInvertY,
                                    helpText = stringResource(R.string.settings_help_gyro_invert_y),
                                    onResetToDefault = { viewModel.setGyroInvertY(defaults.gyroInvertY) }
                                )
                            }
                        }
                        if ((!platform.isSega && !platform.isSaturn)) {
                        SliderItem(
                            icon = Icons.Rounded.Gamepad,
                            title = stringResource(R.string.settings_left_stick_sensitivity),
                            subtitle = "${uiState.leftStickSensitivity}%",
                            value = uiState.leftStickSensitivity.toFloat(),
                            range = 50f..200f,
                            steps = 14,
                            onValueChange = { viewModel.setLeftStickSensitivity(it.toInt()) },
                            helpText = stringResource(R.string.settings_help_left_stick_sensitivity),
                            onResetToDefault = { viewModel.setLeftStickSensitivity(overlayDefaults.leftStickSensitivity) }
                        )
                        }
                        if ((!platform.isSega && !platform.isSaturn)) {
                        SliderItem(
                            icon = Icons.Rounded.Gamepad,
                            title = stringResource(R.string.settings_right_stick_sensitivity),
                            subtitle = "${uiState.rightStickSensitivity}%",
                            value = uiState.rightStickSensitivity.toFloat(),
                            range = 50f..200f,
                            steps = 14,
                            onValueChange = { viewModel.setRightStickSensitivity(it.toInt()) },
                            helpText = stringResource(R.string.settings_help_right_stick_sensitivity),
                            onResetToDefault = { viewModel.setRightStickSensitivity(overlayDefaults.rightStickSensitivity) }
                        )
                        }
                        ToggleItem(
                            icon = Icons.Rounded.Gamepad,
                            title = stringResource(R.string.settings_invert_left_stick),
                            subtitle = stringResource(R.string.settings_invert_left_stick_desc),
                            checked = uiState.invertLeftStick,
                            onCheckedChange = viewModel::setInvertLeftStick,
                            helpText = stringResource(R.string.settings_help_invert_left_stick),
                            onResetToDefault = { viewModel.setInvertLeftStick(false) }
                        )
                        ToggleItem(
                            icon = Icons.Rounded.Gamepad,
                            title = stringResource(R.string.settings_invert_left_stick_horizontal),
                            subtitle = stringResource(R.string.settings_invert_left_stick_horizontal_desc),
                            checked = uiState.invertLeftStickHorizontal,
                            onCheckedChange = viewModel::setInvertLeftStickHorizontal,
                            helpText = stringResource(R.string.settings_help_invert_left_stick_horizontal),
                            onResetToDefault = { viewModel.setInvertLeftStickHorizontal(false) }
                        )
                        if ((!platform.isSega && !platform.isSaturn)) {
                        ToggleItem(
                            icon = Icons.Rounded.Gamepad,
                            title = stringResource(R.string.settings_invert_right_stick),
                            subtitle = stringResource(R.string.settings_invert_right_stick_desc),
                            checked = uiState.invertRightStick,
                            onCheckedChange = viewModel::setInvertRightStick,
                            helpText = stringResource(R.string.settings_help_invert_right_stick),
                            onResetToDefault = { viewModel.setInvertRightStick(false) }
                        )
                        }
                        if (platform.supportsAnalogControlSettings()) {
                        ToggleItem(
                            icon = Icons.Rounded.Gamepad,
                            title = stringResource(R.string.settings_invert_right_stick_horizontal),
                            subtitle = stringResource(R.string.settings_invert_right_stick_horizontal_desc),
                            checked = uiState.invertRightStickHorizontal,
                            onCheckedChange = viewModel::setInvertRightStickHorizontal,
                            helpText = stringResource(R.string.settings_help_invert_right_stick_horizontal),
                            onResetToDefault = { viewModel.setInvertRightStickHorizontal(false) }
                        )
                        }
                    }
                    SettingsSection(title = stringResource(R.string.settings_gamepad_section)) {
                        ChoiceSection(
                            title = stringResource(R.string.settings_gamepad_mode),
                            options = listOf(
                                1 to stringResource(R.string.settings_gamepad_mode_replace_touch),
                                0 to stringResource(R.string.settings_gamepad_mode_touch_plus_gamepad)
                            ),
                            selectedValue = if (uiState.enableAutoGamepad) 1 else 0,
                            onSelect = { viewModel.setEnableAutoGamepad(it == 1) },
                            helpText = stringResource(R.string.settings_help_gamepad_mode),
                            onResetToDefault = { viewModel.setEnableAutoGamepad(defaults.enableAutoGamepad) }
                        )
                        SettingsInlineNote(text = stringResource(R.string.settings_gamepad_mode_desc))
                        ToggleItem(
                            icon = Icons.Rounded.SwapHoriz,
                            title = stringResource(R.string.settings_gamepad_external_player_one),
                            subtitle = stringResource(R.string.settings_gamepad_external_player_one_desc),
                            checked = uiState.preferExternalGamepadPlayerOne,
                            onCheckedChange = viewModel::setPreferExternalGamepadPlayerOne,
                            helpText = stringResource(R.string.settings_help_gamepad_external_player_one),
                            onResetToDefault = {
                                viewModel.setPreferExternalGamepadPlayerOne(defaults.preferExternalGamepadPlayerOne)
                            }
                        )
                        SettingsItem(
                            icon = Icons.Rounded.Gamepad,
                            label = stringResource(R.string.settings_gamepad_assignment_title),
                            value = if (
                                gamepadDeviceAssignments.isEmpty() &&
                                ignoredGamepadDevices.isEmpty()
                            ) {
                                stringResource(R.string.settings_gamepad_assignment_auto)
                            } else {
                                stringResource(R.string.settings_gamepad_assignment_custom)
                            },
                            onClick = onOpenGamepadAssignment,
                            helpText = stringResource(R.string.settings_help_gamepad_assignment)
                        )
                        ToggleItem(
                            icon = Icons.Rounded.Visibility,
                            title = stringResource(R.string.settings_gamepad_hide_overlay),
                            subtitle = stringResource(R.string.settings_gamepad_hide_overlay_desc),
                            checked = uiState.hideOverlayOnGamepad,
                            onCheckedChange = viewModel::setHideOverlayOnGamepad,
                            helpText = stringResource(R.string.settings_help_hide_overlay_on_gamepad),
                            onResetToDefault = { viewModel.setHideOverlayOnGamepad(overlayDefaults.hideOverlayOnGamepad) }
                        )
                        if (platform.coreId == 0) {
                        ToggleItem(
                            icon = Icons.Rounded.Vibration,
                            title = stringResource(R.string.settings_pad_vibration),
                            subtitle = stringResource(R.string.settings_pad_vibration_desc),
                            checked = uiState.padVibration,
                            onCheckedChange = viewModel::setPadVibration,
                            helpText = stringResource(R.string.settings_help_pad_vibration),
                            onResetToDefault = { viewModel.setPadVibration(defaults.padVibration) }
                        )
                        }
                        ToggleItem(
                            icon = Icons.Rounded.Vibration,
                            title = stringResource(R.string.settings_gamepad_button_haptics),
                            subtitle = stringResource(R.string.settings_gamepad_button_haptics_desc),
                            checked = uiState.gamepadButtonHaptics,
                            onCheckedChange = viewModel::setGamepadButtonHaptics,
                            helpText = stringResource(R.string.settings_help_gamepad_button_haptics),
                            onResetToDefault = { viewModel.setGamepadButtonHaptics(defaults.gamepadButtonHaptics) }
                        )
                        if (platform.coreId == 0) {
                        SliderItem(
                            icon = Icons.Rounded.Vibration,
                            title = stringResource(R.string.settings_pad_vibration_strength),
                            subtitle = "${uiState.padVibrationStrength}%",
                            valueLabel = { "${it.roundToInt()}%" },
                            value = uiState.padVibrationStrength.toFloat(),
                            range = 0f..150f,
                            steps = 0,
                            onValueChange = { viewModel.setPadVibrationStrength(it.toInt()) },
                            helpText = stringResource(R.string.settings_help_pad_vibration_strength),
                            onResetToDefault = { viewModel.setPadVibrationStrength(defaults.padVibrationStrength) }
                        )
                        }
                        if (platform.coreId == 0) {
                        ActionItem(
                            icon = Icons.Rounded.Vibration,
                            title = stringResource(R.string.settings_pad_vibration_test),
                            subtitle = stringResource(R.string.settings_pad_vibration_test_desc),
                            actionIcon = Icons.Rounded.PlayArrow,
                            actionLabel = stringResource(R.string.settings_pad_vibration_test_action),
                            onClick = { viewModel.testPadVibration(uiState.padVibrationStrength, 320L) },
                            helpText = stringResource(R.string.settings_help_pad_vibration_test)
                        )
                        }
                        if (platform.coreId == 0) {
                        ToggleItem(
                            icon = Icons.Rounded.Vibration,
                            title = stringResource(R.string.settings_pad_vibration_fallback),
                            subtitle = stringResource(R.string.settings_pad_vibration_fallback_desc),
                            checked = uiState.padVibrationFallback,
                            onCheckedChange = viewModel::setPadVibrationFallback,
                            helpText = stringResource(R.string.settings_help_pad_vibration_fallback),
                            onResetToDefault = { viewModel.setPadVibrationFallback(defaults.padVibrationFallback) }
                        )
                        }
                        SliderItem(
                            icon = Icons.Rounded.Tune,
                            title = stringResource(R.string.settings_gamepad_stick_deadzone),
                            subtitle = "${uiState.gamepadStickDeadzone}%",
                            value = uiState.gamepadStickDeadzone.toFloat(),
                            range = 0f..35f,
                            steps = 6,
                            onValueChange = { viewModel.setGamepadStickDeadzone(it.toInt()) },
                            helpText = stringResource(R.string.settings_help_gamepad_stick_deadzone),
                            onResetToDefault = { viewModel.setGamepadStickDeadzone(defaults.gamepadStickDeadzone) }
                        )
                        SliderItem(
                            icon = Icons.Rounded.Gamepad,
                            title = stringResource(R.string.settings_gamepad_left_stick_sensitivity),
                            subtitle = "${uiState.gamepadLeftStickSensitivity}%",
                            value = uiState.gamepadLeftStickSensitivity.toFloat(),
                            range = 50f..200f,
                            steps = 14,
                            onValueChange = { viewModel.setGamepadLeftStickSensitivity(it.toInt()) },
                            helpText = stringResource(R.string.settings_help_gamepad_left_stick_sensitivity),
                            onResetToDefault = { viewModel.setGamepadLeftStickSensitivity(defaults.gamepadLeftStickSensitivity) }
                        )
                        if ((!platform.isSega && !platform.isSaturn)) {
                        SliderItem(
                            icon = Icons.Rounded.Gamepad,
                            title = stringResource(R.string.settings_gamepad_right_stick_sensitivity),
                            subtitle = "${uiState.gamepadRightStickSensitivity}%",
                            value = uiState.gamepadRightStickSensitivity.toFloat(),
                            range = 50f..200f,
                            steps = 14,
                            onValueChange = { viewModel.setGamepadRightStickSensitivity(it.toInt()) },
                            helpText = stringResource(R.string.settings_help_gamepad_right_stick_sensitivity),
                            onResetToDefault = { viewModel.setGamepadRightStickSensitivity(defaults.gamepadRightStickSensitivity) }
                        )
                        }
                        // Stick tuning only matters on consoles whose pads have analog sticks.
                        if (platform.supportsAnalogControlSettings()) {
                            GamepadStickTuningRows(uiState = uiState, defaults = defaults, viewModel = viewModel)
                        }
                    }
                    if (platform.usesPlatformTouchLayouts) SegaGlobalGamepadSettings(platform)
                    else SettingsSection(title = stringResource(R.string.settings_gamepad_mapping_title)) {
                        val arcadeProfileSelected = selectedGamepadProfile == 1
                        val visibleGamepadActions = remember(arcadeProfileSelected, gamepadActions) {
                            if (arcadeProfileSelected) gamepadActions.orderedForArcadeDisplay()
                            else gamepadActions
                        }
                        val selectedBindings = (
                            if (arcadeProfileSelected) uiState.gamepadArcadeBindingsByPad
                            else uiState.gamepadBindingsByPad
                            )[selectedGamepadPadIndex].orEmpty()
                        val connectedControllerName = GamepadManager.connectedControllerName(selectedGamepadPadIndex)
                        FadingLazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .tvFocusGroup(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(end = 4.dp)
                        ) {
                            items(listOf(0, 1)) { padIndex ->
                                val interactionSource = remember { MutableInteractionSource() }
                                FilterChip(
                                    modifier = Modifier.tvGamepadFocusableCard(
                                        shape = neonShape(16.dp),
                                        interactionSource = interactionSource,
                                        addFocusTarget = false
                                    ),
                                    shape = neonChipShape(),
                                    selected = selectedGamepadPadIndex == padIndex,
                                    onClick = { selectedGamepadPadIndex = padIndex },
                                    interactionSource = interactionSource,
                                    colors = premiumFilterChipColors(),
                                    label = { Text(gamepadPlayerLabel(padIndex)) }
                                )
                            }
                        }
                        FadingLazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .tvFocusGroup(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(end = 4.dp)
                        ) {
                            items(listOf(0, 1)) { profile ->
                                val interactionSource = remember { MutableInteractionSource() }
                                FilterChip(
                                    modifier = Modifier.tvGamepadFocusableCard(
                                        shape = neonShape(16.dp),
                                        interactionSource = interactionSource,
                                        addFocusTarget = false
                                    ),
                                    shape = neonChipShape(),
                                    selected = selectedGamepadProfile == profile,
                                    onClick = { onGamepadProfileChange(profile) },
                                    interactionSource = interactionSource,
                                    colors = premiumFilterChipColors(),
                                    label = {
                                        Text(
                                            stringResource(
                                                if (profile == 1) R.string.settings_gamepad_profile_arcade
                                                else R.string.settings_gamepad_profile_dreamcast
                                            )
                                        )
                                    }
                                )
                            }
                        }
                        SettingsInlineNote(stringResource(R.string.settings_gamepad_profile_desc))
                        SettingsInlineNote(
                            text = connectedControllerName?.let {
                                stringResource(
                                    R.string.settings_gamepad_mapping_player_connected,
                                    gamepadPlayerLabel(selectedGamepadPadIndex),
                                    it
                                )
                            } ?: stringResource(
                                R.string.settings_gamepad_mapping_player_disconnected,
                                gamepadPlayerLabel(selectedGamepadPadIndex)
                            )
                        )
                        for (action in visibleGamepadActions) {
                            val assignedKeyCode = GamepadManager.resolveBindingForAction(
                                actionId = action.id,
                                customBindings = selectedBindings
                            )
                            val isCustomBinding = selectedBindings.containsKey(action.id)
                            GamepadBindingRow(
                                title = gamepadActionLabel(action.id, arcade = arcadeProfileSelected),
                                value = assignedKeyCode?.let(GamepadManager::keyCodeLabel)
                                    ?: stringResource(R.string.settings_not_set),
                                autoLabel = if (isCustomBinding || action.defaultKeyCodes.isEmpty()) null else {
                                    stringResource(R.string.settings_gamepad_mapping_auto_format)
                                },
                                onBindClick = { onRequestGamepadBinding(selectedGamepadPadIndex, action.id) },
                                onClearClick = if (isCustomBinding) {
                                    {
                                        viewModel.clearGamepadBinding(
                                            selectedGamepadPadIndex,
                                            action.id,
                                            arcade = arcadeProfileSelected
                                        )
                                    }
                                } else {
                                    null
                                }
                            )
                        }
                        SettingsItem(
                            icon = Icons.Rounded.SettingsSuggest,
                            label = stringResource(R.string.settings_gamepad_mapping_reset_title),
                            value = stringResource(R.string.settings_gamepad_mapping_reset_desc),
                            onClick = {
                                viewModel.resetGamepadBindingsForPad(
                                    selectedGamepadPadIndex,
                                    arcade = arcadeProfileSelected
                                )
                            }
                        )
                    }
                    ControlsRemapSettingsSection(platform = platform)
                    GlobalKeyboardMouseSettingsSection(platform = platform)

                    if (platform.coreId == 0) SettingsSection(title = stringResource(R.string.settings_core_input)) {
                        var coreControlsVersion by remember { mutableIntStateOf(0) }
                        CoreOptionSettingsRows(
                            options = remember { FlycastCoreOptions.inputOptions() },
                            version = coreControlsVersion,
                            onValueChange = { key, value ->
                                NativeApp.setCoreOption(key, value)
                                coreControlsVersion++
                            }
                        )
                        CoreOptionSettingsRows(
                            options = remember { FlycastCoreOptions.expansionsOptions() },
                            version = coreControlsVersion,
                            onValueChange = { key, value ->
                                NativeApp.setCoreOption(key, value)
                                coreControlsVersion++
                            }
                        )
                    }
                }

                SettingsTab.Library -> {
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
                    com.sbro.emucoreh.ui.common.SupportedSystemsCard(
                        Modifier.padding(horizontal = ScreenHorizontalPadding)
                    )
                    SettingsSection(title = stringResource(R.string.settings_paths)) {
                        SettingsItem(
                            icon = Icons.Rounded.FolderOpen,
                            label = stringResource(R.string.settings_game_path),
                            value = gameDisplayName,
                            onClick = launchGamePicker,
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
                            onClick = openEmulatorDataLocationDialog,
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
                            onClick = launchBiosPicker,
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
                    }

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
                            onClick = onClearCoverCache
                        )
                        SettingsItem(
                            icon = Icons.Rounded.Restore,
                            label = stringResource(R.string.settings_reset_custom_covers),
                            value = stringResource(R.string.settings_reset_custom_covers_desc),
                            onClick = onResetCustomCovers
                        )
                    }

                    SettingsSection(title = stringResource(R.string.settings_backup_section_title)) {
                        SettingsItem(
                            icon = Icons.Rounded.Save,
                            label = stringResource(R.string.settings_backup_export_title),
                            value = stringResource(R.string.settings_backup_export_desc),
                            onClick = launchSettingsBackupExport
                        )
                        SettingsItem(
                            icon = Icons.Rounded.FolderOpen,
                            label = stringResource(R.string.settings_backup_restore_title),
                            value = stringResource(R.string.settings_backup_restore_desc),
                            onClick = launchSettingsBackupImport
                        )
                        SettingsItem(
                            icon = Icons.Rounded.CloudSync,
                            label = stringResource(R.string.drive_title),
                            value = stringResource(R.string.drive_private),
                            onClick = launchCloudBackup
                        )
                    }
                }

                SettingsTab.Graphics -> {
                    if (settingsCoreOptionSectionVisible(platform, "video")) {
                        SettingsSection(title = platformLabel(platform)) {
                            SegaCoreOptionRows(platform, category = "video")
                        }
                    }
                    SettingsSection(title = stringResource(R.string.settings_graphics_tab)) {
                        if (platform.coreId == 0 || platform.isSega) {
                        val rendererOptions = if (platform.isSega) {
                            // jgenesis always emulates on the CPU, but its
                            // frames are presented through one of our GPU
                            // output backends.
                            listOf(
                                12 to stringResource(R.string.settings_renderer_opengl),
                                14 to stringResource(R.string.settings_renderer_vulkan)
                            )
                        } else {
                            listOf(
                                12 to stringResource(R.string.settings_renderer_opengl),
                                14 to stringResource(R.string.settings_renderer_vulkan),
                                13 to stringResource(R.string.settings_renderer_software)
                            )
                        }
                        ChoiceSection(
                            title = stringResource(R.string.settings_renderer),
                            options = rendererOptions,
                            selectedValue = RendererDefaults.normalizeAndroidRenderer(uiState.renderer)
                                .let { if (platform.isSega && it == RendererDefaults.SOFTWARE) RendererDefaults.OPENGL else it },
                            onSelect = viewModel::setRenderer,
                            helpText = stringResource(R.string.settings_help_renderer),
                            onResetToDefault = { viewModel.setRenderer(defaults.renderer) }
                        )
                        }
                        if (platform.coreId == 0 &&
                            gpuDriverSupported) {
                            SettingsItem(
                                icon = Icons.Rounded.Tune,
                                label = stringResource(R.string.settings_gpu_driver_manager_title),
                                value = uiState.installedGpuDrivers.firstOrNull { it.mainLibraryPath == uiState.customDriverPath }?.name
                                    ?: stringResource(R.string.settings_gpu_driver_system),
                                onClick = { onOpenGpuDriverManager?.invoke() },
                                helpText = stringResource(R.string.settings_help_gpu_driver),
                                enabled = onOpenGpuDriverManager != null,
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                )
                            )
                        }
                        ChoiceSection(
                            title = stringResource(R.string.settings_aspect_ratio),
                            options = listOf(
                                1 to stringResource(R.string.settings_aspect_ratio_auto),
                                2 to stringResource(R.string.settings_aspect_ratio_43),
                                3 to stringResource(R.string.settings_aspect_ratio_169),
                                4 to stringResource(R.string.settings_aspect_ratio_107),
                                0 to stringResource(R.string.emulation_aspect_stretch)
                            ),
                            selectedValue = uiState.aspectRatio,
                            onSelect = viewModel::setAspectRatio,
                            helpText = stringResource(R.string.settings_help_aspect_ratio),
                            onResetToDefault = { viewModel.setAspectRatio(defaults.aspectRatio) }
                        )
                        // Internal resolution is the app-level "Image Quality"
                        // setting. Exposing the raw core option here (1x, 2x, ...)
                        // duplicated the setting under a different name than the
                        // in-game menu / game manager, and persisted a global
                        // core-option override that shadowed per-game values.
                        if (platform.supportsInternalResolution) {
                        ChoiceSection(
                            title = stringResource(R.string.settings_upscale),
                            options = buildUpscaleOptions(
                                stringResource(R.string.settings_upscale_native),
                                EmulatorBridge.getMaxUpscaleMultiplier(uiState.renderer, platform)
                            ),
                            selectedValue = upscaleMultiplierKey(normalizeUpscaleForPlatform(uiState.upscaleMultiplier, platform)),
                            onSelect = { key ->
                                viewModel.setUpscaleMultiplier(upscaleKeyToMultiplier(key))
                            },
                            helpText = stringResource(R.string.settings_help_upscale),
                            onResetToDefault = {
                                viewModel.setUpscaleMultiplier(normalizeUpscaleForPlatform(defaults.upscaleMultiplier, platform))
                            }
                        )
                        }
                        ChoiceSection(
                            title = stringResource(R.string.settings_display_crop),
                            options = DisplayCrop.PRESET_PIXELS.map { it to stringResource(R.string.settings_display_crop_pixels, it) },
                            selectedValue = uiState.displayCrop.presetPixels,
                            onSelect = { viewModel.setDisplayCrop(DisplayCrop.uniform(it)) },
                            helpText = stringResource(R.string.settings_display_crop_desc),
                            onResetToDefault = { viewModel.setDisplayCrop(defaults.displayCrop) }
                        )
                        var coreGraphicsVersion by remember { mutableIntStateOf(0) }
                        ToggleItem(
                            icon = Icons.Rounded.AutoFixHigh,
                            title = stringResource(R.string.settings_retroarch_shaders),
                            subtitle = stringResource(R.string.settings_retroarch_shaders_desc),
                            checked = uiState.shaderChainEnabled,
                            onCheckedChange = viewModel::setShaderChainEnabled,
                            helpText = stringResource(R.string.settings_help_retroarch_shaders),
                            onResetToDefault = { viewModel.setShaderChainEnabled(false) }
                        )
                        ShaderPresetSelector(
                            title = stringResource(R.string.settings_shader_preset),
                            presets = uiState.shaderPresets,
                            selectedPath = uiState.shaderChainPreset,
                            onSelect = viewModel::setShaderChainPreset,
                            onRemove = viewModel::removeShaderPresets,
                            helpText = stringResource(R.string.settings_help_shader_preset)
                        )
                        ShaderPackDownloadItem(
                            installed = uiState.isShaderPackInstalled,
                            busy = uiState.isShaderPackBusy,
                            progress = uiState.shaderPackProgress,
                            onClick = viewModel::downloadOfficialShaderPack
                        )
                        SettingsItem(
                            icon = Icons.Rounded.FolderOpen,
                            label = stringResource(R.string.settings_shader_pack_import),
                            value = stringResource(R.string.settings_shader_pack_import_desc),
                            onClick = launchShaderPackPicker
                        )
                        CoreOptionSettingsRows(
                            options = remember(platform) { if (platform.coreId != 0) emptyList() else FlycastCoreOptions.videoOptions() },
                            version = coreGraphicsVersion,
                            onValueChange = { key, value ->
                                NativeApp.setCoreOption(key, value)
                                coreGraphicsVersion++
                            }
                        )
                        CoreOptionSettingsRows(
                            options = remember(platform) { if (platform.coreId != 0) emptyList() else FlycastCoreOptions.performanceOptions() },
                            version = coreGraphicsVersion,
                            onValueChange = { key, value ->
                                NativeApp.setCoreOption(key, value)
                                coreGraphicsVersion++
                            }
                        )
                    }

                }

                SettingsTab.Emulation -> {
                    SettingsSection(title = stringResource(R.string.emulation_performance_stats)) {
                        ToggleItem(
                            icon = Icons.Rounded.Speed,
                            title = stringResource(R.string.settings_show_fps),
                            subtitle = stringResource(R.string.settings_show_fps_desc),
                            checked = uiState.showFps,
                            onCheckedChange = viewModel::setShowFps,
                            helpText = stringResource(R.string.settings_help_show_fps),
                            onResetToDefault = { viewModel.setShowFps(defaults.showFps) }
                        )
                        ChoiceSection(
                            title = stringResource(R.string.settings_target_fps),
                            options = com.sbro.emucoreh.core.FrameRateChoices.values.map { rate ->
                                rate to if (rate == 0) stringResource(R.string.settings_aspect_ratio_auto) else "$rate Hz"
                            },
                            selectedValue = uiState.targetFps,
                            onSelect = viewModel::setTargetFps,
                            helpText = stringResource(R.string.settings_target_fps_desc),
                            onResetToDefault = { viewModel.setTargetFps(defaults.targetFps) }
                        )
                        ChoiceSection(
                            title = stringResource(R.string.settings_fps_overlay_mode),
                            options = listOf(
                                FPS_OVERLAY_MODE_SIMPLE to stringResource(R.string.settings_fps_overlay_mode_simple),
                                FPS_OVERLAY_MODE_DETAILED to stringResource(R.string.settings_fps_overlay_mode_detailed)
                            ),
                            selectedValue = uiState.fpsOverlayMode,
                            onSelect = viewModel::setFpsOverlayMode,
                            helpText = stringResource(R.string.settings_help_fps_overlay_mode),
                            onResetToDefault = { viewModel.setFpsOverlayMode(defaults.fpsOverlayMode) }
                        )
                        ChoiceSection(
                            title = stringResource(R.string.settings_fps_overlay_position),
                            options = fpsOverlayCornerOptions(),
                            selectedValue = uiState.fpsOverlayCorner,
                            onSelect = viewModel::setFpsOverlayCorner,
                            helpText = stringResource(R.string.settings_help_fps_overlay_position),
                            onResetToDefault = { viewModel.setFpsOverlayCorner(defaults.fpsOverlayCorner) }
                        )
                        SliderItem(
                            icon = Icons.Rounded.FormatSize,
                            title = stringResource(R.string.settings_fps_overlay_scale),
                            subtitle = stringResource(R.string.settings_fps_overlay_scale_value, uiState.fpsOverlayScale),
                            value = uiState.fpsOverlayScale.toFloat(),
                            range = AppPreferences.MIN_FPS_OVERLAY_SCALE.toFloat()..AppPreferences.MAX_FPS_OVERLAY_SCALE.toFloat(),
                            steps = 24,
                            onValueChange = { viewModel.setFpsOverlayScale(it.toInt()) },
                            valueLabel = { "${it.toInt()}%" },
                            helpText = stringResource(R.string.settings_help_fps_overlay_scale),
                            onResetToDefault = { viewModel.setFpsOverlayScale(defaults.fpsOverlayScale) }
                        )
                        if (uiState.fpsOverlayMode == FPS_OVERLAY_MODE_DETAILED) {
                            BitmaskChoiceSection(
                                title = stringResource(R.string.settings_fps_overlay_metrics),
                                options = fpsOverlayMetricOptions(),
                                selectedMask = uiState.fpsOverlayMetrics,
                                onToggle = { metric ->
                                    viewModel.setFpsOverlayMetrics(uiState.fpsOverlayMetrics xor metric)
                                },
                                helpText = stringResource(R.string.settings_help_fps_overlay_metrics),
                                onResetToDefault = { viewModel.setFpsOverlayMetrics(defaults.fpsOverlayMetrics) }
                            )
                        }
                    }

                    if (settingsCoreOptionSectionVisible(platform, "system")) {
                        SettingsSection(title = platformLabel(platform)) {
                            SegaCoreOptionRows(platform, category = "system")
                        }
                    } else if (platform.coreId == 0)
                    SettingsSection(title = stringResource(R.string.settings_core_cpu)) {
                        var coreEmulationVersion by remember { mutableIntStateOf(0) }
                        CoreOptionSettingsRows(
                            options = remember { FlycastCoreOptions.systemOptions() },
                            version = coreEmulationVersion,
                            onValueChange = { key, value ->
                                NativeApp.setCoreOption(key, value)
                                coreEmulationVersion++
                            }
                        )
                        CoreOptionSettingsRows(
                            options = remember { FlycastCoreOptions.hacksOptions() },
                            version = coreEmulationVersion,
                            onValueChange = { key, value ->
                                NativeApp.setCoreOption(key, value)
                                coreEmulationVersion++
                            }
                        )
                        CoreOptionSettingsRows(
                            options = remember { FlycastCoreOptions.vmuOptions() },
                            version = coreEmulationVersion,
                            onValueChange = { key, value ->
                                NativeApp.setCoreOption(key, value)
                                coreEmulationVersion++
                            }
                        )
                    }
                }

                SettingsTab.Network -> {
                    SettingsSection(title = stringResource(R.string.settings_network_tab)) {
                        var coreNetworkVersion by remember { mutableIntStateOf(0) }
                        CoreOptionSettingsRows(
                            options = remember { FlycastCoreOptions.networkOptions() },
                            version = coreNetworkVersion,
                            onValueChange = { key, value ->
                                NativeApp.setCoreOption(key, value)
                                coreNetworkVersion++
                            }
                        )
                    }
                }


                SettingsTab.DualScreen -> {
                    if (secondaryDisplay != null) {
                        SettingsSection(title = stringResource(R.string.settings_dual_screen_tab)) {
                            SecondaryDisplaySettingsRows(secondaryDisplay, Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }

                SettingsTab.Updates -> {
                    AppUpdateTab(
                        state = uiState.appUpdate,
                        onLoadReleaseHistory = { force -> viewModel.loadAppReleaseHistory(showErrors = true, force = force) }
                    )
                }

                SettingsTab.Pro -> {
                    ProSettingsTab(
                        uiState = uiState,
                        onPurchase = { (context as? Activity)?.let { viewModel.purchasePro(it, source = "settings") } },
                        onPurchaseTier = { tier ->
                            (context as? Activity)?.let { activity ->
                                viewModel.purchasePro(activity, tier, "settings")
                            }
                        },
                        onRestore = viewModel::restoreProPurchases,
                        onApplyCrimson = { viewModel.setThemeMode(ThemeMode.PRO) }
                    )
                }

                SettingsTab.Arcade -> {
                    val arcadeBiosDisplayName = uiState.biosPath
                        ?.let(DocumentPathResolver::getFallbackDisplayName)
                        ?: notSetLabel
                    SettingsSection(title = stringResource(R.string.naomi_guide_title)) {
                        SettingsItem(
                            icon = Icons.Rounded.Info,
                            label = stringResource(R.string.naomi_guide_title),
                            value = stringResource(R.string.naomi_guide_settings_desc),
                            onClick = onOpenNaomiGuide,
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                            )
                        )
                    }
                    SettingsSection(title = stringResource(R.string.settings_bios_path)) {
                        SettingsItem(
                            icon = Icons.Rounded.FolderOpen,
                            label = stringResource(R.string.settings_bios_path),
                            value = arcadeBiosDisplayName,
                            onClick = launchBiosPicker,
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
                    SettingsSection(title = stringResource(R.string.settings_covers_tab)) {
                        SettingsInlineNote(stringResource(R.string.naomi_guide_step_covers))
                    }
                }

                SettingsTab.About -> {
                    SettingsSection(title = stringResource(R.string.settings_about)) {
                        SettingsItem(
                            icon = Icons.Rounded.Info,
                            label = stringResource(R.string.settings_version),
                            value = uiState.appVersion,
                            onClick = { }
                        )
                        SettingsItem(
                            icon = Icons.Rounded.Memory,
                            label = stringResource(R.string.settings_emulator_core),
                              value = listOf(uiState.coreName, uiState.coreVersion)
                                  .filter(String::isNotBlank).joinToString(" "),
                            onClick = { }
                        )
                        AboutNote(
                            title = stringResource(R.string.settings_about_app),
                            body = stringResource(R.string.settings_about_app_desc)
                        )
                        AboutNote(
                            title = stringResource(R.string.settings_about_studio),
                            body = stringResource(R.string.settings_about_studio_desc)
                        )
                        AboutNote(
                            title = stringResource(R.string.settings_about_website),
                            body = stringResource(R.string.settings_about_website_desc),
                            linkLabel = stringResource(R.string.settings_about_website_link),
                            linkUrl = stringResource(R.string.settings_about_website_url)
                        )
                        AboutNote(
                            title = stringResource(R.string.settings_about_app_source),
                            body = stringResource(R.string.settings_about_app_source_desc),
                            linkLabel = stringResource(R.string.settings_about_app_source_link),
                            linkUrl = stringResource(R.string.settings_about_app_source_url)
                        )
                        AboutNote(
                            title = stringResource(R.string.settings_about_core_source),
                            body = stringResource(R.string.settings_about_core_source_desc),
                            linkLabel = stringResource(R.string.settings_about_core_source_link),
                            linkUrl = stringResource(R.string.settings_about_core_source_url)
                        )
                        AboutNote(
                            title = stringResource(R.string.settings_about_jgenesis_source),
                            body = stringResource(R.string.settings_about_jgenesis_source_desc),
                            linkLabel = stringResource(R.string.settings_about_jgenesis_source_link),
                            linkUrl = stringResource(R.string.settings_about_jgenesis_source_url)
                        )
                        AboutNote(
                            title = stringResource(R.string.settings_about_model3_source),
                            body = stringResource(R.string.settings_about_model3_source_desc),
                            linkLabel = stringResource(R.string.settings_about_model3_source_link),
                            linkUrl = stringResource(R.string.settings_about_model3_source_url),
                            upstreamLinkLabel = stringResource(R.string.settings_about_model3_upstream_link),
                            upstreamLinkUrl = stringResource(R.string.settings_about_model3_upstream_url)
                        )
                        AboutNote(
                            title = stringResource(R.string.settings_about_support_project),
                            body = stringResource(R.string.settings_about_support_project_desc),
                            linkLabel = stringResource(R.string.settings_about_support_project_link),
                            linkUrl = stringResource(R.string.settings_about_support_project_url)
                        )
                        AboutNote(
                            title = stringResource(R.string.settings_about_more_apps),
                            body = stringResource(R.string.settings_about_more_apps_desc),
                            linkLabel = stringResource(R.string.settings_about_more_apps_link),
                            linkUrl = stringResource(R.string.settings_about_more_apps_url)
                        )
                    }
                }
            }
        }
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
private fun CustomizationSettingsTab(
    uiState: SettingsUiState,
    platform: EmulationPlatform,
    onPickBackground: () -> Unit,
    onPickSideArtwork: () -> Unit,
    onPickCustomFont: () -> Unit,
    onPickCustomSound: (UiSoundKind) -> Unit,
    onOpenTouchControlCreator: (() -> Unit)?,
    viewModel: SettingsViewModel
) {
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
    val sideArtworkPreviewLayout = calculateSideArtworkPreviewLayout(windowWidthDp, windowHeightDp)
    val backgroundRepository = remember(context) { HomeBackgroundRepository(context) }
    val sideArtworkRepository = remember(context) { EmulationSideArtworkRepository(context) }
    val backgroundFile = backgroundRepository.existingFile(uiState.homeBackgroundType)
    val backgroundLabel = when (uiState.homeBackgroundType) {
        HomeBackgroundType.NONE -> stringResource(R.string.settings_customization_background_none)
        HomeBackgroundType.IMAGE -> stringResource(R.string.settings_customization_background_image)
        HomeBackgroundType.GIF -> stringResource(R.string.settings_customization_background_gif)
        HomeBackgroundType.VIDEO -> stringResource(R.string.settings_customization_background_video)
        HomeBackgroundType.BUILT_IN -> homeBackgroundPresetLabel(uiState.homeBackgroundPreset)
    }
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

    // Directly under the preview so the row count and card size update while
    // the slider is being dragged.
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

    SettingsSection(title = stringResource(R.string.settings_customization_background_section)) {
        Text(
            text = stringResource(R.string.settings_customization_background_presets),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        FadingLazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(HomeBackgroundPreset.entries, key = { it.preferenceValue }) { preset ->
                val selected = uiState.homeBackgroundType == HomeBackgroundType.BUILT_IN &&
                    uiState.homeBackgroundPreset == preset
                Surface(
                    modifier = Modifier
                        .width(156.dp)
                        .aspectRatio(16f / 9f)
                        .clickable { viewModel.setHomeBackgroundPreset(preset) },
                    shape = neonShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        if (selected) 2.dp else 1.dp,
                        if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        HomeBackgroundMedia(
                            type = HomeBackgroundType.BUILT_IN,
                            file = null,
                            preset = preset,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.35f to Color.Transparent,
                                        1f to Color.Black.copy(alpha = 0.82f)
                                    )
                                )
                        )
                        Text(
                            text = homeBackgroundPresetLabel(preset),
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
        StoreEntryButton(tab = "wallpapers")
        SettingsItem(
            icon = Icons.Rounded.Wallpaper,
            label = stringResource(R.string.settings_customization_background),
            value = backgroundLabel,
            onClick = onPickBackground,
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
            onClick = onPickSideArtwork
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

    SettingsSection(title = stringResource(R.string.settings_customization_drawer_section)) {
        SettingsInlineNote(stringResource(R.string.settings_customization_drawer_summary))
        DrawerVisualStylePicker(
            selected = uiState.drawerVisualStyle,
            onSelect = viewModel::setDrawerVisualStyle
        )
        val groups = listOf(
            stringResource(R.string.shell_quick_actions) to listOf(
                DrawerItemId.LIBRARY,
                DrawerItemId.CATALOG_SEARCH,
                DrawerItemId.HUB
            ),
            stringResource(R.string.shell_executables_section) to listOf(
                DrawerItemId.LAUNCH_GAME
            ),
            stringResource(R.string.shell_app_section) to listOf(
                DrawerItemId.GAME_SETTINGS,
                DrawerItemId.DATA_TRANSFER,
                DrawerItemId.RESET_SETTINGS
            ),
            stringResource(R.string.shell_tools_section) to listOf(
                DrawerItemId.CHEAT_MANAGER,
                DrawerItemId.TEXTURE_MANAGER,
                DrawerItemId.SAVE_STATES
            ),
            stringResource(R.string.settings_customization_drawer_other) to listOf(
                DrawerItemId.APP_SETTINGS,
                DrawerItemId.SUPPORTED_FORMATS,
                DrawerItemId.ACHIEVEMENTS,
                DrawerItemId.PROFILE,
                DrawerItemId.PLAY_TIME,
                DrawerItemId.FEEDBACK,
                DrawerItemId.DISCORD
            )
        )
        groups.forEach { (title, items) ->
            Text(
                text = title,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
            items.forEach { item ->
                DrawerItemEditorRow(
                    icon = drawerItemIcon(item),
                    title = drawerItemLabel(item),
                    visible = item !in uiState.hiddenDrawerItems,
                    required = item.required,
                    onVisibleChange = { viewModel.setDrawerItemVisible(item, it) }
                )
            }
        }
        SettingsInlineNote(stringResource(R.string.settings_customization_drawer_required_note))
    }

    SettingsSection(title = stringResource(R.string.settings_customization_touch_controls_section)) {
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
        ChoiceSection(
            title = stringResource(R.string.settings_customization_touch_controls_style),
            options = listOf(
                TouchControlVisualStyle.CLASSIC.preferenceValue to stringResource(R.string.settings_customization_touch_style_classic),
                TouchControlVisualStyle.LEGACY.preferenceValue to stringResource(R.string.settings_customization_touch_style_glass),
                TouchControlVisualStyle.MODERN.preferenceValue to stringResource(R.string.settings_customization_touch_style_neon),
                TouchControlVisualStyle.ARCADE.preferenceValue to stringResource(R.string.settings_customization_touch_style_arcade),
                TouchControlVisualStyle.MINIMAL.preferenceValue to stringResource(R.string.settings_customization_touch_style_minimal)
            ),
            selectedValue = uiState.touchControlVisualStyle.preferenceValue,
            onSelect = { value -> viewModel.setTouchControlVisualStyle(TouchControlVisualStyle.fromPreference(value)) },
            helpText = stringResource(R.string.settings_customization_touch_controls_help),
            onResetToDefault = { viewModel.setTouchControlVisualStyle(TouchControlVisualStyle.CLASSIC) }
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
            onClick = { onOpenTouchControlCreator?.invoke() },
            enabled = onOpenTouchControlCreator != null
        )
    }

    SettingsSection(title = stringResource(R.string.settings_customization_text_section)) {
        ChoiceSection(
            title = stringResource(R.string.settings_customization_font),
            options = listOf(
                AppFontChoice.SYSTEM.preferenceValue to stringResource(R.string.settings_customization_font_system),
                AppFontChoice.RUBIK.preferenceValue to stringResource(R.string.settings_customization_font_rubik),
                AppFontChoice.EXO_2.preferenceValue to stringResource(R.string.settings_customization_font_exo2)
            ) + if (uiState.customFontName != null) {
                listOf(AppFontChoice.CUSTOM.preferenceValue to stringResource(R.string.settings_customization_font_custom))
            } else {
                emptyList()
            },
            selectedValue = uiState.appFontChoice.preferenceValue,
            onSelect = { value ->
                viewModel.setAppFontChoice(AppFontChoice.fromPreference(value))
            },
            helpText = stringResource(R.string.settings_customization_font_help),
            onResetToDefault = { viewModel.setAppFontChoice(AppFontChoice.SYSTEM) }
        )
        SettingsItem(
            icon = Icons.Rounded.FolderOpen,
            label = stringResource(R.string.settings_customization_import_font),
            value = uiState.customFontName
                ?: stringResource(R.string.settings_customization_import_font_desc),
            onClick = onPickCustomFont,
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
    }

    UiSoundSettingsSection(
        kind = UiSoundKind.BACKGROUND_MUSIC,
        icon = Icons.Rounded.GraphicEq,
        sectionTitle = stringResource(R.string.settings_customization_music_section),
        enableSubtitle = stringResource(R.string.settings_customization_music_desc),
        helpText = stringResource(R.string.settings_customization_music_help),
        uiState = uiState,
        viewModel = viewModel,
        onPickSound = onPickCustomSound
    )

    UiSoundSettingsSection(
        kind = UiSoundKind.BUTTON_CLICK,
        icon = Icons.Rounded.TouchApp,
        sectionTitle = stringResource(R.string.settings_customization_click_sound_section),
        enableSubtitle = stringResource(R.string.settings_customization_click_sound_desc),
        helpText = stringResource(R.string.settings_customization_click_sound_help),
        uiState = uiState,
        viewModel = viewModel,
        onPickSound = onPickCustomSound
    )

    UiSoundSettingsSection(
        kind = UiSoundKind.GAME_MENU,
        icon = Icons.Rounded.Gamepad,
        sectionTitle = stringResource(R.string.settings_customization_menu_sound_section),
        enableSubtitle = stringResource(R.string.settings_customization_menu_sound_desc),
        helpText = stringResource(R.string.settings_customization_menu_sound_help),
        uiState = uiState,
        viewModel = viewModel,
        onPickSound = onPickCustomSound
    )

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
        ChoiceSection(
            title = stringResource(R.string.settings_customization_sound_file),
            options = presets.mapIndexed { index, preset -> index to stringResource(preset.labelRes) } +
                (customIndex to stringResource(R.string.ui_sound_preset_custom)),
            selectedValue = if (setting.usesCustom) {
                customIndex
            } else {
                presets.indexOfFirst { it.id == setting.preset }.coerceAtLeast(0)
            },
            onSelect = { index ->
                if (index >= customIndex) {
                    onPickSound(kind)
                } else {
                    val preset = presets[index]
                    viewModel.selectUiSoundPreset(kind, preset.id)
                    UiSoundManager.previewPreset(kind, preset.id, setting.volume)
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
private fun GameMenuSettingsTab(
    uiState: SettingsUiState,
    platform: EmulationPlatform,
    viewModel: SettingsViewModel
) {
    val supportedTabs = uiState.gameMenuTabOrder.filter { gameMenuCustomizationTabAvailable(platform, it) }
    SettingsSection(title = stringResource(R.string.settings_game_menu_preview_section)) {
        if (platform.coreId == 0) SettingsInlineNote(stringResource(R.string.settings_game_menu_content_summary))
        GameMenuLayoutStylePicker(
            selected = uiState.gameMenuLayoutStyle,
            visibleTabs = supportedTabs.filterNot(uiState.hiddenGameMenuTabs::contains),
            onSelect = viewModel::setGameMenuLayoutStyle
        )
        GameMenuMotionPicker()
        GameMenuEdgeHandleToggle()
    }

    SettingsSection(title = stringResource(R.string.settings_game_menu_tabs_section)) {
        supportedTabs.forEachIndexed { index, tab ->
            GameMenuEditorRow(
                icon = gameMenuTabIcon(tab),
                title = gameMenuTabLabel(tab),
                visible = tab !in uiState.hiddenGameMenuTabs,
                required = tab == GameMenuTabId.SESSION,
                canMoveUp = index > 0,
                canMoveDown = index < supportedTabs.lastIndex,
                onVisibleChange = { viewModel.setGameMenuTabVisible(tab, it) },
                onMoveUp = {
                    supportedTabs.getOrNull(index - 1)?.let { previous ->
                        viewModel.moveGameMenuTab(tab, uiState.gameMenuTabOrder.indexOf(previous) - uiState.gameMenuTabOrder.indexOf(tab))
                    }
                },
                onMoveDown = {
                    supportedTabs.getOrNull(index + 1)?.let { next ->
                        viewModel.moveGameMenuTab(tab, uiState.gameMenuTabOrder.indexOf(next) - uiState.gameMenuTabOrder.indexOf(tab))
                    }
                }
            )
        }
    }

    supportedTabs.forEach { tab ->
        val sections = uiState.gameMenuSectionOrder.filter { it.tab == tab && (platform.coreId == 0 || platform.isSega || platform.isSaturn || it != GameMenuSectionId.EMULATION_CPU) }
        SettingsSection(
            title = stringResource(
                R.string.settings_game_menu_tab_content_format,
                gameMenuTabLabel(tab)
            )
        ) {
            sections.forEachIndexed { index, section ->
                GameMenuSectionRow(
                    title = gameMenuSectionLabel(section),
                    visible = section !in uiState.hiddenGameMenuSections,
                    canMoveUp = index > 0,
                    canMoveDown = index < sections.lastIndex,
                    onVisibleChange = { viewModel.setGameMenuSectionVisible(section, it) },
                    onMoveUp = { viewModel.moveGameMenuSection(section, -1) },
                    onMoveDown = { viewModel.moveGameMenuSection(section, 1) }
                )
            }
            if (tab == GameMenuTabId.SESSION) {
                SettingsInlineNote(stringResource(R.string.settings_game_menu_session_safety_note))
            }
        }
    }

    SettingsSection(title = stringResource(R.string.settings_game_menu_reset_section)) {
        SettingsItem(
            icon = Icons.Rounded.Restore,
            label = stringResource(R.string.settings_game_menu_reset),
            value = stringResource(R.string.settings_game_menu_full_reset_desc),
            onClick = viewModel::resetGameMenuCustomization
        )
    }
}

@Composable
private fun GameMenuLayoutStylePicker(
    selected: GameMenuLayoutStyle,
    visibleTabs: List<GameMenuTabId>,
    onSelect: (GameMenuLayoutStyle) -> Unit
) {
    Text(
        text = stringResource(R.string.settings_game_menu_layout_section),
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.primary
    )
    FadingLazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusGroup(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(GameMenuLayoutStyle.entries, key = { it.name }) { style ->
            VisualStylePreviewCard(
                title = gameMenuLayoutStyleLabel(style),
                selected = selected == style,
                onClick = { onSelect(style) }
            ) {
                GameMenuLayoutMiniature(style = style, tabCount = visibleTabs.size.coerceAtLeast(1))
            }
        }
    }
    SettingsInlineNote(stringResource(R.string.settings_game_menu_layout_help))
}

@Composable
private fun DrawerVisualStylePicker(
    selected: DrawerVisualStyle,
    onSelect: (DrawerVisualStyle) -> Unit
) {
    Text(
        text = stringResource(R.string.settings_customization_drawer_style),
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.primary
    )
    FadingLazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .tvFocusGroup(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(DrawerVisualStyle.entries, key = { it.name }) { style ->
            VisualStylePreviewCard(
                title = drawerVisualStyleLabel(style),
                selected = selected == style,
                onClick = { onSelect(style) }
            ) {
                DrawerStyleMiniature(style)
            }
        }
    }
}

@Composable
private fun VisualStylePreviewCard(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    preview: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = neonShape(18.dp)
    Surface(
        modifier = Modifier
            .width(176.dp)
            .height(132.dp)
            .tvGamepadFocusableCard(
                shape = shape,
                interactionSource = interactionSource,
                addFocusTarget = false
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        shape = shape,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f)
        },
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(neonShape(12.dp))
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.72f))
                    .padding(7.dp)
            ) {
                preview()
            }
            Text(
                text = title,
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun GameMenuLayoutMiniature(style: GameMenuLayoutStyle, tabCount: Int) {
    val panelColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.88f)
    val navColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
    when (style) {
        GameMenuLayoutStyle.SIDEBAR -> Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.End
        ) {
            MiniatureContentPanel(Modifier.fillMaxHeight().weight(1f), panelColor)
            Spacer(Modifier.width(5.dp))
            MiniatureVerticalTabs(Modifier.fillMaxHeight().width(20.dp), tabCount, navColor)
        }

        GameMenuLayoutStyle.DASHBOARD -> Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 3.dp, vertical = 5.dp)
                .clip(neonShape(7.dp))
                .background(panelColor)
        ) {
            MiniatureVerticalTabs(Modifier.fillMaxHeight().width(38.dp), tabCount, navColor, labelled = true)
            MiniatureContentPanel(Modifier.fillMaxHeight().weight(1f), MaterialTheme.colorScheme.surface.copy(alpha = 0.82f))
        }

        GameMenuLayoutStyle.COMMAND_CENTER -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.78f)
                    .clip(neonShapeCorners(topStart = 10.dp, topEnd = 10.dp))
                    .background(panelColor)
                    .padding(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                MiniatureHorizontalTabs(Modifier.fillMaxWidth().height(16.dp), tabCount, navColor)
                MiniatureContentPanel(Modifier.fillMaxSize(), MaterialTheme.colorScheme.surface.copy(alpha = 0.72f))
            }
        }

        GameMenuLayoutStyle.COMPACT -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.CenterEnd
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(0.64f)
                    .clip(neonShape(7.dp))
                    .background(panelColor)
                    .padding(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                MiniatureHorizontalTabs(Modifier.fillMaxWidth().height(14.dp), tabCount, navColor)
                MiniatureContentPanel(Modifier.fillMaxSize(), MaterialTheme.colorScheme.surface.copy(alpha = 0.72f))
            }
        }
    }
}

@Composable
private fun DrawerStyleMiniature(style: DrawerVisualStyle) {
    val shape = when (style) {
        DrawerVisualStyle.CLASSIC -> neonShape(9.dp)
        DrawerVisualStyle.COMPACT -> neonShape(3.dp)
        DrawerVisualStyle.GLASS -> neonShape(13.dp)
        DrawerVisualStyle.CONSOLE -> neonShape(2.dp)
    }
    val panelWidth = when (style) {
        DrawerVisualStyle.COMPACT -> 0.66f
        DrawerVisualStyle.CONSOLE -> 0.90f
        else -> 0.78f
    }
    val rowHeight = when (style) {
        DrawerVisualStyle.COMPACT -> 11.dp
        DrawerVisualStyle.CONSOLE -> 18.dp
        else -> 15.dp
    }
    val rowColor = when (style) {
        DrawerVisualStyle.GLASS -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
        DrawerVisualStyle.CONSOLE -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.76f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.82f)
    }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(panelWidth)
                .clip(shape)
                .background(
                    if (style == DrawerVisualStyle.GLASS) {
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.62f)
                    } else {
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                    }
                )
                .padding(if (style == DrawerVisualStyle.COMPACT) 5.dp else 7.dp),
            verticalArrangement = Arrangement.spacedBy(if (style == DrawerVisualStyle.COMPACT) 4.dp else 6.dp)
        ) {
            repeat(if (style == DrawerVisualStyle.COMPACT) 5 else 4) { index ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(rowHeight)
                        .clip(shape)
                        .background(if (index == 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.30f) else rowColor)
                )
            }
        }
    }
}

@Composable
private fun MiniatureContentPanel(modifier: Modifier, color: Color) {
    Column(
        modifier = modifier
            .clip(neonShape(7.dp))
            .background(color)
            .padding(7.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(Modifier.fillMaxWidth(0.62f).height(8.dp).clip(neonShape(4.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.34f)))
        repeat(3) {
            Box(Modifier.fillMaxWidth().height(7.dp).clip(neonShape(4.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)))
        }
    }
}

@Composable
private fun MiniatureVerticalTabs(
    modifier: Modifier,
    tabCount: Int,
    color: Color,
    labelled: Boolean = false
) {
    Column(
        modifier = modifier
            .clip(neonShape(7.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.78f))
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        repeat(tabCount.coerceAtMost(4)) { index ->
            Box(
                Modifier
                    .fillMaxWidth(if (labelled) 1f else 0.85f)
                    .height(if (labelled) 11.dp else 9.dp)
                    .clip(neonShape(4.dp))
                    .background(if (index == 0) color else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f))
            )
        }
    }
}

@Composable
private fun MiniatureHorizontalTabs(modifier: Modifier, tabCount: Int, color: Color) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(tabCount.coerceAtMost(5)) { index ->
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(neonShape(4.dp))
                    .background(if (index == 0) color else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f))
            )
        }
    }
}

@Composable
private fun gameMenuLayoutStyleLabel(style: GameMenuLayoutStyle): String = stringResource(
    when (style) {
        GameMenuLayoutStyle.SIDEBAR -> R.string.settings_game_menu_layout_sidebar
        GameMenuLayoutStyle.DASHBOARD -> R.string.settings_game_menu_layout_dashboard
        GameMenuLayoutStyle.COMMAND_CENTER -> R.string.settings_game_menu_layout_command_center
        GameMenuLayoutStyle.COMPACT -> R.string.settings_game_menu_layout_compact
    }
)

@Composable
private fun drawerVisualStyleLabel(style: DrawerVisualStyle): String = stringResource(
    when (style) {
        DrawerVisualStyle.CLASSIC -> R.string.settings_drawer_style_classic
        DrawerVisualStyle.COMPACT -> R.string.settings_drawer_style_compact
        DrawerVisualStyle.GLASS -> R.string.settings_drawer_style_glass
        DrawerVisualStyle.CONSOLE -> R.string.settings_drawer_style_console
    }
)

@Composable
private fun DrawerItemEditorRow(
    icon: ImageVector,
    title: String,
    visible: Boolean,
    required: Boolean,
    onVisibleChange: (Boolean) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = neonShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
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
                Switch(checked = visible, onCheckedChange = onVisibleChange)
            }
        }
    }
}

private fun drawerItemIcon(item: DrawerItemId): ImageVector = when (item) {
    // The same icons as the drawer itself, so the list to customise it matches what it shows.
    DrawerItemId.LIBRARY -> Icons.Rounded.Home
    DrawerItemId.CATALOG_SEARCH -> Icons.Rounded.Search
    DrawerItemId.HUB -> Icons.Rounded.Newspaper
    DrawerItemId.LAUNCH_GAME -> Icons.Rounded.PlayArrow
    DrawerItemId.LAUNCH_BIOS -> Icons.Rounded.DeveloperBoard
    DrawerItemId.GAME_SETTINGS -> Icons.Rounded.Tune
    DrawerItemId.DATA_TRANSFER -> Icons.Rounded.SwapVert
    DrawerItemId.RESET_SETTINGS -> Icons.Rounded.Restore
    DrawerItemId.MEMORY_CARDS -> Icons.Rounded.Memory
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
}

@Composable
private fun drawerItemLabel(item: DrawerItemId): String = when (item) {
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
}

@Composable
internal fun GameMenuEditorRow(
    icon: ImageVector,
    title: String,
    visible: Boolean,
    required: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onVisibleChange: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    switchEnabled: Boolean = true
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = neonShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Text(title, modifier = Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
            IconButton(onClick = onMoveUp, enabled = canMoveUp) { Icon(Icons.Rounded.KeyboardArrowUp, null) }
            IconButton(onClick = onMoveDown, enabled = canMoveDown) { Icon(Icons.Rounded.KeyboardArrowDown, null) }
            if (required) {
                Icon(Icons.Rounded.Lock, stringResource(R.string.settings_game_menu_required), modifier = Modifier.padding(12.dp).size(20.dp))
            } else {
                Switch(checked = visible, onCheckedChange = onVisibleChange, enabled = switchEnabled)
            }
        }
    }
}

@Composable
private fun GameMenuSectionRow(
    title: String,
    visible: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onVisibleChange: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = neonShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            IconButton(onClick = onMoveUp, enabled = canMoveUp) {
                Icon(Icons.Rounded.KeyboardArrowUp, null)
            }
            IconButton(onClick = onMoveDown, enabled = canMoveDown) {
                Icon(Icons.Rounded.KeyboardArrowDown, null)
            }
            Switch(checked = visible, onCheckedChange = onVisibleChange)
        }
    }
}

@Composable
private fun gameMenuTabLabel(tab: GameMenuTabId): String = when (tab) {
    GameMenuTabId.SESSION -> stringResource(R.string.emulation_session_tab)
    GameMenuTabId.CONTROLS -> stringResource(R.string.settings_controls_tab)
    GameMenuTabId.EMULATION -> stringResource(R.string.settings_emulation_tab)
    GameMenuTabId.CHEATS -> stringResource(R.string.emulation_cheats_title)
    GameMenuTabId.SHADERS -> stringResource(R.string.emulation_shaders_tab)
    GameMenuTabId.GRAPHICS -> stringResource(R.string.settings_graphics_tab)
    GameMenuTabId.ACHIEVEMENTS -> stringResource(R.string.achievements_title)
}

private fun gameMenuTabIcon(tab: GameMenuTabId): ImageVector = when (tab) {
    GameMenuTabId.SESSION -> Icons.Rounded.MoreVert
    GameMenuTabId.CONTROLS -> Icons.Rounded.Gamepad
    GameMenuTabId.EMULATION -> Icons.Rounded.SettingsSuggest
    GameMenuTabId.CHEATS -> Icons.Rounded.Star
    GameMenuTabId.SHADERS -> Icons.Rounded.Gradient
    GameMenuTabId.GRAPHICS -> Icons.Rounded.Wallpaper
    GameMenuTabId.ACHIEVEMENTS -> Icons.Rounded.EmojiEvents
}

@Composable
private fun gameMenuSectionLabel(section: GameMenuSectionId): String = when (section) {
    GameMenuSectionId.SAVE_STATES -> stringResource(R.string.settings_game_menu_section_save_states)
    GameMenuSectionId.AUTO_SAVE -> stringResource(R.string.settings_game_menu_section_auto_save)
    GameMenuSectionId.QUICK_ACTIONS -> stringResource(R.string.settings_game_menu_section_quick_actions)
    GameMenuSectionId.AUTOMATION -> stringResource(R.string.settings_game_menu_section_automation)
    GameMenuSectionId.GAME_PROFILE -> stringResource(R.string.settings_game_menu_section_game_profile)
    GameMenuSectionId.SESSION_DEBUG_TOOLS -> stringResource(R.string.settings_game_menu_section_debug_tools)
    GameMenuSectionId.CONTROLS_GENERAL -> stringResource(R.string.settings_game_menu_section_controls_general)
    GameMenuSectionId.CONTROLS_TOUCH -> stringResource(R.string.settings_touch_controls_section)
    GameMenuSectionId.CONTROLS_GAMEPAD -> stringResource(R.string.settings_gamepad_controls_section)
    GameMenuSectionId.EMULATION_PERFORMANCE -> stringResource(R.string.emulation_performance_stats)
    GameMenuSectionId.EMULATION_SPEED -> stringResource(R.string.settings_speed_hacks)
    GameMenuSectionId.EMULATION_CPU -> stringResource(R.string.settings_core_cpu)
    GameMenuSectionId.EMULATION_AUDIO -> stringResource(R.string.settings_audio_tab)
    GameMenuSectionId.EMULATION_CHEATS -> stringResource(R.string.settings_enable_cheats)
    GameMenuSectionId.SHADERS_LIBRARY -> stringResource(R.string.settings_game_menu_section_shaders)
    GameMenuSectionId.GRAPHICS_DISPLAY -> stringResource(R.string.settings_game_menu_section_graphics_display)
    GameMenuSectionId.GRAPHICS_RENDERING -> stringResource(R.string.settings_rendering_section)
    GameMenuSectionId.GRAPHICS_SCREEN -> stringResource(R.string.emulation_screen_tab)
}

@Composable
private fun ProSettingsTab(
    uiState: SettingsUiState,
    onPurchase: () -> Unit,
    onPurchaseTier: (ProPurchaseTier) -> Unit,
    onRestore: () -> Unit,
    onApplyCrimson: () -> Unit
) {
    var showSupportOptions by rememberSaveable { mutableStateOf(false) }
    val supportOffers = if (uiState.isProUnlocked && !uiState.isProPurchaseStatusVerified) {
        emptyList()
    } else {
        availableProSupportOffers(
            offers = uiState.proProducts,
            ownedProductIds = uiState.ownedProProductIds
        )
    }

    if (showSupportOptions) {
        ProSupportOptionsDialog(
            offers = supportOffers,
            purchaseInProgress = uiState.isProPurchaseInProgress,
            onPurchase = { tier ->
                showSupportOptions = false
                onPurchaseTier(tier)
            },
            onDismiss = { showSupportOptions = false }
        )
    }

    SettingsSection(title = stringResource(R.string.settings_pro_title)) {
        ProStatusCard(
            isUnlocked = uiState.isProUnlocked,
            price = when {
                uiState.isProUnlocked -> stringResource(R.string.settings_pro_purchased)
                uiState.proPrice != null -> uiState.proPrice
                uiState.isProProductLoading -> stringResource(R.string.pro_price_loading)
                else -> stringResource(R.string.pro_price_unavailable)
            },
            purchaseInProgress = uiState.isProPurchaseInProgress,
            onPurchase = onPurchase,
            onShowSupportOptions = if (supportOffers.isNotEmpty()) {
                { showSupportOptions = true }
            } else {
                null
            },
            onRestore = onRestore,
            onApplyCrimson = onApplyCrimson
        )
        Text(
            text = stringResource(R.string.settings_pro_included_title),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp)
        )
        ProFeatureRow(
            title = stringResource(R.string.settings_pro_feature_crimson_title),
            description = stringResource(R.string.settings_pro_feature_crimson_desc),
            active = uiState.isProUnlocked
        )
        ProFeatureRow(
            title = stringResource(R.string.settings_pro_feature_theme_manager_title),
            description = stringResource(R.string.settings_pro_feature_theme_manager_desc),
            active = uiState.isProUnlocked
        )
        ProFeatureRow(
            title = stringResource(R.string.settings_pro_feature_controls_manager_title),
            description = stringResource(R.string.settings_pro_feature_controls_manager_desc),
            active = uiState.isProUnlocked
        )
        ProFeatureRow(
            title = stringResource(R.string.settings_pro_feature_icon_title),
            description = stringResource(R.string.settings_pro_feature_icon_desc),
            active = uiState.isProUnlocked
        )
        ProFeatureRow(
            title = stringResource(R.string.settings_pro_feature_profile_title),
            description = stringResource(R.string.settings_pro_feature_profile_desc),
            active = uiState.isProUnlocked
        )
        ProFeatureRow(
            title = stringResource(R.string.settings_pro_feature_stats_title),
            description = stringResource(R.string.settings_pro_feature_stats_desc),
            active = uiState.isProUnlocked
        )
        ProFeatureRow(
            title = stringResource(R.string.settings_pro_feature_card_title),
            description = stringResource(R.string.settings_pro_feature_card_desc),
            active = uiState.isProUnlocked
        )
        ProFeatureRow(
            title = stringResource(R.string.settings_pro_feature_support_title),
            description = stringResource(R.string.settings_pro_feature_support_desc),
            active = uiState.isProUnlocked
        )
    }
}

@Composable
private fun ProStatusCard(
    isUnlocked: Boolean,
    price: String,
    purchaseInProgress: Boolean,
    onPurchase: () -> Unit,
    onShowSupportOptions: (() -> Unit)?,
    onRestore: () -> Unit,
    onApplyCrimson: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = neonShape(20.dp),
        color = if (isUnlocked) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f)
        },
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.68f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(neonShape(14.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(
                            if (isUnlocked) R.string.settings_pro_unlocked_title
                            else R.string.settings_pro_locked_title
                        ),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(
                            if (isUnlocked) R.string.settings_pro_unlocked_body
                            else R.string.settings_pro_locked_body
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ProMetaPill(
                    label = stringResource(R.string.settings_pro_status_label),
                    value = if (isUnlocked) stringResource(R.string.settings_pro_active) else stringResource(R.string.settings_pro_not_active),
                    modifier = Modifier.weight(1f)
                )
                ProMetaPill(
                    label = stringResource(
                        if (isUnlocked) R.string.settings_pro_purchase_label
                        else R.string.settings_pro_price_label
                    ),
                    value = price,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isUnlocked) {
                    Button(
                        onClick = onApplyCrimson,
                        modifier = Modifier.fillMaxWidth(),
                        shape = neonShape(16.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_pro_apply_theme),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onRestore,
                        modifier = Modifier.weight(1f),
                        shape = neonShape(16.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_pro_restore),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = onPurchase,
                        enabled = !purchaseInProgress,
                        modifier = Modifier.weight(1f),
                        shape = neonShape(16.dp)
                    ) {
                        Text(
                            text = stringResource(
                                if (purchaseInProgress) R.string.pro_purchase_busy
                                else R.string.settings_pro_buy
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (onShowSupportOptions != null) {
                TextButton(
                    onClick = onShowSupportOptions,
                    enabled = !purchaseInProgress,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.settings_pro_support_more),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ProMetaPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = neonShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ProFeatureRow(
    title: String,
    description: String,
    active: Boolean
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = neonShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(neonShape(12.dp))
                    .background(
                        if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        else MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun AboutNote(
    title: String,
    body: String,
    linkLabel: String? = null,
    linkUrl: String? = null,
    upstreamLinkLabel: String? = null,
    upstreamLinkUrl: String? = null
) {
    val context = LocalContext.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenHorizontalPadding, vertical = 4.dp),
        shape = neonShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            listOf(linkLabel to linkUrl, upstreamLinkLabel to upstreamLinkUrl).forEach { (label, url) ->
                if (!label.isNullOrBlank() && !url.isNullOrBlank()) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.primary,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier.clickable { openUriInChrome(context, url) }
                    )
                }
            }
        }
    }
}

private fun openUriInChrome(context: android.content.Context, url: String) {
    val uri = url.toUri()
    val chromeIntent = Intent(Intent.ACTION_VIEW, uri).apply {
        setPackage("com.android.chrome")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val fallbackIntent = Intent(Intent.ACTION_VIEW, uri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(chromeIntent)
    } catch (_: ActivityNotFoundException) {
        context.startActivity(fallbackIntent)
    }
}

private fun normalizeSettingsSearchToken(value: String): String {
    return value
        .lowercase()
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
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
                    modifier = Modifier.tvGamepadFocusableCard(
                        shape = neonShape(16.dp),
                        interactionSource = interactionSource,
                        addFocusTarget = false
                    ),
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
            modifier = Modifier.padding(horizontal = ScreenHorizontalPadding)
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
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f),
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        helpText?.let {
                            SettingHelpButton(
                                title = label,
                                description = it,
                                focusRequester = helpFocusRequester,
                                returnFocusRequester = itemFocusRequester
                            )
                        }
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

private data class SettingsSearchEntry(
    val tab: SettingsTab,
    val title: String,
    val summary: String,
    @StringRes val titleRes: Int
)

@Composable
private fun rememberSettingsSearchEntries(hasSecondaryDisplay: Boolean): List<SettingsSearchEntry> {
    @Composable
    fun entry(tab: SettingsTab, @StringRes titleRes: Int): SettingsSearchEntry {
        return SettingsSearchEntry(tab = tab, title = stringResource(titleRes), summary = tab.label(), titleRes = titleRes)
    }
    return listOfNotNull(
        entry(SettingsTab.Emulation, R.string.saturn_addon_cart),
        entry(SettingsTab.Emulation, R.string.sega_region),
        entry(SettingsTab.Emulation, R.string.flycast_opt_language_label),
        entry(SettingsTab.Graphics, R.string.saturn_cd_image_cache),
        entry(SettingsTab.Emulation, R.string.saturn_midsync),
        entry(SettingsTab.General, R.string.settings_language),
        entry(SettingsTab.General, R.string.settings_tv_interface),
        entry(SettingsTab.General, R.string.settings_theme),
        entry(SettingsTab.General, R.string.settings_theme_manager),
        entry(SettingsTab.Pro, R.string.settings_pro_title),
        entry(SettingsTab.Customization, R.string.settings_customization_background),
        entry(SettingsTab.Customization, R.string.settings_customization_grid_size),
        entry(SettingsTab.Customization, R.string.settings_customization_font),
        entry(SettingsTab.Customization, R.string.settings_customization_font_size),
        entry(SettingsTab.Customization, R.string.settings_customization_music_section),
        entry(SettingsTab.Customization, R.string.settings_customization_click_sound_section),
        entry(SettingsTab.Customization, R.string.settings_customization_menu_sound_section),
        entry(SettingsTab.Customization, R.string.settings_customization_touch_controls_style),
        entry(SettingsTab.Customization, R.string.settings_customization_drawer_style),
        entry(SettingsTab.Customization, R.string.settings_customization_touch_press_effect),
        entry(SettingsTab.GameMenu, R.string.game_menu_edge_handle),
        entry(SettingsTab.GameMenu, R.string.settings_game_menu_tabs_section),
        entry(SettingsTab.GameMenu, R.string.settings_game_menu_layout_section),
        entry(SettingsTab.GameMenu, R.string.settings_game_menu_session_sections),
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
        entry(SettingsTab.Controls, R.string.settings_overlay_opacity),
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
        entry(SettingsTab.Controls, R.string.settings_gyro_mode),
        entry(SettingsTab.Controls, R.string.settings_gyro_mode_light_gun),
        entry(SettingsTab.Controls, R.string.settings_gyro_stick),
        entry(SettingsTab.Controls, R.string.settings_arcade_device_player_1),
        entry(SettingsTab.Controls, R.string.settings_arcade_device_player_2),
        entry(SettingsTab.Controls, R.string.settings_light_gun_aim),
        entry(SettingsTab.Controls, R.string.settings_light_gun_cursor),
        entry(SettingsTab.Controls, R.string.settings_gyro_sensitivity),
        entry(SettingsTab.Controls, R.string.settings_gyro_smoothing),
        entry(SettingsTab.Controls, R.string.settings_gamepad_stick_deadzone),
        entry(SettingsTab.Controls, R.string.settings_gamepad_left_stick_sensitivity),
        entry(SettingsTab.Controls, R.string.settings_gamepad_right_stick_sensitivity),
        entry(SettingsTab.Controls, R.string.controls_remap_title),
        entry(SettingsTab.Controls, R.string.controls_floating_left_stick),
        entry(SettingsTab.Controls, R.string.controls_floating_right_stick),
        entry(SettingsTab.Controls, R.string.controls_touch_stick_deadzone),
        entry(SettingsTab.Controls, R.string.controls_touch_stick_response),
        entry(SettingsTab.Controls, R.string.controls_touch_stick_snap8),
        entry(SettingsTab.Controls, R.string.controls_overlay_auto_dim),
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
        entry(SettingsTab.Library, R.string.settings_fetch_boxart),
        entry(SettingsTab.Library, R.string.settings_clear_cover_cache),
        entry(SettingsTab.Library, R.string.settings_reset_custom_covers),
        entry(SettingsTab.Library, R.string.settings_backup_export_title),
        entry(SettingsTab.Library, R.string.settings_backup_restore_title),
        entry(SettingsTab.Library, R.string.drive_title),
        entry(SettingsTab.Graphics, R.string.settings_renderer),
        entry(SettingsTab.Graphics, R.string.settings_upscale),
        entry(SettingsTab.Graphics, R.string.settings_aspect_ratio),
        entry(SettingsTab.Graphics, R.string.settings_retroarch_shaders),
        entry(SettingsTab.Graphics, R.string.settings_shader_preset),
        entry(SettingsTab.Emulation, R.string.settings_show_fps),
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
    )
}

@Composable
private fun SettingsSearchResults(
    query: String,
    entries: List<SettingsSearchEntry>,
    onOpen: (SettingsTab) -> Unit
) {
    val normalizedQuery = remember(query) { normalizeSettingsSearchToken(query) }
    val filtered = remember(entries, normalizedQuery) {
        entries.filter { entry ->
            val haystack = normalizeSettingsSearchToken("${entry.title} ${entry.summary}")
            haystack.contains(normalizedQuery)
        }
    }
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
private fun GamepadBindingRow(
    title: String,
    value: String,
    autoLabel: String?,
    onBindClick: () -> Unit,
    onClearClick: (() -> Unit)?
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = neonShape(18.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = com.sbro.emucoreh.ui.common.LocalSettingItemInset.current)
            .gamepadFocusableCard(
                shape = shape,
                interactionSource = interactionSource,
                addFocusTarget = false
            ),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f),
        interactionSource = interactionSource,
        onClick = onBindClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(neonShape(12.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Gamepad,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    autoLabel?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            onClearClick?.let {
                TextButton(onClick = it) {
                    Text(stringResource(R.string.settings_gamepad_mapping_clear))
                }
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
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    helpText?.let {
                        SettingHelpButton(
                            title = title,
                            description = it,
                            focusRequester = helpFocusRequester,
                            returnFocusRequester = itemFocusRequester
                        )
                    }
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
private fun ActionItem(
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
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    helpText?.let {
                        SettingHelpButton(
                            title = title,
                            description = it,
                            focusRequester = helpFocusRequester,
                            returnFocusRequester = itemFocusRequester
                        )
                    }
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
    val interactionSource = remember { MutableInteractionSource() }
    val context = LocalContext.current
    val tvUiEnabled = LocalTvUiEnvironment.current.enabled
    val itemFocusRequester = remember { FocusRequester() }
    val helpFocusRequester = remember { FocusRequester() }
    val resetToast = stringResource(R.string.settings_reset_to_default_toast)

    LaunchedEffect(value) {
        sliderValue = value
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = com.sbro.emucoreh.ui.common.LocalSettingItemInset.current)
            .then(
                if (tvUiEnabled && helpText != null) {
                    Modifier
                        .focusRequester(itemFocusRequester)
                        .focusProperties { right = helpFocusRequester }
                } else {
                    Modifier
                }
            )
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
                        Text(
                            text = title,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    helpText?.let {
                        SettingHelpButton(
                            title = title,
                            description = it,
                            focusRequester = helpFocusRequester,
                            returnFocusRequester = itemFocusRequester
                        )
                    }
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
                    Column(modifier = Modifier.fillMaxSize()) {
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
    LazyColumn(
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
        LazyColumn(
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
private fun SideArtworkPicker(
    title: String,
    options: List<Pair<Int, String>>,
    selectedValue: Int,
    revision: Int,
    onSelect: (Int) -> Unit,
    helpText: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            SettingHelpButton(title = title, description = helpText)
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
    val tvUiEnabled = LocalTvUiEnvironment.current.enabled
    val titleFocusRequester = remember { FocusRequester() }
    val helpFocusRequester = remember { FocusRequester() }
    val resetToast = stringResource(R.string.settings_reset_to_default_toast)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .then(
                    if (tvUiEnabled && helpText != null) {
                        Modifier
                            .focusRequester(titleFocusRequester)
                            .focusProperties { right = helpFocusRequester }
                    } else {
                        Modifier
                    }
                )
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
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            helpText?.let {
                SettingHelpButton(
                    title = title,
                    description = it,
                    focusRequester = helpFocusRequester,
                    returnFocusRequester = titleFocusRequester
                )
            }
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
                    modifier = Modifier.tvGamepadFocusableCard(
                        shape = neonShape(16.dp),
                        interactionSource = optionInteractionSource,
                        addFocusTarget = false
                    ),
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
    options: List<FlycastCoreOptions.Option>,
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
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .then(
                    if (tvUiEnabled && helpText != null) {
                        Modifier
                            .focusRequester(titleFocusRequester)
                            .focusProperties { right = helpFocusRequester }
                    } else {
                        Modifier
                    }
                )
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
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            helpText?.let {
                SettingHelpButton(
                    title = title,
                    description = it,
                    focusRequester = helpFocusRequester,
                    returnFocusRequester = titleFocusRequester
                )
            }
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
                    modifier = Modifier.tvGamepadFocusableCard(
                        shape = neonShape(16.dp),
                        interactionSource = optionInteractionSource,
                        addFocusTarget = false
                    ),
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
private fun BitmaskChoiceSection(
    title: String,
    options: List<Pair<Int, String>>,
    selectedMask: Int,
    onToggle: (Int) -> Unit,
    helpText: String? = null,
    onResetToDefault: (() -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val context = LocalContext.current
    val tvUiEnabled = LocalTvUiEnvironment.current.enabled
    val titleFocusRequester = remember { FocusRequester() }
    val helpFocusRequester = remember { FocusRequester() }
    val resetToast = stringResource(R.string.settings_reset_to_default_toast)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .then(
                    if (tvUiEnabled && helpText != null) {
                        Modifier
                            .focusRequester(titleFocusRequester)
                            .focusProperties { right = helpFocusRequester }
                    } else {
                        Modifier
                    }
                )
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
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            helpText?.let {
                SettingHelpButton(
                    title = title,
                    description = it,
                    focusRequester = helpFocusRequester,
                    returnFocusRequester = titleFocusRequester
                )
            }
        }
        FadingLazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .tvFocusGroup(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(options) { (metric, label) ->
                val optionInteractionSource = remember { MutableInteractionSource() }
                FilterChip(
                    modifier = Modifier.tvGamepadFocusableCard(
                        shape = neonShape(16.dp),
                        interactionSource = optionInteractionSource,
                        addFocusTarget = false
                    ),
                    shape = neonChipShape(),
                    selected = PerformanceOverlayMetrics.isEnabled(selectedMask, metric),
                    onClick = { onToggle(metric) },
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
private fun touchHapticsPresetOptions(): List<Pair<Int, String>> = listOf(
    AppPreferences.TOUCH_HAPTICS_PRESET_SOFT to stringResource(R.string.settings_touch_haptics_preset_soft),
    AppPreferences.TOUCH_HAPTICS_PRESET_BALANCED to stringResource(R.string.settings_touch_haptics_preset_balanced),
    AppPreferences.TOUCH_HAPTICS_PRESET_CRISP to stringResource(R.string.settings_touch_haptics_preset_crisp),
    AppPreferences.TOUCH_HAPTICS_PRESET_STRONG to stringResource(R.string.settings_touch_haptics_preset_strong)
)

@Composable
private fun gyroModeOptions(stickTarget: Int = AppPreferences.GYRO_STICK_RIGHT): List<Pair<Int, String>> = listOf(
    AppPreferences.GYRO_MODE_OFF to stringResource(R.string.settings_gyro_off),
    AppPreferences.GYRO_MODE_AIM to stringResource(
        if (stickTarget == AppPreferences.GYRO_STICK_LEFT) R.string.settings_gyro_aim_left else R.string.settings_gyro_aim
    ),
    AppPreferences.GYRO_MODE_STEERING to stringResource(R.string.settings_gyro_steering),
    AppPreferences.GYRO_MODE_LIGHT_GUN to stringResource(R.string.settings_gyro_mode_light_gun)
)

@Composable
private fun fpsOverlayCornerOptions(): List<Pair<Int, String>> = listOf(
    AppPreferences.FPS_OVERLAY_CORNER_TOP_LEFT to stringResource(R.string.settings_fps_overlay_corner_top_left),
    AppPreferences.FPS_OVERLAY_CORNER_TOP_RIGHT to stringResource(R.string.settings_fps_overlay_corner_top_right),
    AppPreferences.FPS_OVERLAY_CORNER_BOTTOM_LEFT to stringResource(R.string.settings_fps_overlay_corner_bottom_left),
    AppPreferences.FPS_OVERLAY_CORNER_BOTTOM_RIGHT to stringResource(R.string.settings_fps_overlay_corner_bottom_right)
)

@Composable
private fun fpsOverlayMetricOptions(): List<Pair<Int, String>> = listOf(
    PerformanceOverlayMetrics.VERSION to stringResource(R.string.settings_fps_metric_version),
    PerformanceOverlayMetrics.FPS to stringResource(R.string.settings_fps_metric_fps),
    PerformanceOverlayMetrics.SPEED to stringResource(R.string.settings_fps_metric_speed),
    PerformanceOverlayMetrics.RENDERER to stringResource(R.string.settings_fps_metric_renderer),
    PerformanceOverlayMetrics.FRAME_TIME to stringResource(R.string.settings_fps_metric_frame_time),
    PerformanceOverlayMetrics.RESOLUTION to stringResource(R.string.settings_fps_metric_resolution),
    PerformanceOverlayMetrics.HOST_CPU to stringResource(R.string.settings_fps_metric_host_cpu),
    PerformanceOverlayMetrics.AUDIO to stringResource(R.string.settings_fps_metric_audio)
)

@Composable
private fun gamepadPlayerLabel(padIndex: Int): String {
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
        modifier = Modifier.tvGamepadFocusableCard(
            shape = neonShape(16.dp),
            interactionSource = interactionSource,
            addFocusTarget = false
        ),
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontalSystemBarPadding)
            .verticalScroll(rememberScrollState())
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
                    onClick = { viewModel.setLanguage(option.tag) }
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
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = neonShape(20.dp)
    Surface(
        modifier = Modifier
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

@Composable
private fun SettingsTab.label(): String {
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

private fun SettingsTab.icon(): ImageVector {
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

private fun String.toSettingsTab(): SettingsTab {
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

/** Negative dead zone, anti-dead zone and response curve for each gamepad stick. */
@Composable
private fun GamepadStickTuningRows(uiState: SettingsUiState, defaults: SettingsSnapshot, viewModel: SettingsViewModel) {
    SliderItem(
        icon = Icons.Rounded.Tune,
        title = stringResource(R.string.settings_gamepad_left_stick_negative_deadzone),
        subtitle = "${uiState.gamepadLeftStickNegativeDeadzone}%",
        value = uiState.gamepadLeftStickNegativeDeadzone.toFloat(),
        range = 0f..AppPreferences.GAMEPAD_STICK_NEGATIVE_DEADZONE_MAX.toFloat(),
        steps = AppPreferences.GAMEPAD_STICK_NEGATIVE_DEADZONE_MAX - 1,
        onValueChange = { viewModel.setGamepadLeftStickNegativeDeadzone(it.roundToInt()) },
        helpText = stringResource(R.string.settings_help_gamepad_stick_negative_deadzone),
        onResetToDefault = { viewModel.setGamepadLeftStickNegativeDeadzone(defaults.gamepadLeftStickNegativeDeadzone) }
    )
    SliderItem(
        icon = Icons.Rounded.Tune,
        title = stringResource(R.string.settings_gamepad_right_stick_negative_deadzone),
        subtitle = "${uiState.gamepadRightStickNegativeDeadzone}%",
        value = uiState.gamepadRightStickNegativeDeadzone.toFloat(),
        range = 0f..AppPreferences.GAMEPAD_STICK_NEGATIVE_DEADZONE_MAX.toFloat(),
        steps = AppPreferences.GAMEPAD_STICK_NEGATIVE_DEADZONE_MAX - 1,
        onValueChange = { viewModel.setGamepadRightStickNegativeDeadzone(it.roundToInt()) },
        helpText = stringResource(R.string.settings_help_gamepad_stick_negative_deadzone),
        onResetToDefault = { viewModel.setGamepadRightStickNegativeDeadzone(defaults.gamepadRightStickNegativeDeadzone) }
    )
    SliderItem(
        icon = Icons.Rounded.Tune,
        title = stringResource(R.string.settings_gamepad_left_stick_anti_deadzone),
        subtitle = "${uiState.gamepadLeftStickAntiDeadzone}%",
        value = uiState.gamepadLeftStickAntiDeadzone.toFloat(),
        range = 0f..AppPreferences.GAMEPAD_STICK_ANTI_DEADZONE_MAX.toFloat(),
        steps = AppPreferences.GAMEPAD_STICK_ANTI_DEADZONE_MAX - 1,
        onValueChange = { viewModel.setGamepadLeftStickAntiDeadzone(it.roundToInt()) },
        helpText = stringResource(R.string.settings_help_gamepad_stick_anti_deadzone),
        onResetToDefault = { viewModel.setGamepadLeftStickAntiDeadzone(defaults.gamepadLeftStickAntiDeadzone) }
    )
    SliderItem(
        icon = Icons.Rounded.Tune,
        title = stringResource(R.string.settings_gamepad_right_stick_anti_deadzone),
        subtitle = "${uiState.gamepadRightStickAntiDeadzone}%",
        value = uiState.gamepadRightStickAntiDeadzone.toFloat(),
        range = 0f..AppPreferences.GAMEPAD_STICK_ANTI_DEADZONE_MAX.toFloat(),
        steps = AppPreferences.GAMEPAD_STICK_ANTI_DEADZONE_MAX - 1,
        onValueChange = { viewModel.setGamepadRightStickAntiDeadzone(it.roundToInt()) },
        helpText = stringResource(R.string.settings_help_gamepad_stick_anti_deadzone),
        onResetToDefault = { viewModel.setGamepadRightStickAntiDeadzone(defaults.gamepadRightStickAntiDeadzone) }
    )
    SliderItem(
        icon = Icons.Rounded.Gamepad,
        title = stringResource(R.string.settings_gamepad_left_stick_curve),
        subtitle = "${uiState.gamepadLeftStickCurve}%",
        value = uiState.gamepadLeftStickCurve.toFloat(),
        range = AppPreferences.GAMEPAD_STICK_CURVE_MIN.toFloat()..AppPreferences.GAMEPAD_STICK_CURVE_MAX.toFloat(),
        steps = AppPreferences.GAMEPAD_STICK_CURVE_MAX - AppPreferences.GAMEPAD_STICK_CURVE_MIN - 1,
        onValueChange = { viewModel.setGamepadLeftStickCurve(it.roundToInt()) },
        helpText = stringResource(R.string.settings_help_gamepad_stick_curve),
        onResetToDefault = { viewModel.setGamepadLeftStickCurve(defaults.gamepadLeftStickCurve) }
    )
    SliderItem(
        icon = Icons.Rounded.Gamepad,
        title = stringResource(R.string.settings_gamepad_right_stick_curve),
        subtitle = "${uiState.gamepadRightStickCurve}%",
        value = uiState.gamepadRightStickCurve.toFloat(),
        range = AppPreferences.GAMEPAD_STICK_CURVE_MIN.toFloat()..AppPreferences.GAMEPAD_STICK_CURVE_MAX.toFloat(),
        steps = AppPreferences.GAMEPAD_STICK_CURVE_MAX - AppPreferences.GAMEPAD_STICK_CURVE_MIN - 1,
        onValueChange = { viewModel.setGamepadRightStickCurve(it.roundToInt()) },
        helpText = stringResource(R.string.settings_help_gamepad_stick_curve),
        onResetToDefault = { viewModel.setGamepadRightStickCurve(defaults.gamepadRightStickCurve) }
    )
}
