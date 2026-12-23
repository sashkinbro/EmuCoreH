package com.sbro.emucoreh.ui.settings

import kotlinx.coroutines.flow.Flow
import androidx.compose.runtime.Immutable
import android.app.Application
import android.app.Activity
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sbro.emucoreh.BuildConfig
import com.sbro.emucoreh.core.AndroidTouchHaptics
import com.sbro.emucoreh.core.AudioDefaults
import com.sbro.emucoreh.core.AppUpdateRelease
import com.sbro.emucoreh.core.AppUpdateRepository
import com.sbro.emucoreh.core.BiosImport
import com.sbro.emucoreh.core.EmulatorBridge
import com.sbro.emucoreh.core.EmulatorDataLocation
import com.sbro.emucoreh.core.EmulatorStorage
import com.sbro.emucoreh.core.FlycastCoreOptions
import com.sbro.emucoreh.core.GpuDriverManager
import com.sbro.emucoreh.core.GpuDriverCatalogRepository
import com.sbro.emucoreh.core.InstalledGpuDriver
import com.sbro.emucoreh.core.RemoteGpuDriver
import com.sbro.emucoreh.core.vendor
import com.sbro.emucoreh.core.GpuHardwareProfiles
import com.sbro.emucoreh.core.RendererDefaults
import com.sbro.emucoreh.core.GamepadManager
import com.sbro.emucoreh.core.NativeApp
import com.sbro.emucoreh.core.ProProductOffer
import com.sbro.emucoreh.core.ProPurchaseManager
import com.sbro.emucoreh.core.ProPurchaseTier
import com.sbro.emucoreh.core.StorageAccess
import com.sbro.emucoreh.core.TvInterfaceMode
import com.sbro.emucoreh.core.UPSCALE_DEFAULT
import com.sbro.emucoreh.core.normalizeUpscale
import com.sbro.emucoreh.data.AppPreferences
import com.sbro.emucoreh.data.DisplayCrop
import com.sbro.emucoreh.data.AppFontChoice
import com.sbro.emucoreh.data.HomeBackgroundRepository
import com.sbro.emucoreh.data.HomeBackgroundPreset
import com.sbro.emucoreh.data.HomeBackgroundType
import com.sbro.emucoreh.data.EmulationSideArtwork
import com.sbro.emucoreh.data.EmulationSideArtworkRepository
import com.sbro.emucoreh.data.RetroArchShaderPreset
import com.sbro.emucoreh.data.RetroArchShaderRepository
import com.sbro.emucoreh.data.ShaderPackInstallProgress
import com.sbro.emucoreh.data.ShaderPackInstallStage
import com.sbro.emucoreh.data.TouchControlVisualStyle
import com.sbro.emucoreh.data.TouchControlPressEffect
import com.sbro.emucoreh.data.GameMenuLayoutStyle
import com.sbro.emucoreh.data.DrawerVisualStyle
import com.sbro.emucoreh.data.DrawerItemId
import com.sbro.emucoreh.data.GameMenuTabId
import com.sbro.emucoreh.data.GameMenuSectionId
import com.sbro.emucoreh.data.DefaultGameMenuTabOrder
import com.sbro.emucoreh.data.DefaultGameMenuSectionOrder
import com.sbro.emucoreh.data.AppPreferences.Companion.FPS_OVERLAY_MODE_DETAILED
import com.sbro.emucoreh.data.CoverArtRepository
import com.sbro.emucoreh.data.CoverCacheClearResult
import com.sbro.emucoreh.data.CustomFontRepository
import com.sbro.emucoreh.data.UiSoundKind
import com.sbro.emucoreh.data.UiSoundRepository
import com.sbro.emucoreh.data.UiSoundSettings
import com.sbro.emucoreh.data.CustomGameCoverRepository
import com.sbro.emucoreh.data.CustomThemeConfig
import com.sbro.emucoreh.data.CustomThemeLibrary
import com.sbro.emucoreh.data.CustomTouchControlLibrary
import com.sbro.emucoreh.data.SettingsSnapshot
import com.sbro.emucoreh.data.PerformanceOverlayMetrics
import com.sbro.emucoreh.ui.common.clearCoverImageMemoryCache
import com.sbro.emucoreh.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class SettingsUiState(
    val isLoaded: Boolean = false,
    val showMediatekCompatibilityNotice: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val isProUnlocked: Boolean = false,
    val proPrice: String? = null,
    val proProducts: List<ProProductOffer> = emptyList(),
    val ownedProProductIds: Set<String> = emptySet(),
    val isProPurchaseStatusVerified: Boolean = false,
    val isProProductLoading: Boolean = false,
    val isProProductAvailable: Boolean = false,
    val isProPurchaseInProgress: Boolean = false,
    val proPurchaseMessageResId: Int? = null,
    val customTheme: CustomThemeConfig = CustomThemeConfig.Default,
    val customThemeLibrary: CustomThemeLibrary = CustomThemeLibrary.Empty,
    val customTouchControls: CustomTouchControlLibrary = CustomTouchControlLibrary.Empty,
    val appFontChoice: AppFontChoice = AppFontChoice.SYSTEM,
    val appFontScale: Float = AppPreferences.DEFAULT_APP_FONT_SCALE,
    val customFontName: String? = null,
    val customFontRevision: Int = 0,
    val uiSounds: UiSoundSettings = UiSoundSettings(),
    val homeGridScale: Float = AppPreferences.DEFAULT_HOME_GRID_SCALE,
    val homeBackgroundType: HomeBackgroundType = HomeBackgroundType.NONE,
    val homeBackgroundPreset: HomeBackgroundPreset = HomeBackgroundPreset.OLYMPUS,
    val homeBackgroundRevision: Int = 0,
    val homeBackgroundDim: Int = AppPreferences.DEFAULT_HOME_BACKGROUND_DIM,
    val emulationSideArtwork: EmulationSideArtwork = EmulationSideArtwork.NONE,
    val emulationSideArtworkRevision: Int = 0,
    val emulationSideArtworkDim: Int = AppPreferences.DEFAULT_EMULATION_SIDE_ARTWORK_DIM,
    val isSideArtworkImporting: Boolean = false,
    val shaderChainEnabled: Boolean = false,
    val shaderChainPreset: String = "",
    val shaderPresets: List<RetroArchShaderPreset> = emptyList(),
    val isShaderPackInstalled: Boolean = false,
    val isShaderPackBusy: Boolean = false,
    val shaderPackProgress: ShaderPackInstallProgress? = null,
    val shaderPackMessageResId: Int? = null,
    val touchControlVisualStyle: TouchControlVisualStyle = TouchControlVisualStyle.CLASSIC,
    val touchControlPressEffect: TouchControlPressEffect = TouchControlPressEffect.GROW,
    val gameMenuLayoutStyle: GameMenuLayoutStyle = GameMenuLayoutStyle.SIDEBAR,
    val drawerVisualStyle: DrawerVisualStyle = DrawerVisualStyle.CLASSIC,
    val hiddenDrawerItems: Set<DrawerItemId> = emptySet(),
    val gameMenuTabOrder: List<GameMenuTabId> = DefaultGameMenuTabOrder,
    val hiddenGameMenuTabs: Set<GameMenuTabId> = emptySet(),
    val gameMenuSectionOrder: List<GameMenuSectionId> = DefaultGameMenuSectionOrder,
    val hiddenGameMenuSections: Set<GameMenuSectionId> = emptySet(),
    val isBackgroundImporting: Boolean = false,
    val customizationMessageResId: Int? = null,
    val languageTag: String? = null,
    val tvInterfaceMode: TvInterfaceMode = TvInterfaceMode.AUTO,
    val renderer: Int = RendererDefaults.defaultForHardware(),
    val model3Renderer: Int = RendererDefaults.MODEL3_DEFAULT,
    val customDriverPath: String? = null,
    val gpuDriverType: Int = 0,
    val installedGpuDrivers: List<InstalledGpuDriver> = emptyList(),
    val remoteGpuDrivers: List<RemoteGpuDriver> = emptyList(),
    val gpuDriverCatalogLoading: Boolean = false,
    val gpuDriverCatalogError: String? = null,
    val gpuDriverDownloads: Map<String, Float> = emptyMap(),
    val upscaleMultiplier: Float = UPSCALE_DEFAULT,
    val aspectRatio: Int = 1,
    val localMultiplayerMode: Int = AppPreferences.LOCAL_MULTIPLAYER_OFF,
    val displayCrop: DisplayCrop = DisplayCrop.None,
    val audioVolume: Int = AudioDefaults.VOLUME_DEFAULT,
    val audioMuted: Boolean = false,
    val audioOutputLatencyMs: Int = AudioDefaults.OUTPUT_LATENCY_MS_DEFAULT,
    val audioMinimalOutputLatency: Boolean = AudioDefaults.MINIMAL_OUTPUT_LATENCY_DEFAULT,
    val padVibration: Boolean = true,
    val padVibrationStrength: Int = AppPreferences.DEFAULT_PAD_VIBRATION_STRENGTH,
    val padVibrationFallback: Boolean = true,
    val showFps: Boolean = true,
    val fpsOverlayMode: Int = FPS_OVERLAY_MODE_DETAILED,
    val fpsOverlayCorner: Int = AppPreferences.FPS_OVERLAY_CORNER_TOP_RIGHT,
    val fpsOverlayScale: Int = AppPreferences.DEFAULT_FPS_OVERLAY_SCALE,
    val fpsOverlayMetrics: Int = PerformanceOverlayMetrics.DEFAULT,
    val confirmSaveLoadActions: Boolean = true,
    val backButtonExitsGame: Boolean = false,
    val compactControls: Boolean = true,
    val keepScreenOn: Boolean = true,
    val respectDisplayCutout: Boolean = false,
    val showRecentGames: Boolean = true,
    val showHomeSearch: Boolean = false,
    val showDebugOptions: Boolean = false,
    val profilerLogcat: Boolean = false,
    val preferEnglishGameTitles: Boolean = false,
    val biosPath: String? = null,
    val biosPaths: List<String> = emptyList(),
    val gamePath: String? = null,
    val gamePaths: List<String> = emptyList(),
    val emulatorDataPath: String? = null,
    val sdCardDataPath: String? = null,
    val fetchBoxart: Boolean = true,
    val coverArtStyle: Int = AppPreferences.COVER_ART_STYLE_3D,
    val biosValid: Boolean = false,
    val setupComplete: Boolean = false,
    val appVersion: String = BuildConfig.VERSION_NAME,
    val coreName: String = "Flycast",
    val coreVersion: String = "",
    // Overlay
    val overlayScale: Int = 100,
    val overlayOpacity: Int = AppPreferences.DEFAULT_OVERLAY_OPACITY,
    val overlayShow: Boolean = true,
    val racingMode: Boolean = false,
    val stickyButtons: Set<String> = emptySet(),
    val touchscreenRightStick: Boolean = AppPreferences.DEFAULT_TOUCHSCREEN_RIGHT_STICK,
    val touchscreenRightStickSensitivity: Int = AppPreferences.DEFAULT_TOUCHSCREEN_RIGHT_STICK_SENSITIVITY,
    val touchHaptics: Boolean = false,
    val touchHapticsPreset: Int = AppPreferences.DEFAULT_TOUCH_HAPTICS_PRESET,
    val touchHapticsStrength: Int = AppPreferences.DEFAULT_TOUCH_HAPTICS_STRENGTH,
    val gyroMode: Int = AppPreferences.GYRO_MODE_OFF,
    val gyroStickTarget: Int = 0,
    val lightGunAimSource: Int = 0,
    val lightGunCursorEnabled: Boolean = true,
    val arcadeDevice1: Int = 0,
    val arcadeDevice2: Int = 0,
    val gyroSensitivity: Int = AppPreferences.DEFAULT_GYRO_SENSITIVITY,
    val gyroSmoothing: Int = AppPreferences.DEFAULT_GYRO_SMOOTHING,
    val gyroInvertX: Boolean = false,
    val gyroInvertY: Boolean = false,
    val leftStickSensitivity: Int = AppPreferences.DEFAULT_STICK_SENSITIVITY,
    val rightStickSensitivity: Int = AppPreferences.DEFAULT_STICK_SENSITIVITY,
    val invertLeftStick: Boolean = false,
    val invertRightStick: Boolean = false,
    val invertLeftStickHorizontal: Boolean = false,
    val invertRightStickHorizontal: Boolean = false,
    // Gamepad
    val enableAutoGamepad: Boolean = true,
    val preferExternalGamepadPlayerOne: Boolean = AppPreferences.DEFAULT_PREFER_EXTERNAL_GAMEPAD_PLAYER_ONE,
    val hideOverlayOnGamepad: Boolean = true,
    val gamepadSticks: com.sbro.emucoreh.data.GamepadStickTuning = com.sbro.emucoreh.data.GamepadStickTuning(),
    val gamepadRightStickUpToR2: Boolean = false,
    val gamepadRightStickDownToL2: Boolean = false,
    val gamepadButtonHaptics: Boolean = false,
    val pressureModifierAmount: Int = AppPreferences.DEFAULT_PRESSURE_MODIFIER_AMOUNT,
    val gamepadBindings: Map<String, Int> = emptyMap(),
    val gamepadBindingsByPad: Map<Int, Map<String, Int>> = emptyMap(),
    val gamepadArcadeBindingsByPad: Map<Int, Map<String, Int>> = emptyMap(),
    val appUpdate: AppUpdateUiState = AppUpdateUiState(),
    val frameLimitEnabled: Boolean = true,
    val floatingQuickActionsEnabled: Boolean = false,
    val vSyncEnabled: Boolean = false,
    val fastForwardSpeed: Float = AppPreferences.DEFAULT_FAST_FORWARD_SPEED,
    val targetFps: Int = 0,
    val ntscFramerate: Float = AppPreferences.DEFAULT_NTSC_FRAMERATE,
    val palFramerate: Float = AppPreferences.DEFAULT_PAL_FRAMERATE,
) {
    // Derived views over gamepadSticks; grouping keeps this data class below the DEX limit of
    // 255 parameters for its generated copy$default method.
    val gamepadStickDeadzone: Int get() = gamepadSticks.stickDeadzone
    val gamepadLeftStickSensitivity: Int get() = gamepadSticks.leftStickSensitivity
    val gamepadRightStickSensitivity: Int get() = gamepadSticks.rightStickSensitivity
    val gamepadLeftStickNegativeDeadzone: Int get() = gamepadSticks.leftStickNegativeDeadzone
    val gamepadRightStickNegativeDeadzone: Int get() = gamepadSticks.rightStickNegativeDeadzone
    val gamepadLeftStickAntiDeadzone: Int get() = gamepadSticks.leftStickAntiDeadzone
    val gamepadRightStickAntiDeadzone: Int get() = gamepadSticks.rightStickAntiDeadzone
    val gamepadLeftStickCurve: Int get() = gamepadSticks.leftStickCurve
    val gamepadRightStickCurve: Int get() = gamepadSticks.rightStickCurve
}

data class AppUpdateUiState(
    val releaseHistory: List<AppUpdateRelease> = emptyList(),
    val historyLoading: Boolean = false,
    val historyErrorMessage: String? = null
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = AppPreferences(application)
    private val gpuDriverManager = GpuDriverManager(application)
    private val gpuDriverCatalogRepository = GpuDriverCatalogRepository(application)
    private val customFontRepository = CustomFontRepository(application)
    private val uiSoundRepository = UiSoundRepository(application)
    private val homeBackgroundRepository = HomeBackgroundRepository(application)
    private val emulationSideArtworkRepository = EmulationSideArtworkRepository(application)
    private val retroArchShaderRepository = RetroArchShaderRepository(application)
    private val appUpdateRepository = AppUpdateRepository(application)
    private val proPurchaseManager = ProPurchaseManager.getInstance(application)
    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()
    val orientationLock: StateFlow<Int> = preferences.orientationLock
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppPreferences.ORIENTATION_LOCK_AUTO)
    val emulationAllowsBothOrientations: StateFlow<Boolean> = preferences.emulationAllowsBothOrientations
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    private var mediatekCompatibilityNoticeChecked = false

    init {
        initializeAboutInfo()
        refreshInstalledGpuDrivers()
        refreshShaderPresets()
        viewModelScope.launch {
            preferences.settingsSnapshot.collect { snapshot ->
                applySettingsSnapshot(snapshot)
            }
        }
        viewModelScope.launch {
            preferences.biosPaths.distinctUntilChanged().collect { paths ->
                val biosValid = withContext(Dispatchers.IO) {
                    BiosImport.restoreSelections(getApplication(), paths)
                    BiosImport.hasAnyBios(getApplication())
                }
                _uiState.update { it.copy(
                    biosPath = paths.lastOrNull(),
                    biosPaths = paths,
                    biosValid = biosValid
                ) }
            }
        }
        refreshEmulatorDataLocations()

        viewModelScope.launch {
            proPurchaseManager.state.collect { proState ->
                _uiState.update { it.copy(
                    isProUnlocked = proState.isProUnlocked,
                    proPrice = proState.productPrice,
                    proProducts = proState.products,
                    ownedProProductIds = proState.ownedProductIds,
                    isProPurchaseStatusVerified = proState.isPurchaseStatusVerified,
                    isProProductLoading = proState.isProductLoading,
                    isProProductAvailable = proState.isProductAvailable,
                    isProPurchaseInProgress = proState.isPurchaseInProgress,
                    proPurchaseMessageResId = proState.messageResId
                ) }
            }
        }
    }

    private fun initializeAboutInfo() {
        val application = getApplication<Application>()
        val appVersion = runCatching {
            application.packageManager.getPackageInfo(application.packageName, 0).versionName
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME
        val coreName = NativeApp.getCoreName().orEmpty().ifBlank { "Flycast" }
        val coreVersion = NativeApp.getCoreVersion().orEmpty()
        _uiState.update { it.copy(
            appVersion = appVersion,
            coreName = coreName,
            coreVersion = coreVersion
        ) }
    }

    private fun applySettingsSnapshot(snapshot: SettingsSnapshot) {
        _uiState.update { it.copy(
            isLoaded = true,
            themeMode = snapshot.themeMode,
            customTheme = snapshot.customTheme,
            customThemeLibrary = snapshot.customThemeLibrary,
            customTouchControls = snapshot.customTouchControls,
            appFontChoice = snapshot.appFontChoice,
            appFontScale = snapshot.appFontScale,
            customFontName = snapshot.customFontName,
            customFontRevision = snapshot.customFontRevision,
            uiSounds = snapshot.uiSounds,
            homeGridScale = snapshot.homeGridScale,
            homeBackgroundType = snapshot.homeBackgroundType,
            homeBackgroundPreset = snapshot.homeBackgroundPreset,
            homeBackgroundRevision = snapshot.homeBackgroundRevision,
            homeBackgroundDim = snapshot.homeBackgroundDim,
            emulationSideArtwork = snapshot.emulationSideArtwork,
            emulationSideArtworkRevision = snapshot.emulationSideArtworkRevision,
            emulationSideArtworkDim = snapshot.emulationSideArtworkDim,
            shaderChainEnabled = snapshot.shaderChainEnabled,
            shaderChainPreset = snapshot.shaderChainPreset,
            touchControlVisualStyle = snapshot.touchControlVisualStyle,
            touchControlPressEffect = snapshot.touchControlPressEffect,
            gameMenuLayoutStyle = snapshot.gameMenuLayoutStyle,
            drawerVisualStyle = snapshot.drawerVisualStyle,
            hiddenDrawerItems = snapshot.hiddenDrawerItems,
            gameMenuTabOrder = snapshot.gameMenuTabOrder,
            hiddenGameMenuTabs = snapshot.hiddenGameMenuTabs,
            gameMenuSectionOrder = snapshot.gameMenuSectionOrder,
            hiddenGameMenuSections = snapshot.hiddenGameMenuSections,
            languageTag = snapshot.languageTag,
            tvInterfaceMode = snapshot.tvInterfaceMode,
            renderer = snapshot.renderer,
            model3Renderer = snapshot.model3Renderer,
            customDriverPath = snapshot.customDriverPath,
            gpuDriverType = if (snapshot.customDriverPath == null) 0 else 1,
            upscaleMultiplier = snapshot.upscaleMultiplier,
            aspectRatio = snapshot.aspectRatio,
            localMultiplayerMode = snapshot.localMultiplayerMode,
            displayCrop = snapshot.displayCrop,
            audioVolume = snapshot.audioVolume,
            audioMuted = snapshot.audioMuted,
            audioOutputLatencyMs = snapshot.audioOutputLatencyMs,
            audioMinimalOutputLatency = snapshot.audioMinimalOutputLatency,
            padVibration = snapshot.padVibration,
            padVibrationStrength = snapshot.padVibrationStrength,
            padVibrationFallback = snapshot.padVibrationFallback,
            showFps = snapshot.showFps,
            fpsOverlayMode = snapshot.fpsOverlayMode,
            fpsOverlayCorner = snapshot.fpsOverlayCorner,
            fpsOverlayScale = snapshot.fpsOverlayScale,
            fpsOverlayMetrics = snapshot.fpsOverlayMetrics,
            confirmSaveLoadActions = snapshot.confirmSaveLoadActions,
            backButtonExitsGame = snapshot.backButtonExitsGame,
            compactControls = snapshot.compactControls,
            keepScreenOn = snapshot.keepScreenOn,
            respectDisplayCutout = snapshot.respectDisplayCutout,
            showRecentGames = snapshot.showRecentGames,
            showHomeSearch = snapshot.showHomeSearch,
            showDebugOptions = snapshot.showDebugOptions,
            profilerLogcat = snapshot.profilerLogcat,
            preferEnglishGameTitles = snapshot.preferEnglishGameTitles,
            biosPath = snapshot.biosPath,
            biosPaths = snapshot.biosPaths,
            gamePath = snapshot.gamePath,
            gamePaths = snapshot.gamePaths,
            emulatorDataPath = snapshot.emulatorDataPath,
            fetchBoxart = snapshot.fetchBoxart,
            coverArtStyle = snapshot.coverArtStyle,
            setupComplete = snapshot.setupComplete,
            overlayScale = snapshot.overlayScale,
            overlayOpacity = snapshot.overlayOpacity,
            overlayShow = snapshot.overlayShow,
            racingMode = snapshot.racingMode,
            stickyButtons = snapshot.stickyButtons,
            touchscreenRightStick = snapshot.touchscreenRightStick,
            touchscreenRightStickSensitivity = snapshot.touchscreenRightStickSensitivity,
            touchHaptics = snapshot.touchHaptics,
            touchHapticsPreset = snapshot.touchHapticsPreset,
            touchHapticsStrength = snapshot.touchHapticsStrength,
            gyroMode = snapshot.gyroMode,
            gyroStickTarget = snapshot.gyroStickTarget,
            lightGunAimSource = snapshot.lightGunAimSource,
            lightGunCursorEnabled = snapshot.lightGunCursorEnabled,
            arcadeDevice1 = snapshot.arcadeDevice1,
            arcadeDevice2 = snapshot.arcadeDevice2,
            gyroSensitivity = snapshot.gyroSensitivity,
            gyroSmoothing = snapshot.gyroSmoothing,
            gyroInvertX = snapshot.gyroInvertX,
            gyroInvertY = snapshot.gyroInvertY,
            leftStickSensitivity = snapshot.leftStickSensitivity,
            rightStickSensitivity = snapshot.rightStickSensitivity,
            invertLeftStick = snapshot.invertLeftStick,
            invertRightStick = snapshot.invertRightStick,
            invertLeftStickHorizontal = snapshot.invertLeftStickHorizontal,
            invertRightStickHorizontal = snapshot.invertRightStickHorizontal,
            enableAutoGamepad = snapshot.enableAutoGamepad,
            preferExternalGamepadPlayerOne = snapshot.preferExternalGamepadPlayerOne,
            hideOverlayOnGamepad = snapshot.hideOverlayOnGamepad,
            gamepadSticks = com.sbro.emucoreh.data.GamepadStickTuning(
                stickDeadzone = snapshot.gamepadStickDeadzone,
                leftStickSensitivity = snapshot.gamepadLeftStickSensitivity,
                rightStickSensitivity = snapshot.gamepadRightStickSensitivity,
                leftStickNegativeDeadzone = snapshot.gamepadLeftStickNegativeDeadzone,
                rightStickNegativeDeadzone = snapshot.gamepadRightStickNegativeDeadzone,
                leftStickAntiDeadzone = snapshot.gamepadLeftStickAntiDeadzone,
                rightStickAntiDeadzone = snapshot.gamepadRightStickAntiDeadzone,
                leftStickCurve = snapshot.gamepadLeftStickCurve,
                rightStickCurve = snapshot.gamepadRightStickCurve
            ),
            gamepadRightStickUpToR2 = snapshot.gamepadRightStickUpToR2,
            gamepadRightStickDownToL2 = snapshot.gamepadRightStickDownToL2,
            gamepadButtonHaptics = snapshot.gamepadButtonHaptics,
            pressureModifierAmount = snapshot.pressureModifierAmount,
            gamepadBindings = snapshot.gamepadBindings,
            gamepadBindingsByPad = snapshot.gamepadBindingsByPad,
            gamepadArcadeBindingsByPad = snapshot.gamepadArcadeBindingsByPad,
            frameLimitEnabled = snapshot.frameLimitEnabled,
            floatingQuickActionsEnabled = snapshot.floatingQuickActionsEnabled,
            vSyncEnabled = snapshot.vSyncEnabled,
            fastForwardSpeed = snapshot.fastForwardSpeed,
            targetFps = snapshot.targetFps,
            ntscFramerate = snapshot.ntscFramerate,
            palFramerate = snapshot.palFramerate,
        ) }
    }

    /**
     * Safety net for the settings destination: never leave the user on the loading
     * spinner if a concurrent writer lost the first snapshot emission.
     */
    fun ensureSettingsLoaded() {
        if (_uiState.value.isLoaded) return
        viewModelScope.launch {
            runCatching { preferences.settingsSnapshot.first() }
                .onSuccess(::applySettingsSnapshot)
        }
    }

    fun checkMediatekCompatibilityNotice() {
        if (mediatekCompatibilityNoticeChecked) return
        mediatekCompatibilityNoticeChecked = true
        if (!GpuHardwareProfiles.isMediaTekHardware()) return

        viewModelScope.launch {
            if (!preferences.mediatekSettingsNoticeShown.first()) {
                _uiState.update { it.copy(showMediatekCompatibilityNotice = true) }
            }
        }
    }

    fun dismissMediatekCompatibilityNotice() {
        _uiState.update { it.copy(showMediatekCompatibilityNotice = false) }
        viewModelScope.launch {
            preferences.markMediatekSettingsNoticeShown()
        }
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch {
        preferences.setThemeMode(mode)
        if (mode == ThemeMode.NEON) {
            preferences.setTouchControlVisualStyle(TouchControlVisualStyle.MODERN)
        }
        if (preferences.getCoverArtStyleSync() == AppPreferences.COVER_ART_STYLE_3D) {
            clearCoverImageMemoryCache()
            CoverArtRepository(getApplication()).clearAllTemporaryImageCaches()
            preferences.notifyCoverCacheCleared()
        }
    }
    val themePackageId: Flow<String?> = preferences.themePackageId

    fun applyThemePackage(id: String, requiresPro: Boolean) = viewModelScope.launch {
        preferences.applyThemePackage(id, requiresPro)
    }

    fun saveCustomTheme(config: CustomThemeConfig, activate: Boolean) = viewModelScope.launch {
        if (!_uiState.value.isProUnlocked) return@launch
        if (activate) preferences.applyCustomTheme(config) else preferences.setCustomTheme(config)
    }
    fun saveCustomThemeLibrary(library: CustomThemeLibrary, activate: Boolean) {
        if (!_uiState.value.isProUnlocked) return

        val safeLibrary = library.sanitized()
        val activeConfig = safeLibrary.activeTheme()?.config
        _uiState.update { state ->
            state.copy(
                themeMode = when {
                    activate && activeConfig != null -> ThemeMode.CUSTOM
                    state.themeMode == ThemeMode.CUSTOM && activeConfig == null -> ThemeMode.SYSTEM
                    else -> state.themeMode
                },
                customTheme = activeConfig ?: CustomThemeConfig.Default,
                customThemeLibrary = safeLibrary
            )
        }
        viewModelScope.launch {
            preferences.setCustomThemeLibrary(safeLibrary, activate)
        }
    }

    fun saveCustomTouchControls(library: CustomTouchControlLibrary) {
        if (!_uiState.value.isProUnlocked) return

        val safeLibrary = library.sanitized()
        _uiState.update { it.copy(customTouchControls = safeLibrary) }
        viewModelScope.launch {
            preferences.setCustomTouchControls(safeLibrary)
        }
    }

    fun purchasePro(
        activity: Activity,
        tier: ProPurchaseTier = ProPurchaseTier.BASE,
        source: String = "other"
    ) {
        proPurchaseManager.purchase(activity, tier, source)
    }

    fun restoreProPurchases() { proPurchaseManager.restorePurchases(showMessage = true) }

    fun clearProPurchaseMessage() { proPurchaseManager.clearMessage() }
    fun setAppFontChoice(choice: AppFontChoice) = viewModelScope.launch {
        if (choice == AppFontChoice.CUSTOM && customFontRepository.installedFile() == null) return@launch
        preferences.setAppFontChoice(choice)
    }

    fun installCustomFont(uri: Uri) = viewModelScope.launch {
        _uiState.update { it.copy(customizationMessageResId = null) }
        val result = customFontRepository.install(uri)
        result.getOrNull()?.let { installed ->
            preferences.setCustomFontInstalled(installed.displayName)
        }
        _uiState.update { it.copy(
            customizationMessageResId = if (result.isSuccess) {
                com.sbro.emucoreh.R.string.settings_customization_custom_font_applied
            } else {
                com.sbro.emucoreh.R.string.settings_customization_custom_font_failed
            }
        ) }
    }

    fun clearCustomFont() = viewModelScope.launch(Dispatchers.IO) {
        customFontRepository.clear()
        preferences.clearCustomFont()
        _uiState.update { it.copy(
            customizationMessageResId = com.sbro.emucoreh.R.string.settings_customization_custom_font_removed
        ) }
    }

    fun setUiSoundEnabled(kind: UiSoundKind, enabled: Boolean) = viewModelScope.launch {
        preferences.setUiSoundEnabled(kind, enabled)
    }

    fun setUiSoundVolume(kind: UiSoundKind, volume: Int) = viewModelScope.launch {
        preferences.setUiSoundVolume(kind, volume)
    }

    fun selectUiSoundPreset(kind: UiSoundKind, presetId: String) = viewModelScope.launch(Dispatchers.IO) {
        // A built-in preset replaces any imported file, so the private copy is deleted.
        preferences.setUiSoundPreset(kind, presetId)
        uiSoundRepository.clear(kind)
    }

    fun installUiSound(kind: UiSoundKind, uri: Uri) = viewModelScope.launch {
        _uiState.update { it.copy(customizationMessageResId = null) }
        val result = uiSoundRepository.install(kind, uri)
        result.getOrNull()?.let { installed ->
            preferences.setUiSoundCustomInstalled(kind, installed.displayName)
        }
        _uiState.update { it.copy(
            customizationMessageResId = if (result.isSuccess) {
                com.sbro.emucoreh.R.string.settings_customization_sound_applied
            } else {
                com.sbro.emucoreh.R.string.settings_customization_sound_failed
            }
        ) }
    }

    fun clearUiSoundCustom(kind: UiSoundKind) = viewModelScope.launch(Dispatchers.IO) {
        uiSoundRepository.clear(kind)
        preferences.clearUiSoundCustom(kind)
        _uiState.update { it.copy(
            customizationMessageResId = com.sbro.emucoreh.R.string.settings_customization_sound_removed
        ) }
    }

    fun setAppFontScale(scale: Float) = viewModelScope.launch {
        preferences.setAppFontScale(scale)
    }

    fun setHomeGridScale(scale: Float) = viewModelScope.launch {
        preferences.setHomeGridScale(scale)
    }

    fun setHomeBackgroundDim(dim: Int) = viewModelScope.launch {
        preferences.setHomeBackgroundDim(dim)
    }

    fun setEmulationSideArtworkDim(dim: Int) = viewModelScope.launch {
        preferences.setEmulationSideArtworkDim(dim)
    }

    /** Picking a built-in style takes off a Hub skin, which would cover it. */
    fun setTouchControlVisualStyle(style: TouchControlVisualStyle) = viewModelScope.launch {
        preferences.setTouchControlVisualStyle(style)
        preferences.setTouchControlSkinPack(null)
    }

    fun setGameMenuLayoutStyle(style: GameMenuLayoutStyle) = viewModelScope.launch {
        preferences.setGameMenuLayoutStyle(style)
    }

    fun setDrawerVisualStyle(style: DrawerVisualStyle) = viewModelScope.launch {
        preferences.setDrawerVisualStyle(style)
    }

    fun setDrawerItemVisible(item: DrawerItemId, visible: Boolean) = viewModelScope.launch {
        if (item.required) return@launch
        val hidden = _uiState.value.hiddenDrawerItems.toMutableSet()
        if (visible) hidden.remove(item) else hidden.add(item)
        preferences.setHiddenDrawerItems(hidden)
    }

    fun setGameMenuTabVisible(tab: GameMenuTabId, visible: Boolean) = viewModelScope.launch {
        if (tab == GameMenuTabId.SESSION) return@launch
        val hidden = _uiState.value.hiddenGameMenuTabs.toMutableSet()
        if (visible) hidden.remove(tab) else hidden.add(tab)
        preferences.setHiddenGameMenuTabs(hidden)
    }

    fun moveGameMenuTab(tab: GameMenuTabId, direction: Int) = viewModelScope.launch {
        val order = _uiState.value.gameMenuTabOrder.toMutableList()
        val from = order.indexOf(tab)
        val to = (from + direction).coerceIn(0, order.lastIndex)
        if (from >= 0 && from != to) {
            order.removeAt(from)
            order.add(to, tab)
            preferences.setGameMenuTabOrder(order)
        }
    }

    fun setGameMenuSectionVisible(section: GameMenuSectionId, visible: Boolean) = viewModelScope.launch {
        val hidden = _uiState.value.hiddenGameMenuSections.toMutableSet()
        if (visible) hidden.remove(section) else hidden.add(section)
        preferences.setHiddenGameMenuSections(hidden)
    }

    fun moveGameMenuSection(section: GameMenuSectionId, direction: Int) = viewModelScope.launch {
        val order = _uiState.value.gameMenuSectionOrder.toMutableList()
        val sameTab = order.filter { it.tab == section.tab }
        val fromWithinTab = sameTab.indexOf(section)
        val toWithinTab = (fromWithinTab + direction).coerceIn(0, sameTab.lastIndex)
        if (fromWithinTab < 0 || fromWithinTab == toWithinTab) return@launch

        val reorderedTab = sameTab.toMutableList().apply {
            removeAt(fromWithinTab)
            add(toWithinTab, section)
        }
        var nextIndex = 0
        val normalized = order.map { current ->
            if (current.tab == section.tab) reorderedTab[nextIndex++] else current
        }
        preferences.setGameMenuSectionOrder(normalized)
    }

    fun resetGameMenuCustomization() = viewModelScope.launch {
        preferences.setGameMenuLayoutStyle(GameMenuLayoutStyle.SIDEBAR)
        preferences.setGameMenuTabOrder(DefaultGameMenuTabOrder)
        preferences.setHiddenGameMenuTabs(emptySet())
        preferences.setGameMenuSectionOrder(DefaultGameMenuSectionOrder)
        preferences.setHiddenGameMenuSections(emptySet())
    }

    fun setTouchControlPressEffect(effect: TouchControlPressEffect) = viewModelScope.launch {
        preferences.setTouchControlPressEffect(effect)
    }

    fun installHomeBackground(uri: Uri) = viewModelScope.launch {
        _uiState.update { it.copy(
            isBackgroundImporting = true,
            customizationMessageResId = null
        ) }
        val result = homeBackgroundRepository.install(uri)
        result.getOrNull()?.let { preferences.setHomeBackgroundType(it) }
        _uiState.update { it.copy(
            isBackgroundImporting = false,
            customizationMessageResId = if (result.isSuccess) {
                com.sbro.emucoreh.R.string.settings_customization_background_applied
            } else {
                com.sbro.emucoreh.R.string.settings_customization_background_failed
            }
        ) }
    }

    fun setHomeBackgroundPreset(preset: HomeBackgroundPreset) = viewModelScope.launch {
        preferences.setHomeBackgroundPreset(preset)
    }

    fun clearHomeBackground() = viewModelScope.launch(Dispatchers.IO) {
        homeBackgroundRepository.clear()
        preferences.setHomeBackgroundType(HomeBackgroundType.NONE)
        _uiState.update { it.copy(
            customizationMessageResId = com.sbro.emucoreh.R.string.settings_customization_background_removed
        ) }
    }

    fun setEmulationSideArtwork(artwork: EmulationSideArtwork) = viewModelScope.launch {
        if (artwork != EmulationSideArtwork.CUSTOM || emulationSideArtworkRepository.existingCustomFile() != null) {
            preferences.setEmulationSideArtwork(artwork)
        }
    }

    fun installEmulationSideArtwork(uri: Uri) = viewModelScope.launch {
        _uiState.update { it.copy(
            isSideArtworkImporting = true,
            customizationMessageResId = null
        ) }
        val result = emulationSideArtworkRepository.install(uri)
        if (result.isSuccess) {
            preferences.setEmulationSideArtwork(EmulationSideArtwork.CUSTOM)
        }
        _uiState.update { it.copy(
            isSideArtworkImporting = false,
            customizationMessageResId = if (result.isSuccess) {
                com.sbro.emucoreh.R.string.settings_customization_side_artwork_applied
            } else {
                com.sbro.emucoreh.R.string.settings_customization_side_artwork_failed
            }
        ) }
    }

    fun clearCustomEmulationSideArtwork() = viewModelScope.launch(Dispatchers.IO) {
        emulationSideArtworkRepository.clear()
        preferences.setEmulationSideArtwork(EmulationSideArtwork.NONE)
        _uiState.update { it.copy(
            customizationMessageResId = com.sbro.emucoreh.R.string.settings_customization_side_artwork_removed
        ) }
    }

    fun refreshShaderPresets() = viewModelScope.launch(Dispatchers.IO) {
        val presets = retroArchShaderRepository.listPresets()
        val installed = retroArchShaderRepository.hasInstalledPack()
        _uiState.update { it.copy(
            shaderPresets = presets,
            isShaderPackInstalled = installed
        ) }
    }

    fun setShaderChainEnabled(enabled: Boolean) = viewModelScope.launch {
        val preset = _uiState.value.shaderChainPreset
        preferences.setShaderChain(enabled, preset)
        EmulatorBridge.setSetting("EmuCoreH/Runtime", "ShaderChainEnabled", "bool", enabled.toString())
        EmulatorBridge.setSetting("EmuCoreH/Runtime", "ShaderChainPreset", "string", preset)
    }

    fun setShaderChainPreset(path: String) = viewModelScope.launch {
        val enabled = path.isNotBlank() && _uiState.value.shaderChainEnabled
        preferences.setShaderChain(enabled, path)
        EmulatorBridge.setSetting("EmuCoreH/Runtime", "ShaderChainEnabled", "bool", enabled.toString())
        EmulatorBridge.setSetting("EmuCoreH/Runtime", "ShaderChainPreset", "string", path)
    }

    suspend fun removeShaderPresets(paths: Set<String>): Boolean {
        if (_uiState.value.isShaderPackBusy) return false
        _uiState.update { it.copy(isShaderPackBusy = true) }
        var removalCommitted = false
        val removed = com.sbro.emucoreh.data.RemovedShaderPresetPaths(paths)
        val activePreset = _uiState.value.shaderChainPreset
        return try {
            withContext(Dispatchers.IO) {
                val _ = retroArchShaderRepository.removePresets(paths).getOrThrow()
                removalCommitted = true
                com.sbro.emucoreh.data.ShaderPresetSelectionCleanup.clearRemovedSelections(
                    preferences, com.sbro.emucoreh.data.PerGameSettingsRepository(getApplication()), paths
                )
            }
            true
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (_: Exception) {
            false
        } finally {
            try {
                if (removalCommitted) withContext(kotlinx.coroutines.NonCancellable) {
                    // A committed tombstone must clear the live selection even if persistence failed.
                    val runtimePreset = withContext(Dispatchers.IO) {
                        EmulatorBridge.getSetting("EmuCoreH/Runtime", "ShaderChainPreset", "string")
                    }
                    if (removed.contains(runtimePreset)) {
                        val _ = runCatching {
                            EmulatorBridge.setSetting("EmuCoreH/Runtime", "ShaderChainEnabled", "bool", "false")
                            EmulatorBridge.setSetting("EmuCoreH/Runtime", "ShaderChainPreset", "string", "")
                        }
                    }
                    val remaining = runCatching {
                        withContext(Dispatchers.IO) { retroArchShaderRepository.listPresets() }
                    }.getOrElse { _uiState.value.shaderPresets.filterNot { removed.contains(it.absolutePath) } }
                    val installed = runCatching {
                        withContext(Dispatchers.IO) { retroArchShaderRepository.hasInstalledPack() }
                    }.getOrDefault(_uiState.value.isShaderPackInstalled)
                    _uiState.update { it.copy(
                        shaderPresets = remaining,
                        isShaderPackInstalled = installed,
                        shaderChainEnabled = if (removed.contains(activePreset)) false else it.shaderChainEnabled,
                        shaderChainPreset = if (removed.contains(activePreset)) "" else it.shaderChainPreset
                    ) }
                }
            } finally {
                _uiState.update { it.copy(isShaderPackBusy = false) }
            }
        }
    }

    fun downloadOfficialShaderPack() {
        installShaderPack(
            initialProgress = ShaderPackInstallProgress(ShaderPackInstallStage.DOWNLOADING)
        ) { onProgress ->
            retroArchShaderRepository.downloadOfficialPack(onProgress)
        }
    }

    fun importShaderPack(uri: Uri) = installShaderPack(
        initialProgress = ShaderPackInstallProgress(ShaderPackInstallStage.INSTALLING)
    ) {
        retroArchShaderRepository.importArchive(uri)
    }

    private fun installShaderPack(
        initialProgress: ShaderPackInstallProgress,
        block: ((ShaderPackInstallProgress) -> Unit) -> Result<Int>
    ) = viewModelScope.launch(Dispatchers.IO) {
        if (_uiState.value.isShaderPackBusy) return@launch
        _uiState.update { it.copy(
            isShaderPackBusy = true,
            shaderPackProgress = initialProgress,
            shaderPackMessageResId = null
        ) }
        val result = block { progress ->
            _uiState.update { it.copy(shaderPackProgress = progress) }
        }
        val presets = retroArchShaderRepository.listPresets()
        _uiState.update { it.copy(
            isShaderPackBusy = false,
            shaderPackProgress = null,
            shaderPresets = presets,
            isShaderPackInstalled = retroArchShaderRepository.hasInstalledPack(),
            shaderPackMessageResId = if (result.isSuccess) {
                com.sbro.emucoreh.R.string.settings_shader_pack_installed
            } else {
                com.sbro.emucoreh.R.string.settings_shader_pack_failed
            }
        ) }
    }

    fun clearShaderPackMessage() {
        _uiState.update { it.copy(shaderPackMessageResId = null) }
    }

    fun resetCustomization() = viewModelScope.launch(Dispatchers.IO) {
        homeBackgroundRepository.clear()
        emulationSideArtworkRepository.clear()
        customFontRepository.clear()
        uiSoundRepository.clearAll()
        preferences.resetUiSounds()
        preferences.setHomeBackgroundType(HomeBackgroundType.NONE)
        preferences.setHomeBackgroundDim(AppPreferences.DEFAULT_HOME_BACKGROUND_DIM)
        preferences.setEmulationSideArtwork(EmulationSideArtwork.NONE)
        preferences.setEmulationSideArtworkDim(AppPreferences.DEFAULT_EMULATION_SIDE_ARTWORK_DIM)
        preferences.setHomeGridScale(AppPreferences.DEFAULT_HOME_GRID_SCALE)
        preferences.setAppFontChoice(AppFontChoice.SYSTEM)
        preferences.clearCustomFont()
        preferences.setAppFontScale(AppPreferences.DEFAULT_APP_FONT_SCALE)
        preferences.setTouchControlVisualStyle(TouchControlVisualStyle.CLASSIC)
        preferences.setTouchControlSkinPack(null)
        preferences.setTouchControlPressEffect(TouchControlPressEffect.GROW)
        preferences.setDrawerVisualStyle(DrawerVisualStyle.CLASSIC)
        preferences.setHiddenDrawerItems(emptySet())
        preferences.setCustomTheme(CustomThemeConfig.Default)
        _uiState.update { it.copy(
            customizationMessageResId = com.sbro.emucoreh.R.string.settings_customization_reset_done
        ) }
    }

    fun clearCustomizationMessage() {
        _uiState.update { it.copy(customizationMessageResId = null) }
    }
    fun setLanguage(tag: String?) { viewModelScope.launch { preferences.setLanguageTag(tag) } }

    fun setRenderer(value: Int) {
        viewModelScope.launch {
            if (!EmulatorBridge.setRenderer(value)) return@launch
            preferences.setRenderer(value)
        }
    }
    fun setModel3Renderer(value: Int) {
        viewModelScope.launch { preferences.setModel3Renderer(value) }
    }


    fun loadAppReleaseHistory(showErrors: Boolean = true, force: Boolean = false) {
        if (_uiState.value.appUpdate.historyLoading) return
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { state ->
                state.copy(
                    appUpdate = state.appUpdate.copy(
                        historyLoading = true,
                        historyErrorMessage = null
                    )
                )
            }
            runCatching {
                appUpdateRepository.loadReleaseHistory(force)
            }.onSuccess { releases ->
                _uiState.update { state ->
                    state.copy(
                        appUpdate = state.appUpdate.copy(
                            releaseHistory = releases,
                            historyLoading = false,
                            historyErrorMessage = null
                        )
                    )
                }
            }.onFailure { error ->
                val errorMsg = if (showErrors) {
                    if (error is com.sbro.emucoreh.core.RateLimitException) {
                        val minutes = ((error.resetTimestampMs - System.currentTimeMillis()) / 60000).coerceAtLeast(1)
                        getApplication<Application>().getString(com.sbro.emucoreh.R.string.settings_updates_rate_limit_error, minutes)
                    } else {
                        error.message ?: "Could not load release history"
                    }
                } else null

                _uiState.update { state ->
                    state.copy(
                        appUpdate = state.appUpdate.copy(
                            historyLoading = false,
                            historyErrorMessage = errorMsg
                        )
                    )
                }
            }
        }
    }
    fun setUpscaleMultiplier(value: Float) {
        viewModelScope.launch {
            val normalizedValue = normalizeUpscale(value)
            preferences.setUpscaleMultiplier(normalizedValue)
            EmulatorBridge.setUpscaleMultiplier(normalizedValue)
        }
    }

    fun setAspectRatio(value: Int) {
        viewModelScope.launch {
            preferences.setAspectRatio(value)
            EmulatorBridge.setAspectRatio(value)
        }
    }

    fun setLocalMultiplayerMode(value: Int) {
        viewModelScope.launch {
            preferences.setLocalMultiplayerMode(value)
            EmulatorBridge.setLocalMultiplayerMode(value)
        }
    }

    fun setDisplayCrop(value: DisplayCrop) {
        viewModelScope.launch {
            val crop = value.sanitized()
            preferences.setDisplayCrop(crop)
            EmulatorBridge.setDisplayCrop(crop)
        }
    }


    fun setPadVibration(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setPadVibration(enabled)
            EmulatorBridge.setPadVibration(enabled)
        }
    }

    fun setPadVibrationStrength(value: Int) {
        viewModelScope.launch {
            preferences.setPadVibrationStrength(value)
        }
    }

    fun setPadVibrationFallback(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setPadVibrationFallback(enabled)
        }
    }

    fun testPadVibration(
        strengthPercent: Int = _uiState.value.padVibrationStrength,
        durationMs: Long = 260L
    ) {
        GamepadManager.ensureInitialized(getApplication())
        GamepadManager.testPadVibration(
            padIndex = 0,
            strengthPercent = strengthPercent,
            durationMs = durationMs
        )
    }

    fun setGamepadBinding(padIndex: Int, actionId: String, keyCode: Int, arcade: Boolean = false) {
        viewModelScope.launch {
            preferences.setGamepadBinding(padIndex, actionId, keyCode, arcade)
        }
    }

    fun clearGamepadBinding(padIndex: Int, actionId: String, arcade: Boolean = false) {
        viewModelScope.launch {
            preferences.clearGamepadBinding(padIndex, actionId, arcade)
        }
    }

    fun resetGamepadBindingsForPad(padIndex: Int, arcade: Boolean = false) {
        viewModelScope.launch {
            preferences.resetGamepadBindingsForPad(padIndex, arcade)
        }
    }

    fun setGamepadDeviceAssignment(padIndex: Int, deviceKey: String?) {
        viewModelScope.launch { preferences.setGamepadDeviceAssignment(padIndex, deviceKey) }
    }

    fun setGamepadDeviceIgnored(deviceKey: String, ignored: Boolean) {
        viewModelScope.launch { preferences.setGamepadDeviceIgnored(deviceKey, ignored) }
    }

    fun resetGamepadDeviceAssignments() {
        viewModelScope.launch { preferences.resetGamepadDeviceAssignments() }
    }

    fun resetAllSettings() {
        viewModelScope.launch {
            preferences.resetAllSettings()
        }
    }


    fun setShowFps(enabled: Boolean) { viewModelScope.launch { preferences.setShowFps(enabled) } }
    fun setAudioVolume(value: Int) {
        viewModelScope.launch {
            val normalized = AudioDefaults.coerceVolume(value)
            preferences.setAudioVolume(normalized)
            EmulatorBridge.setSetting("EmuCoreH/Audio", "StandardVolume", "int", normalized.toString())
        }
    }

    fun setAudioMuted(muted: Boolean) {
        viewModelScope.launch {
            preferences.setAudioMuted(muted)
            EmulatorBridge.setSetting("EmuCoreH/Audio", "OutputMuted", "bool", muted.toString())
        }
    }






    fun setAudioOutputLatencyMs(value: Int) {
        viewModelScope.launch {
            val normalized = AudioDefaults.coerceOutputLatencyMs(value)
            preferences.setAudioOutputLatencyMs(normalized)
            EmulatorBridge.setSetting("EmuCoreH/Audio", "OutputLatencyMS", "int", normalized.toString())
        }
    }

    fun setAudioMinimalOutputLatency(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setAudioMinimalOutputLatency(enabled)
            EmulatorBridge.setSetting("EmuCoreH/Audio", "OutputLatencyMinimal", "bool", enabled.toString())
        }
    }

    fun setFpsOverlayMode(mode: Int) { viewModelScope.launch { preferences.setFpsOverlayMode(mode) } }
    fun setFpsOverlayCorner(corner: Int) { viewModelScope.launch { preferences.setFpsOverlayCorner(corner) } }
    fun setFpsOverlayScale(scale: Int) { viewModelScope.launch { preferences.setFpsOverlayScale(scale) } }
    fun setFpsOverlayMetrics(metrics: Int) { viewModelScope.launch { preferences.setFpsOverlayMetrics(metrics) } }
    fun setConfirmSaveLoadActions(enabled: Boolean) { viewModelScope.launch { preferences.setConfirmSaveLoadActions(enabled) } }

    fun setOrientationLock(value: Int) {
        viewModelScope.launch { preferences.setOrientationLock(value) }
    }

    fun setEmulationAllowsBothOrientations(enabled: Boolean) {
        viewModelScope.launch { preferences.setEmulationAllowsBothOrientations(enabled) }
    }
    fun setBackButtonExitsGame(enabled: Boolean) { viewModelScope.launch { preferences.setBackButtonExitsGame(enabled) } }
    fun setKeepScreenOn(enabled: Boolean) { viewModelScope.launch { preferences.setKeepScreenOn(enabled) } }

    fun setRespectDisplayCutout(enabled: Boolean) {
        viewModelScope.launch { preferences.setRespectDisplayCutout(enabled) }
    }
    fun setTvInterfaceMode(mode: TvInterfaceMode) {
        viewModelScope.launch { preferences.setTvInterfaceMode(mode) }
    }
    fun setRacingMode(enabled: Boolean) { viewModelScope.launch { preferences.setRacingMode(enabled) } }
    fun setStickyButtons(buttons: Set<String>) {
        viewModelScope.launch { preferences.setStickyButtons(buttons) }
    }
    fun setTouchHaptics(enabled: Boolean) { viewModelScope.launch { preferences.setTouchHaptics(enabled) } }
    fun setTouchscreenRightStick(enabled: Boolean) { viewModelScope.launch { preferences.setTouchscreenRightStick(enabled) } }
    fun setTouchscreenRightStickSensitivity(value: Int) {
        viewModelScope.launch { preferences.setTouchscreenRightStickSensitivity(value) }
    }
    fun setTouchscreenLeftStick(enabled: Boolean) { viewModelScope.launch { preferences.setTouchscreenLeftStick(enabled) } }
    fun setTouchscreenLeftStickSensitivity(value: Int) {
        viewModelScope.launch { preferences.setTouchscreenLeftStickSensitivity(value) }
    }
    fun setTouchHapticsPreset(value: Int) { viewModelScope.launch { preferences.setTouchHapticsPreset(value) } }
    fun setTouchHapticsStrength(value: Int) { viewModelScope.launch { preferences.setTouchHapticsStrength(value) } }
    fun setGyroStickTarget(value: Int) { viewModelScope.launch { preferences.setGyroStickTarget(value) } }
    fun setLightGunAimSource(value: Int) { viewModelScope.launch { preferences.setLightGunAimSource(value) } }
    fun setLightGunCursorEnabled(value: Boolean) { viewModelScope.launch { preferences.setLightGunCursorEnabled(value) } }
    fun setArcadeDevice1(value: Int) { viewModelScope.launch { preferences.setArcadeDevice1(value) } }
    fun setArcadeDevice2(value: Int) { viewModelScope.launch { preferences.setArcadeDevice2(value) } }
    fun setGyroMode(value: Int) { viewModelScope.launch { preferences.setGyroMode(value) } }
    fun setGyroSensitivity(value: Int) { viewModelScope.launch { preferences.setGyroSensitivity(value) } }
    fun setGyroSmoothing(value: Int) { viewModelScope.launch { preferences.setGyroSmoothing(value) } }
    fun setGyroInvertX(value: Boolean) { viewModelScope.launch { preferences.setGyroInvertX(value) } }
    fun setGyroInvertY(value: Boolean) { viewModelScope.launch { preferences.setGyroInvertY(value) } }
    fun testTouchHaptics(
        strengthPercent: Int = _uiState.value.touchHapticsStrength,
        preset: Int = _uiState.value.touchHapticsPreset
    ) {
        viewModelScope.launch {
            AndroidTouchHaptics.playButton(
                context = getApplication(),
                strengthPercent = strengthPercent,
                preset = preset,
                phase = AndroidTouchHaptics.ButtonPhase.PRESS
            )
            delay(85.milliseconds)
            AndroidTouchHaptics.playButton(
                context = getApplication(),
                strengthPercent = strengthPercent,
                preset = preset,
                phase = AndroidTouchHaptics.ButtonPhase.RELEASE
            )
        }
    }
    fun setShowRecentGames(enabled: Boolean) { viewModelScope.launch { preferences.setShowRecentGames(enabled) } }
    fun setShowHomeSearch(enabled: Boolean) { viewModelScope.launch { preferences.setShowHomeSearch(enabled) } }
    fun setShowDebugOptions(enabled: Boolean) { viewModelScope.launch { preferences.setShowDebugOptions(enabled) } }
    fun setProfilerLogcat(enabled: Boolean) { viewModelScope.launch { preferences.setProfilerLogcat(enabled) } }
    fun setPreferEnglishGameTitles(enabled: Boolean) {
        viewModelScope.launch {
            EmulatorBridge.setSetting("UI", "PreferEnglishGameTitles", "bool", enabled.toString())
            preferences.setPreferEnglishGameTitles(enabled)
        }
    }

    fun setFrameLimitEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setFrameLimitEnabled(enabled)
            EmulatorBridge.setFrameLimitEnabled(enabled)
        }
    }

    fun setFloatingQuickActionsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setFloatingQuickActionsEnabled(enabled) }
    }

    fun setVSyncEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setVSyncEnabled(enabled)
            EmulatorBridge.setVSyncEnabled(enabled)
        }
    }

    fun setFastForwardSpeed(value: Float) {
        viewModelScope.launch {
            preferences.setFastForwardSpeed(value)
            EmulatorBridge.setFastForwardSpeed(value)
        }
    }

    fun setTargetFps(value: Int) {
        viewModelScope.launch {
            preferences.setTargetFps(if (value <= 0) 0 else value)
            EmulatorBridge.setTargetFps(value, _uiState.value.ntscFramerate, _uiState.value.palFramerate)
        }
    }

    fun setNtscFramerate(value: Float) {
        viewModelScope.launch {
            preferences.setNtscFramerate(value)
            EmulatorBridge.setTargetFps(_uiState.value.targetFps, value, _uiState.value.palFramerate)
        }
    }

    fun setPalFramerate(value: Float) {
        viewModelScope.launch {
            preferences.setPalFramerate(value)
            EmulatorBridge.setTargetFps(_uiState.value.targetFps, _uiState.value.ntscFramerate, value)
        }
    }

    fun setOverlayScale(value: Int) { viewModelScope.launch { preferences.setOverlayScale(value) } }
    fun setOverlayOpacity(value: Int) { viewModelScope.launch { preferences.setOverlayOpacity(value) } }
    fun setLeftStickSensitivity(value: Int) { viewModelScope.launch { preferences.setLeftStickSensitivity(value) } }
    fun setRightStickSensitivity(value: Int) { viewModelScope.launch { preferences.setRightStickSensitivity(value) } }
    fun setInvertLeftStick(enabled: Boolean) { viewModelScope.launch { preferences.setInvertLeftStick(enabled) } }
    fun setInvertRightStick(enabled: Boolean) { viewModelScope.launch { preferences.setInvertRightStick(enabled) } }
    fun setInvertLeftStickHorizontal(enabled: Boolean) { viewModelScope.launch { preferences.setInvertLeftStickHorizontal(enabled) } }
    fun setInvertRightStickHorizontal(enabled: Boolean) { viewModelScope.launch { preferences.setInvertRightStickHorizontal(enabled) } }

    // Gamepad
    fun setEnableAutoGamepad(enabled: Boolean) { viewModelScope.launch { preferences.setEnableAutoGamepad(enabled) } }
    fun setPreferExternalGamepadPlayerOne(enabled: Boolean) { viewModelScope.launch { preferences.setPreferExternalGamepadPlayerOne(enabled) } }
    fun setHideOverlayOnGamepad(enabled: Boolean) { viewModelScope.launch { preferences.setHideOverlayOnGamepad(enabled) } }
    fun setGamepadStickDeadzone(value: Int) { viewModelScope.launch { preferences.setGamepadStickDeadzone(value) } }
    fun setGamepadLeftStickSensitivity(value: Int) { viewModelScope.launch { preferences.setGamepadLeftStickSensitivity(value) } }
    fun setGamepadRightStickSensitivity(value: Int) { viewModelScope.launch { preferences.setGamepadRightStickSensitivity(value) } }
    fun setGamepadLeftStickNegativeDeadzone(value: Int) { viewModelScope.launch { preferences.setGamepadLeftStickNegativeDeadzone(value) } }
    fun setGamepadRightStickNegativeDeadzone(value: Int) { viewModelScope.launch { preferences.setGamepadRightStickNegativeDeadzone(value) } }
    fun setGamepadLeftStickAntiDeadzone(value: Int) { viewModelScope.launch { preferences.setGamepadLeftStickAntiDeadzone(value) } }
    fun setGamepadRightStickAntiDeadzone(value: Int) { viewModelScope.launch { preferences.setGamepadRightStickAntiDeadzone(value) } }
    fun setGamepadLeftStickCurve(value: Int) { viewModelScope.launch { preferences.setGamepadLeftStickCurve(value) } }
    fun setGamepadRightStickCurve(value: Int) { viewModelScope.launch { preferences.setGamepadRightStickCurve(value) } }
    fun setGamepadRightStickUpToR2(enabled: Boolean) { viewModelScope.launch { preferences.setGamepadRightStickUpToR2(enabled) } }
    fun setGamepadRightStickDownToL2(enabled: Boolean) { viewModelScope.launch { preferences.setGamepadRightStickDownToL2(enabled) } }
    fun setGamepadButtonHaptics(enabled: Boolean) { viewModelScope.launch { preferences.setGamepadButtonHaptics(enabled) } }
    fun setPressureModifierAmount(value: Int) { viewModelScope.launch { preferences.setPressureModifierAmount(value) } }

    fun setBiosPath(uri: Uri) {
        val application = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            StorageAccess.takePersistableReadPermission(application, uri)
            val result = BiosImport.installSelection(application, uri)
            val installed = result.installed
            withContext(Dispatchers.Main) {
                android.widget.Toast.makeText(
                    application,
                    application.getString(
                        com.sbro.emucoreh.R.string.bios_import_result,
                        result.dreamcast,
                        result.arcade,
                        result.segaCd,
                        result.sega32x,
                        result.saturn
                    ),
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
            if (installed) {
                preferences.addBiosPath(uri.toString())
            }
            val activePath = preferences.biosPath.first()
            _uiState.update { it.copy(
                biosPath = activePath,
                biosPaths = preferences.biosPaths.first(),
                biosValid = BiosImport.hasAnyBios(application)
            ) }
            EmulatorBridge.applyRuntimeConfig(
                biosPath = activePath,
                emulatorDataPath = _uiState.value.emulatorDataPath,
                renderer = _uiState.value.renderer,
                upscaleMultiplier = _uiState.value.upscaleMultiplier,
                gpuHardwareProfile = GpuHardwareProfiles.detectHardwareProfile(),
                aspectRatio = _uiState.value.aspectRatio,
                localMultiplayerMode = _uiState.value.localMultiplayerMode,
                audioVolume = _uiState.value.audioVolume,
                audioMuted = _uiState.value.audioMuted,
                frameLimitEnabled = _uiState.value.frameLimitEnabled,
                vSyncEnabled = _uiState.value.vSyncEnabled,
                targetFps = _uiState.value.targetFps,
                ntscFramerate = _uiState.value.ntscFramerate,
                palFramerate = _uiState.value.palFramerate,
            )
        }
    }

    fun setGamePath(uri: Uri) {
        val application = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            StorageAccess.takePersistableReadPermission(application, uri)
            val rawPath = uri.toString()
            preferences.addGamePath(rawPath)
        }
    }

    fun removeGamePath(path: String) {
        viewModelScope.launch(Dispatchers.IO) {
            preferences.removeGamePath(path)
            StorageAccess.releasePersistedPermission(getApplication(), path)
        }
    }

    fun removeBiosPath(path: String) {
        viewModelScope.launch(Dispatchers.IO) {
            preferences.removeBiosPath(path)
            StorageAccess.releasePersistedPermission(getApplication(), path)
        }
    }

    fun setEmulatorDataLocation(location: EmulatorDataLocation) {
        val application = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val preparedRoot = EmulatorStorage.prepareStandardDataRoot(application, location)
            if (preparedRoot == null) {
                withContext(Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        application,
                        com.sbro.emucoreh.R.string.emulator_data_location_error,
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
                refreshEmulatorDataLocations()
                return@launch
            }
            preferences.setEmulatorDataPath(preparedRoot.preferencePath)
            NativeApp.reloadDataRoot(preparedRoot.preferencePath ?: "")
        }
    }

    fun refreshEmulatorDataLocations() {
        viewModelScope.launch(Dispatchers.IO) {
            val sdCardDataPath = EmulatorStorage.sdCardRoot(getApplication())?.absolutePath
            withContext(Dispatchers.Main) {
                _uiState.update { it.copy(sdCardDataPath = sdCardDataPath) }
            }
        }
    }

    fun setFetchBoxart(enabled: Boolean) {
        viewModelScope.launch {
            // Cached files survive the toggle; only the in-memory bitmaps are
            // dropped so the new state is reflected immediately.
            clearCoverImageMemoryCache()
            preferences.setFetchBoxart(enabled)
        }
    }

    fun setCoverArtStyle(style: Int) {
        viewModelScope.launch {
            clearCoverImageMemoryCache()
            CoverArtRepository(getApplication()).clearAllTemporaryImageCaches()
            preferences.setCoverArtStyle(style)
            preferences.notifyCoverCacheCleared()
        }
    }

    fun clearCoverCache(onComplete: (CoverCacheClearResult) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = CoverArtRepository(getApplication()).clearAllTemporaryImageCaches()
            clearCoverImageMemoryCache()
            preferences.notifyCoverCacheCleared()
            withContext(Dispatchers.Main) {
                onComplete(result)
            }
        }
    }

    fun resetCustomCovers(onComplete: (Boolean) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = CustomGameCoverRepository(getApplication()).resetAllCustomCovers()
            clearCoverImageMemoryCache()
            preferences.notifyCustomCoversReset()
            withContext(Dispatchers.Main) { onComplete(result) }
        }
    }
    fun installGpuDriver(uri: Uri, activate: Boolean = true, onComplete: (Result<String>) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val name = gpuDriverManager.installFromArchive(uri)
                if (activate) selectGpuDriverInternal(name)
                name
            }
            refreshInstalledGpuDrivers()
            withContext(Dispatchers.Main) { onComplete(result) }
        }
    }

    fun refreshGpuDriverCatalog() {
        if (_uiState.value.gpuDriverCatalogLoading) return
        _uiState.update { it.copy(gpuDriverCatalogLoading = true, gpuDriverCatalogError = null) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { gpuDriverCatalogRepository.loadCatalog() }
                .onSuccess { drivers -> _uiState.update { it.copy(remoteGpuDrivers = drivers, gpuDriverCatalogLoading = false, gpuDriverCatalogError = null) } }
                .onFailure { error -> _uiState.update { it.copy(gpuDriverCatalogLoading = false, gpuDriverCatalogError = error.message ?: "Could not load GPU driver catalog") } }
        }
    }

    fun installRemoteGpuDriver(driver: RemoteGpuDriver, activate: Boolean = true, onComplete: (Result<String>) -> Unit) {
        if (_uiState.value.gpuDriverDownloads.containsKey(driver.id)) return
        _uiState.update { it.copy(gpuDriverDownloads = it.gpuDriverDownloads + (driver.id to 0f)) }
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val archive = gpuDriverCatalogRepository.downloadDriver(driver) { progress ->
                    _uiState.update { it.copy(gpuDriverDownloads = it.gpuDriverDownloads + (driver.id to progress)) }
                }
                val name = gpuDriverManager.installFromArchive(archive, driver.vendor)
                if (activate) selectGpuDriverInternal(name)
                name
            }
            _uiState.update { it.copy(gpuDriverDownloads = it.gpuDriverDownloads - driver.id) }
            refreshInstalledGpuDrivers()
            withContext(Dispatchers.Main) { onComplete(result) }
        }
    }

    fun useSystemGpuDriver() { viewModelScope.launch { preferences.setCustomDriverPath(null) } }

    fun selectGpuDriver(driverName: String) {
        viewModelScope.launch(Dispatchers.IO) { selectGpuDriverInternal(driverName); refreshInstalledGpuDrivers() }
    }

    fun removeGpuDriver(driverName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val removedPath = gpuDriverManager.readMainLibraryPath(driverName)
            gpuDriverManager.remove(driverName)
            if (removedPath != null && _uiState.value.customDriverPath == removedPath) preferences.setCustomDriverPath(null)
            refreshInstalledGpuDrivers()
        }
    }

    private suspend fun selectGpuDriverInternal(driverName: String) {
        val path = gpuDriverManager.readMainLibraryPath(driverName) ?: error("Driver is not installed")
        check(gpuDriverManager.resolveUsableDriverPath(path) != null) { "Driver is not compatible with this device" }
        preferences.setCustomDriverPath(path)
    }

    fun refreshInstalledGpuDrivers() {
        val drivers = gpuDriverManager.listInstalledDrivers()
        _uiState.update { it.copy(installedGpuDrivers = drivers) }
    }

}
