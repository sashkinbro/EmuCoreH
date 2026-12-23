
package com.sbro.emucoreh.ui.emulation

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sbro.emucoreh.EmuCoreHApp
import com.sbro.emucoreh.discord.DiscordIntegration
import com.sbro.emucoreh.core.AndroidGamePerformance
import com.sbro.emucoreh.core.AndroidGamePhase
import com.sbro.emucoreh.core.AudioDefaults
import com.sbro.emucoreh.core.DocumentPathResolver
import com.sbro.emucoreh.core.DreamcastBios
import com.sbro.emucoreh.core.EmulatorBridge
import com.sbro.emucoreh.core.RendererDefaults
import com.sbro.emucoreh.core.SetupValidator
import com.sbro.emucoreh.core.EmulatorStorage
import com.sbro.emucoreh.core.GamepadManager
import com.sbro.emucoreh.core.KeyboardMouseManager
import com.sbro.emucoreh.core.GpuHardwareProfiles
import com.sbro.emucoreh.core.MobileSocNameMapper
import com.sbro.emucoreh.core.NativeApp
import com.sbro.emucoreh.core.RuntimeFailure
import com.sbro.emucoreh.core.FlycastCoreOptions
import com.sbro.emucoreh.core.EmulationPlatform
import com.sbro.emucoreh.data.SegaTouchLayoutPreferences
import com.sbro.emucoreh.data.SegaTouchLayoutProfile
import com.sbro.emucoreh.data.SegaTouchLayouts
import com.sbro.emucoreh.core.GameFormats
import com.sbro.emucoreh.core.resolveAndroidGamePhase
import com.sbro.emucoreh.core.normalizeUpscaleForPlatform
import com.sbro.emucoreh.data.AppPreferences
import com.sbro.emucoreh.data.SettingsSnapshot
import com.sbro.emucoreh.data.AppPreferences.Companion.FPS_OVERLAY_MODE_SIMPLE
import com.sbro.emucoreh.data.AppPreferences.Companion.FPS_OVERLAY_MODE_DETAILED
import com.sbro.emucoreh.data.CheatBlock
import com.sbro.emucoreh.data.InstalledCheatPack
import com.sbro.emucoreh.data.RemoteCheatPack
import com.sbro.emucoreh.data.RemoteContentCatalogRepository
import com.sbro.emucoreh.data.DiscSerial
import com.sbro.emucoreh.data.LearnedSerialRepository
import com.sbro.emucoreh.data.DisplayCrop
import com.sbro.emucoreh.data.OverlayControlLayout
import com.sbro.emucoreh.data.CheatRepository
import com.sbro.emucoreh.data.GameLibraryCacheRepository
import com.sbro.emucoreh.data.GameRepository
import com.sbro.emucoreh.core.AnalyticsDimensions
import com.sbro.emucoreh.core.AppAnalytics
import com.sbro.emucoreh.core.PerformanceProfiles
import com.sbro.emucoreh.data.PlayerPlayTimeDelta
import com.sbro.emucoreh.data.PlayerProfileRepository
import com.sbro.emucoreh.data.PlayTimeRepository
import com.sbro.emucoreh.data.PlayTimeSyncCacheRepository
import com.sbro.emucoreh.data.SaveStateRepository
import com.sbro.emucoreh.data.OverlayLayoutSnapshot
import com.sbro.emucoreh.data.KeyboardMouseSettings
import com.sbro.emucoreh.data.PerGameInterfaceSettings
import com.sbro.emucoreh.data.PerGameSettings
import com.sbro.emucoreh.data.PerGameSettingsRepository
import com.sbro.emucoreh.data.withKeyboardMouseSettings
import com.sbro.emucoreh.data.RetroAchievementsRepository
import com.sbro.emucoreh.data.RetroArchShaderRepository
import com.sbro.emucoreh.data.ShaderPackInstallProgress
import com.sbro.emucoreh.data.ShaderPackInstallStage
import com.sbro.emucoreh.data.resolveShaderChain
import com.sbro.emucoreh.data.TouchControlsLayoutProfile
import com.sbro.emucoreh.data.PER_GAME_CUSTOM_TOUCH_CONTROLS_KEY
import com.sbro.emucoreh.data.PER_GAME_TOUCH_CONTROLS_LAYOUT_KEY
import com.sbro.emucoreh.data.saveTouchControlsLayout
import com.sbro.emucoreh.data.withCustomTouchControls
import com.sbro.emucoreh.data.withTouchControlsLayout
import com.sbro.emucoreh.data.TouchControlVisualStyle
import com.sbro.emucoreh.data.TouchControlPressEffect
import com.sbro.emucoreh.data.CustomTouchControl
import com.sbro.emucoreh.data.CustomTouchControlLibrary
import com.sbro.emucoreh.data.GameMenuLayoutStyle
import com.sbro.emucoreh.data.GameMenuTabId
import com.sbro.emucoreh.data.GameMenuSectionId
import com.sbro.emucoreh.data.DefaultGameMenuTabOrder
import com.sbro.emucoreh.data.DefaultGameMenuSectionOrder
import com.sbro.emucoreh.data.PerformanceOverlayMetrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

private const val BIOS_SESSION_TITLE = "Dreamcast BIOS"

internal fun segaCdMissingBiosToastKey(
    lastBootError: String?,
    hasOtherRegionBios: Boolean = false
): String {
    val detail = lastBootError.orEmpty()
    val region = when {
        "(128 KiB, US)" in detail -> "US"
        "(128 KiB, EU)" in detail -> "EU"
        "(128 KiB, JP)" in detail -> "JP"
        else -> null
    }
    return when {
        hasOtherRegionBios && region != null -> "sega_bios_wrong_region:$region"
        region != null -> "sega_bios_missing:$region"
        else -> "sega_bios_missing"
    }
}

private val PER_GAME_AUDIO_KEYS = setOf(
    "audioVolume",
    "audioMuted",
    "audioOutputLatencyMs",
    "audioMinimalOutputLatency"
)

private fun buildPerformanceOverlayHeader(application: Application): String {
    val packageInfo = runCatching {
        application.packageManager.getPackageInfo(application.packageName, 0)
    }.getOrNull()
    val appVersion = packageInfo?.versionName?.takeIf(String::isNotBlank) ?: "?"
    val buildNumber = packageInfo?.let { androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(it) }?.toString() ?: "?"
    val coreName = runCatching { NativeApp.getCoreName().orEmpty() }
        .getOrDefault("")
        .ifBlank { "?" }
    val coreVersion = runCatching { NativeApp.getCoreVersion().orEmpty() }
        .getOrDefault("")
    return "EmuCoreH-$appVersion | $buildNumber | $coreName" +
        coreVersion.takeIf(String::isNotBlank)?.let { " $it" }.orEmpty()
}

internal fun replacePerformanceCpuName(text: String, cpuName: String): String {
    if (cpuName.isBlank() || cpuName == "Unknown") return text
    return text.lineSequence().joinToString("\n") { line ->
        if (!line.startsWith("CPU:")) return@joinToString line
        val valuesStart = line.indexOf(" | ")
        if (valuesStart < 0) "CPU:$cpuName" else "CPU:$cpuName${line.substring(valuesStart)}"
    }
}

internal fun replacePerformanceGpuName(text: String, gpuName: String): String {
    if (gpuName.isBlank() || gpuName == "Unknown") return text
    return text.lineSequence().joinToString("\n") { line ->
        if (!line.contains("GPU:")) return@joinToString line
        line.split(" | ").joinToString(" | ") { segment ->
            if (segment.startsWith("GPU:")) "GPU:$gpuName" else segment
        }
    }
}

enum class EmulationTransportMode { None, FastForward, Rewind }

data class EmulationUiState(
    val runtimeFailure: RuntimeFailure? = null,
    val isRunning: Boolean = false,
    val isStarting: Boolean = false,
    val launchFailed: Boolean = false,
    val isPaused: Boolean = false,
    val showMenu: Boolean = false,
    val transportMode: EmulationTransportMode = EmulationTransportMode.None,
    val isActionInProgress: Boolean = false,
    val actionLabel: String? = null,
    val controlsVisible: Boolean = true,
    val showFps: Boolean = true,
    val confirmSaveLoadActions: Boolean = true,
    val backButtonExitsGame: Boolean = false,
    val compactControls: Boolean = true,
    val keepScreenOn: Boolean = true,
    val fpsOverlayCorner: Int = AppPreferences.FPS_OVERLAY_CORNER_TOP_RIGHT,
    val fpsOverlayScale: Int = AppPreferences.DEFAULT_FPS_OVERLAY_SCALE,
    val fpsOverlayMetrics: Int = PerformanceOverlayMetrics.DEFAULT,
    val overlayScale: Int = 100,
    val overlayOpacity: Int = AppPreferences.DEFAULT_OVERLAY_OPACITY,
    val touchControlVisualStyle: TouchControlVisualStyle = TouchControlVisualStyle.CLASSIC,
    val touchControlPressEffect: TouchControlPressEffect = TouchControlPressEffect.GROW,
    val customTouchControls: CustomTouchControlLibrary = CustomTouchControlLibrary.Empty,
    val gameMenuLayoutStyle: GameMenuLayoutStyle = GameMenuLayoutStyle.SIDEBAR,
    val gameMenuTabOrder: List<GameMenuTabId> = DefaultGameMenuTabOrder,
    val hiddenGameMenuTabs: Set<GameMenuTabId> = emptySet(),
    val gameMenuSectionOrder: List<GameMenuSectionId> = DefaultGameMenuSectionOrder,
    val hiddenGameMenuSections: Set<GameMenuSectionId> = emptySet(),
    val hideOverlayOnGamepad: Boolean = true,
    val dpadOffset: Pair<Float, Float> = AppPreferences.DEFAULT_DPAD_OFFSET_X to AppPreferences.DEFAULT_DPAD_OFFSET_Y,
    val lstickOffset: Pair<Float, Float> = AppPreferences.DEFAULT_LSTICK_OFFSET_X to AppPreferences.DEFAULT_LSTICK_OFFSET_Y,
    val rstickOffset: Pair<Float, Float> = AppPreferences.DEFAULT_RSTICK_OFFSET_X to AppPreferences.DEFAULT_RSTICK_OFFSET_Y,
    val actionOffset: Pair<Float, Float> = AppPreferences.DEFAULT_ACTION_OFFSET_X to AppPreferences.DEFAULT_ACTION_OFFSET_Y,
    val lbtnOffset: Pair<Float, Float> = AppPreferences.DEFAULT_LBTN_OFFSET_X to AppPreferences.DEFAULT_LBTN_OFFSET_Y,
    val rbtnOffset: Pair<Float, Float> = AppPreferences.DEFAULT_RBTN_OFFSET_X to AppPreferences.DEFAULT_RBTN_OFFSET_Y,
    val centerOffset: Pair<Float, Float> = AppPreferences.DEFAULT_CENTER_OFFSET_X to AppPreferences.DEFAULT_CENTER_OFFSET_Y,
    val stickScale: Int = 100,
    val leftStickSensitivity: Int = 100,
    val rightStickSensitivity: Int = 100,
    val invertLeftStick: Boolean = false,
    val invertRightStick: Boolean = false,
    val invertLeftStickHorizontal: Boolean = false,
    val invertRightStickHorizontal: Boolean = false,
    val racingMode: Boolean = false,
    val stickyButtons: Set<String> = emptySet(),
    val touchscreenRightStick: Boolean = AppPreferences.DEFAULT_TOUCHSCREEN_RIGHT_STICK,
    val touchscreenRightStickSensitivity: Int = AppPreferences.DEFAULT_TOUCHSCREEN_RIGHT_STICK_SENSITIVITY,
    val touchscreenLeftStick: Boolean = AppPreferences.DEFAULT_TOUCHSCREEN_LEFT_STICK,
    val touchscreenLeftStickSensitivity: Int = AppPreferences.DEFAULT_TOUCHSCREEN_LEFT_STICK_SENSITIVITY,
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
    val gamepadStickDeadzone: Int = AppPreferences.DEFAULT_GAMEPAD_STICK_DEADZONE,
    val gamepadLeftStickSensitivity: Int = AppPreferences.DEFAULT_GAMEPAD_STICK_SENSITIVITY,
    val gamepadRightStickSensitivity: Int = AppPreferences.DEFAULT_GAMEPAD_STICK_SENSITIVITY,
    val gamepadLeftStickNegativeDeadzone: Int = AppPreferences.DEFAULT_GAMEPAD_STICK_NEGATIVE_DEADZONE,
    val gamepadRightStickNegativeDeadzone: Int = AppPreferences.DEFAULT_GAMEPAD_STICK_NEGATIVE_DEADZONE,
    val gamepadLeftStickAntiDeadzone: Int = AppPreferences.DEFAULT_GAMEPAD_STICK_ANTI_DEADZONE,
    val gamepadRightStickAntiDeadzone: Int = AppPreferences.DEFAULT_GAMEPAD_STICK_ANTI_DEADZONE,
    val gamepadLeftStickCurve: Int = AppPreferences.DEFAULT_GAMEPAD_STICK_CURVE,
    val gamepadRightStickCurve: Int = AppPreferences.DEFAULT_GAMEPAD_STICK_CURVE,
    val gamepadRightStickUpToR2: Boolean = false,
    val gamepadRightStickDownToL2: Boolean = false,
    val gamepadButtonHaptics: Boolean = false,
    val gamepadBindingsByPad: Map<Int, Map<String, Int>> = emptyMap(),
    val pressureModifierAmount: Int = AppPreferences.DEFAULT_PRESSURE_MODIFIER_AMOUNT,
    val stickSurfaceMode: Boolean = false,
    val controlLayouts: Map<String, OverlayControlLayout> = AppPreferences.defaultOverlayControlLayouts(),
    val fpsOverlayMode: Int = FPS_OVERLAY_MODE_DETAILED,
    val performanceOverlayHeader: String = "",
    val toastMessage: String? = null,
    val statusMessage: String? = null,
    val currentSlot: Int = 1,
    val renderer: Int = RendererDefaults.defaultForHardware(),
    val upscale: Float = 1f,
    val aspectRatio: Int = 1,
    val localMultiplayerMode: Int = AppPreferences.LOCAL_MULTIPLAYER_OFF,
    val displayCrop: DisplayCrop = DisplayCrop.None,
    val cheatsGameKey: String? = null,
    val availableCheats: List<CheatBlock> = emptyList(),
    val frameLimitEnabled: Boolean = true,
    val fastForwardSpeed: Float = AppPreferences.DEFAULT_FAST_FORWARD_SPEED,
    val targetFps: Int = 0,
    val ntscFramerate: Float = AppPreferences.DEFAULT_NTSC_FRAMERATE,
    val palFramerate: Float = AppPreferences.DEFAULT_PAL_FRAMERATE,
    val currentGameTitle: String = "",
    val currentGameSubtitle: String = "",
    val currentGameCoverPath: String? = null,
    val gameSettingsProfileActive: Boolean = false,
    val perGameCoreOptions: Map<String, String> = emptyMap(),
    val currentSlotLastModified: Long = 0L,
    val currentSlotPreviewPath: String? = null,
    val autoSaveEnabled: Boolean = false,
    val autoSaveIntervalMinutes: Int = 1,
    val autoSaveOnExit: Boolean = false,
    val autoLoadOnStart: Boolean = false,
    val autoSaveLastModified: Long = 0L,
    val autoSavePreviewPath: String? = null,
    /** Bumped whenever slot previews are re-resolved, even if the path is unchanged. */
    /** Preview file times: a slot keeps its preview path across overwrites. */
    val currentSlotPreviewVersion: Long = 0L,
    val autoSavePreviewVersion: Long = 0L,
    val isAutoSaveInProgress: Boolean = false,
    val showDebugOptions: Boolean = false,
    val isJitProfilerActive: Boolean = false,
    val isHangTraceActive: Boolean = false,
    val audioVolume: Int = AudioDefaults.VOLUME_DEFAULT,
    val audioMuted: Boolean = false,
)

private data class EmulationLaunchConfig(
    val gpuDriverPath: String?,
    val biosPath: String?,
    val emulatorDataPath: String?,
    val renderer: Int,
    val upscaleMultiplier: Float,
    val gpuHardwareProfile: Int,
    val aspectRatio: Int,
    val localMultiplayerMode: Int,
    val displayCrop: DisplayCrop,
    val audioVolume: Int,
    val audioMuted: Boolean,
    val audioOutputLatencyMs: Int,
    val audioMinimalOutputLatency: Boolean,
    val frameLimitEnabled: Boolean,
    val vSyncEnabled: Boolean,
    val fastForwardSpeed: Float,
    val targetFps: Int,
    val ntscFramerate: Float,
    val palFramerate: Float,
    val shaderChainEnabled: Boolean,
    val shaderChainPreset: String,
    val pressureModifierAmount: Int,
)

private data class LiveRuntimeSnapshot(
    val showFps: Boolean,
    val fpsOverlayMode: Int,
    val confirmSaveLoadActions: Boolean,
    val backButtonExitsGame: Boolean,
    val renderer: Int,
    val upscale: Float,
    val aspectRatio: Int,
    val localMultiplayerMode: Int,
    val displayCrop: DisplayCrop,
    val frameLimitEnabled: Boolean,
    val fastForwardSpeed: Float,
    val racingMode: Boolean,
    val stickyButtons: Set<String>,
    val touchscreenRightStick: Boolean,
    val touchscreenRightStickSensitivity: Int,
    val touchscreenLeftStick: Boolean,
    val touchscreenLeftStickSensitivity: Int,
    val touchHaptics: Boolean,
    val touchHapticsPreset: Int,
    val touchHapticsStrength: Int,
    val touchControlVisualStyle: TouchControlVisualStyle,
    val touchControlPressEffect: TouchControlPressEffect,
    val gyroMode: Int,
    val gyroStickTarget: Int,
    val lightGunAimSource: Int,
    val lightGunCursorEnabled: Boolean,
    val arcadeDevice1: Int,
    val arcadeDevice2: Int,
    val gyroSensitivity: Int,
    val gyroSmoothing: Int,
    val gyroInvertX: Boolean,
    val gyroInvertY: Boolean,
    val gamepadRightStickUpToR2: Boolean,
    val gamepadRightStickDownToL2: Boolean,
    val gamepadButtonHaptics: Boolean,
    val gamepadStickDeadzone: Int,
    val gamepadLeftStickSensitivity: Int,
    val gamepadRightStickSensitivity: Int,
    val gamepadLeftStickNegativeDeadzone: Int,
    val gamepadRightStickNegativeDeadzone: Int,
    val gamepadLeftStickAntiDeadzone: Int,
    val gamepadRightStickAntiDeadzone: Int,
    val gamepadLeftStickCurve: Int,
    val gamepadRightStickCurve: Int,
    val gamepadBindingsByPad: Map<Int, Map<String, Int>>,
    val pressureModifierAmount: Int,
    val autoSaveOnExit: Boolean,
    val autoLoadOnStart: Boolean,
    val targetFps: Int,
    val ntscFramerate: Float,
    val palFramerate: Float,
)

class EmulationViewModel(application: Application) : AndroidViewModel(application) {
    private companion object {
        const val TAG = "EmulationViewModel"
        private const val AUTO_SAVE_SLOT = 0
        private const val PLAY_TIME_LOCAL_CACHE_INTERVAL_MS = 60_000L
        private const val PLAY_TIME_CLOUD_SYNC_INTERVAL_MS = 10L * 60_000L
        private val SAVE_STATE_FILE_REGEX = Regex("""^(.+?)\.(\d{2})\.rstate$""")
    }


    private val preferences = AppPreferences(application)
    private val cheatRepository = CheatRepository(application)
    private val remoteContentCatalogRepository = RemoteContentCatalogRepository(application)
    private val perGameSettingsRepository = PerGameSettingsRepository(application)
    private val retroArchShaderRepository = RetroArchShaderRepository(application)
    private val gameRepository = GameRepository()
    private val libraryCacheRepository = GameLibraryCacheRepository(getApplication())
    private val saveStateRepository = SaveStateRepository(application)
    private val playerProfileRepository = PlayerProfileRepository(application)
    private val playTimeSyncCacheRepository = PlayTimeSyncCacheRepository(application)
    private val playTimeSessionTracker = PlayTimeSessionTracker(PlayTimeRepository(application)) { session ->
        playerProfileRepository.recordRecentSession(session)
    }
    /** The local play-time session opens on the first second of play, once the core knows the console. */
    private var playTimeSessionPending = false
    private val performanceCpuName = MobileSocNameMapper.currentDeviceName()
    private val performanceGpuName = GpuHardwareProfiles.gpuDisplayName()
    private val androidGamePerformance = AndroidGamePerformance(application)
    private val _uiState = MutableStateFlow(
        EmulationUiState(performanceOverlayHeader = buildPerformanceOverlayHeader(application))
    )
    private val _keyboardMouseOverride = MutableStateFlow<KeyboardMouseSettings?>(null)
    val keyboardMouseOverride: StateFlow<KeyboardMouseSettings?> =
        _keyboardMouseOverride.asStateFlow()
    // Kept outside EmulationUiState: that data class is near the JVM 255-argument
    // limit. The cheat pack browser is menu-scoped and must outlive the menu, so
    // its downloads and catalog cache are owned here instead of by the composable.
    private val _cheatPackBrowser = MutableStateFlow(CheatPackBrowserState())
    internal val cheatPackBrowser: StateFlow<CheatPackBrowserState> = _cheatPackBrowser.asStateFlow()
    private var cheatPackCatalogJob: Job? = null
    private var cheatPackInstallJob: Job? = null
    // The in-game Shaders tab keeps its own state: effective selection is
    // resolved from the per-game profile plus the app-wide preference, and
    // pack downloads must survive the menu being closed.
    private val _shaderBrowser = MutableStateFlow(ShaderBrowserState())
    internal val shaderBrowser: StateFlow<ShaderBrowserState> = _shaderBrowser.asStateFlow()
    private var shaderBrowserJob: Job? = null
    private var shaderBrowserRefreshGeneration = 0L
    private var shaderPackInstallJob: Job? = null
    private val shaderSelectionMutex = Mutex()

    private val profileWriteMutex = Mutex()

    /**
     * Writes a game profile off the main thread, one change after another in the order they were
     * made. Finishes even when the game is closed meanwhile: the setting is already on the screen.
     */
    private suspend fun <T> onProfileWriter(block: suspend () -> T): T = withContext(NonCancellable) {
        profileWriteMutex.withLock { withContext(Dispatchers.IO) { block() } }
    }
    // Derive terminal presentation from authoritative runtime state. Deferred
    // startup/save-load coroutines cannot overwrite a fatal error with Running.
    val uiState: StateFlow<EmulationUiState> = combine(_uiState, EmulatorBridge.runtimeFailure) {
        state, failure -> state.withRuntimeFailure(failure)
    }.stateIn(viewModelScope, SharingStarted.Eagerly,
        _uiState.value.withRuntimeFailure(EmulatorBridge.runtimeFailure.value))
    // Both change by themselves while the game runs. Kept out of the state, so that the whole
    // game screen and its menu are not composed again every second for them.
    private val _activePlayTimeMs = MutableStateFlow(0L)
    val activePlayTimeMs: StateFlow<Long> = _activePlayTimeMs
    private val _performance = MutableStateFlow(EmulationPerformance())
    val performance: StateFlow<EmulationPerformance> = combine(_performance, EmulatorBridge.runtimeFailure) {
        performance, failure -> performance.withRuntimeFailure(failure)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, EmulationPerformance())
    private val lifecycleMutex = Mutex()
    @Volatile private var hostForeground = true
    private var pausedForBackground = false
    @Volatile
    private var isShuttingDown = false
    @Volatile
    private var cancelPendingStart = false
    @Volatile
    private var currentGameTitle: String = ""
    @Volatile
    private var currentGamePath: String? = null
    @Volatile
    private var currentGameSerial: String = ""
    @Volatile
    private var currentGameRegionLabel: String = ""
    @Volatile
    private var currentGameCoverArtPath: String? = null
    @Volatile
    private var currentGameCrc: String = ""
    @Volatile
    private var currentGameSource: String = ""
    /** Per-game core option overrides resolved at launch, applied after boot. */
    private var pendingPerGameCoreOptions: Map<String, String> = emptyMap()
    private var currentTouchControlsLayoutProfile: TouchControlsLayoutProfile? = null
    private val segaTouchPreferences = SegaTouchLayoutPreferences(application)
    private var currentTouchPlatform = EmulationPlatform.DREAMCAST
    @Volatile private var currentTouchPlatformIdentity: String? = null
    private var currentGlobalSegaTouchProfile: SegaTouchLayoutProfile? = null
    private var segaTouchProfileJob: Job? = null
    private var currentCustomTouchControlsProfile: CustomTouchControlLibrary? = null
    /** App-wide interface values; the running game's overrides are layered on top, never written here. */
    @Volatile
    private var globalInterfaceSettings = PerGameInterfaceSettings()
    /** The running game's sparse interface overrides from the per-game manager; null = follow the app settings. */
    @Volatile
    private var currentInterfaceSettingsProfile: PerGameInterfaceSettings? = null
    private var lastAutoSavePlayTimeMs: Long = 0L
    @Volatile
    private var currentGameIsArcade: Boolean = false
    private var pendingPlayTimeSyncMs: Long = 0L
    private var playTimeSyncJob: Job? = null
    private var savePreviewJob: Job? = null
    private var lastCloudPlayTimeSyncAtMs: Long = 0L
    private var shouldCountCurrentProfileSession = false
    // Sessions that must never enter persistent player stats stay untracked.
    private var shouldTrackCurrentProfilePlayTime = false
    private val playTimeSyncMutex = Mutex()
    init {
        viewModelScope.launch {
            EmulatorBridge.rendererFallbackRequested.collect { requested ->
                if (requested != null) viewModelScope.launch { handleRendererFallback(requested) }
            }
        }
        viewModelScope.launch {
            preferences.migrateOverlayLayoutIfNeeded()
        }
        viewModelScope.launch {
            uiState
                .map { state ->
                    resolveAndroidGamePhase(
                        isStarting = state.isStarting,
                        isRunning = state.isRunning,
                        isPaused = state.isPaused,
                        showMenu = state.showMenu
                    )
                }
                .distinctUntilChanged()
                .collect(androidGamePerformance::update)
        }
    }

    private inline fun applyGlobalRuntimePreferenceUpdate(
        crossinline transform: (EmulationUiState) -> EmulationUiState
    ) {
        val current = _uiState.value
        // A running game session owns its per-game overrides: a late global
        // preference emission must not overwrite them (e.g. upscale 2x set in
        // the in-game menu being reset to the global 1x a moment later).
        if (current.gameSettingsProfileActive || activePerGameKey() != null) return
        _uiState.value = transform(current)
        syncNativePerformanceOverlayState(_uiState.value)
        syncGamepadRuntimeSettings(_uiState.value)
    }

    private fun effectiveInterfaceSettings(): PerGameInterfaceSettings =
        currentInterfaceSettingsProfile?.resolveAgainst(globalInterfaceSettings) ?: globalInterfaceSettings

    private fun applyInterfaceSettings(state: EmulationUiState): EmulationUiState =
        state.withInterfaceSettings(effectiveInterfaceSettings())

    /** Re-applies the effective interface settings to the live state after the global or game values changed. */
    private fun publishInterfaceSettings() {
        val autoSaveWasEnabled = _uiState.value.autoSaveEnabled
        val updated = applyInterfaceSettings(_uiState.value)
        _uiState.value = updated
        if (!autoSaveWasEnabled && updated.autoSaveEnabled) {
            lastAutoSavePlayTimeMs = _activePlayTimeMs.value
        }
        syncNativePerformanceOverlayState(updated)
    }

    private fun applyGlobalInterfacePreferenceUpdate(transform: (PerGameInterfaceSettings) -> PerGameInterfaceSettings) {
        globalInterfaceSettings = transform(globalInterfaceSettings).sanitized()
        publishInterfaceSettings()
    }

    private fun setInterfaceSettingsProfile(profile: PerGameInterfaceSettings?) {
        currentInterfaceSettingsProfile = profile?.sanitized()?.takeIf { it.providedKeys.isNotEmpty() }
    }

    /**
     * In-game interface edits keep their app-wide meaning, except for a setting the running game
     * overrides in the per-game manager: that edit updates the game's own value, so it sticks
     * instead of being masked by the override.
     */
    private suspend fun persistInterfaceSetting(
        key: String,
        transform: (PerGameInterfaceSettings) -> PerGameInterfaceSettings,
        persistGlobal: suspend () -> Unit
    ) {
        val gameKey = activePerGameKey()
        val profile = currentInterfaceSettingsProfile
        if (gameKey != null && profile != null && key in profile.providedKeys) {
            val updated = transform(profile.resolveAgainst(globalInterfaceSettings))
                .copy(providedKeys = profile.providedKeys)
                .sanitized()
            onProfileWriter {
                perGameSettingsRepository.edit(gameKey) { existing ->
                    existing?.copy(
                        interfaceSettings = updated,
                        providedKeys = existing.providedKeys?.plus("interfaceSettings")
                    )
                }
            }
            if (activePerGameKey() != gameKey) return
            currentInterfaceSettingsProfile = updated
            publishInterfaceSettings()
        } else {
            persistGlobal()
            applyGlobalInterfacePreferenceUpdate(transform)
        }
    }

    private fun syncNativePerformanceOverlayState(state: EmulationUiState) {
        // The second screen's monitor needs the FPS figures even while the on-screen counter is off.
        val visible = state.showFps || companionPerformanceRequested
        val detailed = state.showFps && state.fpsOverlayMode != FPS_OVERLAY_MODE_SIMPLE
        NativeApp.setPerformanceMetricsEnabled(visible = visible, detailed = detailed)
    }

    private fun syncGamepadRightStickTriggerMapping(state: EmulationUiState) {
        GamepadManager.setRightStickTriggerMapping(
            upToR2 = state.gamepadRightStickUpToR2,
            downToL2 = state.gamepadRightStickDownToL2
        )
    }

    private fun syncGamepadRuntimeSettings(state: EmulationUiState) {
        syncGamepadRightStickTriggerMapping(state)
        GamepadManager.setButtonHapticsEnabled(
            enabled = state.gamepadButtonHaptics,
            strengthPercent = state.touchHapticsStrength,
            preset = state.touchHapticsPreset
        )
    }

    private fun refreshKeyboardMouseOverride() {
        val override = activePerGameKey()
            ?.let(perGameSettingsRepository::get)
            ?.keyboardMouse
        _keyboardMouseOverride.value = override
        KeyboardMouseManager.setPerGameOverride(override)
    }

    fun setKeyboardMouseSettings(settings: KeyboardMouseSettings?) {
        viewModelScope.launch {
            val gameKey = activePerGameKey() ?: return@launch
            val newProfile = PerGameSettings(
                gameKey = gameKey,
                gameTitle = resolvePerGameTitle(_uiState.value),
                gameSerial = currentGameSerial.takeIf { it.isNotBlank() },
                // A new profile only carries the keyboard/mouse override; every
                // other setting must keep inheriting the current global values.
                providedKeys = emptySet()
            )
            onProfileWriter {
                perGameSettingsRepository.edit(gameKey) { (it ?: newProfile).withKeyboardMouseSettings(settings) }
            }
            refreshKeyboardMouseOverride()
        }
    }

    private fun stopHiddenDebugTools(state: EmulationUiState) {
        if (!state.isJitProfilerActive && !state.isHangTraceActive) return
        viewModelScope.launch {
            if (state.isJitProfilerActive) {
                EmulatorBridge.stopJitProfiler()
            }
            if (state.isHangTraceActive) {
                EmulatorBridge.stopHangTrace()
            }
            _uiState.update { it.copy(
                isJitProfilerActive = false,
                isHangTraceActive = false
            ) }
        }
    }

    init {
        viewModelScope.launch {
            NativeApp.timeControlMode.collect { mode ->
                val transport = when (mode) {
                    1 -> EmulationTransportMode.FastForward
                    2 -> EmulationTransportMode.Rewind
                    else -> EmulationTransportMode.None
                }
                if (_uiState.value.transportMode != transport) {
                    _uiState.update { it.copy(transportMode = transport) }
                }
            }
        }
        viewModelScope.launch {
            preferences.overlayShow.collect { enabled ->
                applyGlobalInterfacePreferenceUpdate { it.copy(overlayShow = enabled) }
            }
        }
        viewModelScope.launch {
            preferences.showFps.collect { enabled ->
                applyGlobalRuntimePreferenceUpdate { it.copy(showFps = enabled) }
            }
        }
        viewModelScope.launch {
            preferences.overlayLayoutSnapshot.collect { snapshot ->
                applyOverlayLayoutSnapshot(snapshot)
            }
        }
        viewModelScope.launch {
            preferences.touchControlVisualStyle.collect { style ->
                val override = withContext(Dispatchers.IO) {
                    activePerGameKey()
                        ?.let(perGameSettingsRepository::get)
                        ?.touchControlVisualStyle
                }
                _uiState.update { it.copy(touchControlVisualStyle = override ?: style) }
            }
        }
        viewModelScope.launch {
            preferences.touchControlPressEffect.collect { effect ->
                val override = withContext(Dispatchers.IO) {
                    activePerGameKey()
                        ?.let(perGameSettingsRepository::get)
                        ?.touchControlPressEffect
                }
                _uiState.update { it.copy(touchControlPressEffect = override ?: effect) }
            }
        }
        viewModelScope.launch {
            preferences.customTouchControls.collect { library ->
                _uiState.value = resolvedTouchState(_uiState.value.copy(
                    customTouchControls = currentCustomTouchControlsProfile ?: library
                ))
            }
        }
        viewModelScope.launch {
            preferences.gameMenuLayoutStyle.collect { style ->
                _uiState.update { it.copy(gameMenuLayoutStyle = style) }
            }
        }
        viewModelScope.launch {
            preferences.gameMenuTabOrder.collect { order ->
                _uiState.update { it.copy(gameMenuTabOrder = order) }
            }
        }
        viewModelScope.launch {
            preferences.hiddenGameMenuTabs.collect { hidden ->
                _uiState.update { it.copy(hiddenGameMenuTabs = hidden) }
            }
        }
        viewModelScope.launch {
            preferences.gameMenuSectionOrder.collect { order ->
                _uiState.update { it.copy(gameMenuSectionOrder = order) }
            }
        }
        viewModelScope.launch {
            preferences.hiddenGameMenuSections.collect { hidden ->
                _uiState.update { it.copy(hiddenGameMenuSections = hidden) }
            }
        }
        viewModelScope.launch {
            preferences.fpsOverlayMode.collect { mode ->
                applyGlobalRuntimePreferenceUpdate { it.copy(fpsOverlayMode = mode) }
            }
        }
        viewModelScope.launch {
            preferences.fpsOverlayCorner.collect { corner ->
                applyGlobalInterfacePreferenceUpdate { it.copy(fpsOverlayCorner = corner) }
            }
        }
        viewModelScope.launch {
            preferences.fpsOverlayScale.collect { scale ->
                applyGlobalInterfacePreferenceUpdate { it.copy(fpsOverlayScale = scale) }
            }
        }
        viewModelScope.launch {
            preferences.fpsOverlayMetrics.collect { metrics ->
                applyGlobalInterfacePreferenceUpdate { it.copy(fpsOverlayMetrics = metrics) }
            }
        }
        viewModelScope.launch {
            preferences.showDebugOptions.collect { enabled ->
                val state = _uiState.value
                _uiState.value = state.copy(showDebugOptions = enabled)
                if (!enabled) {
                    stopHiddenDebugTools(state)
                }
            }
        }
        viewModelScope.launch {
            preferences.compactControls.collect { enabled ->
                _uiState.update { it.copy(compactControls = enabled) }
            }
        }
        viewModelScope.launch {
            preferences.gamepadStickDeadzone.collect { value ->
                _uiState.update { it.copy(gamepadStickDeadzone = value) }
            }
        }
        viewModelScope.launch {
            preferences.invertLeftStick.collect { enabled ->
                applyGlobalInterfacePreferenceUpdate { it.copy(invertLeftStick = enabled) }
            }
        }
        viewModelScope.launch {
            preferences.invertRightStick.collect { enabled ->
                applyGlobalInterfacePreferenceUpdate { it.copy(invertRightStick = enabled) }
            }
        }
        viewModelScope.launch {
            preferences.invertLeftStickHorizontal.collect { enabled ->
                applyGlobalInterfacePreferenceUpdate { it.copy(invertLeftStickHorizontal = enabled) }
            }
        }
        viewModelScope.launch {
            preferences.invertRightStickHorizontal.collect { enabled ->
                applyGlobalInterfacePreferenceUpdate { it.copy(invertRightStickHorizontal = enabled) }
            }
        }
        viewModelScope.launch {
            preferences.gamepadLeftStickSensitivity.collect { value ->
                _uiState.update { it.copy(gamepadLeftStickSensitivity = value) }
            }
        }
        viewModelScope.launch {
            preferences.gamepadRightStickSensitivity.collect { value ->
                _uiState.update { it.copy(gamepadRightStickSensitivity = value) }
            }
        }
        viewModelScope.launch {
            preferences.gamepadLeftStickNegativeDeadzone.collect { value ->
                applyGlobalRuntimePreferenceUpdate { it.copy(gamepadLeftStickNegativeDeadzone = value) }
            }
        }
        viewModelScope.launch {
            preferences.gamepadRightStickNegativeDeadzone.collect { value ->
                applyGlobalRuntimePreferenceUpdate { it.copy(gamepadRightStickNegativeDeadzone = value) }
            }
        }
        viewModelScope.launch {
            preferences.gamepadLeftStickAntiDeadzone.collect { value ->
                applyGlobalRuntimePreferenceUpdate { it.copy(gamepadLeftStickAntiDeadzone = value) }
            }
        }
        viewModelScope.launch {
            preferences.gamepadRightStickAntiDeadzone.collect { value ->
                applyGlobalRuntimePreferenceUpdate { it.copy(gamepadRightStickAntiDeadzone = value) }
            }
        }
        viewModelScope.launch {
            preferences.gamepadLeftStickCurve.collect { value ->
                applyGlobalRuntimePreferenceUpdate { it.copy(gamepadLeftStickCurve = value) }
            }
        }
        viewModelScope.launch {
            preferences.gamepadRightStickCurve.collect { value ->
                applyGlobalRuntimePreferenceUpdate { it.copy(gamepadRightStickCurve = value) }
            }
        }
        viewModelScope.launch {
            preferences.gamepadRightStickUpToR2.collect { enabled ->
                applyGlobalRuntimePreferenceUpdate { it.copy(gamepadRightStickUpToR2 = enabled) }
            }
        }
        viewModelScope.launch {
            preferences.gamepadRightStickDownToL2.collect { enabled ->
                applyGlobalRuntimePreferenceUpdate { it.copy(gamepadRightStickDownToL2 = enabled) }
            }
        }
        viewModelScope.launch {
            preferences.gamepadButtonHaptics.collect { enabled ->
                applyGlobalRuntimePreferenceUpdate { it.copy(gamepadButtonHaptics = enabled) }
            }
        }
        viewModelScope.launch {
            preferences.pressureModifierAmount.collect { amount ->
                applyGlobalRuntimePreferenceUpdate { it.copy(pressureModifierAmount = amount.coerceIn(1, 100)) }
            }
        }
        viewModelScope.launch {
            preferences.confirmSaveLoadActions.collect { enabled ->
                applyGlobalRuntimePreferenceUpdate { it.copy(confirmSaveLoadActions = enabled) }
            }
        }
        viewModelScope.launch {
            preferences.backButtonExitsGame.collect { enabled ->
                _uiState.update { it.copy(backButtonExitsGame = enabled) }
            }
        }
        viewModelScope.launch {
            preferences.keepScreenOn.collect { enabled ->
                applyGlobalInterfacePreferenceUpdate { it.copy(keepScreenOn = enabled) }
            }
        }
        viewModelScope.launch {
            preferences.renderer.collect { value ->
                if (!currentTouchPlatform.isModel3) applyGlobalRuntimePreferenceUpdate { it.copy(renderer = value) }
            }
        }
        viewModelScope.launch {
            preferences.model3Renderer.collect { value ->
                if (currentTouchPlatform.isModel3) applyGlobalRuntimePreferenceUpdate { it.copy(renderer = value) }
            }
        }
        viewModelScope.launch {
            preferences.upscaleMultiplier.collect { value ->
                applyGlobalRuntimePreferenceUpdate { it.copy(upscale = value) }
            }
        }
        viewModelScope.launch {
            preferences.aspectRatio.collect { value ->
                applyGlobalRuntimePreferenceUpdate { it.copy(aspectRatio = value) }
            }
        }
        viewModelScope.launch {
            preferences.localMultiplayerMode.collect { value ->
                applyGlobalRuntimePreferenceUpdate { it.copy(localMultiplayerMode = value) }
            }
        }
        viewModelScope.launch {
            preferences.displayCrop.collect { value ->
                applyGlobalRuntimePreferenceUpdate { it.copy(displayCrop = value) }
            }
        }
        viewModelScope.launch {
            preferences.frameLimitEnabled.collect { enabled ->
                applyGlobalRuntimePreferenceUpdate { it.copy(frameLimitEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            preferences.targetFps.collect { value ->
                applyGlobalRuntimePreferenceUpdate { it.copy(targetFps = value) }
            }
        }
        viewModelScope.launch {
            preferences.fastForwardSpeed.collect { value ->
                applyGlobalRuntimePreferenceUpdate { it.copy(fastForwardSpeed = value) }
            }
        }
        viewModelScope.launch {
            preferences.racingMode.collect { enabled ->
                applyGlobalRuntimePreferenceUpdate { it.copy(racingMode = enabled) }
            }
        }
        viewModelScope.launch {
            preferences.stickyButtons.collect { buttons ->
                applyGlobalRuntimePreferenceUpdate { it.copy(stickyButtons = buttons) }
            }
        }
        viewModelScope.launch {
            preferences.touchscreenRightStick.collect { enabled ->
                applyGlobalRuntimePreferenceUpdate { it.copy(touchscreenRightStick = enabled) }
            }
        }
        viewModelScope.launch {
            preferences.touchscreenRightStickSensitivity.collect { value ->
                applyGlobalRuntimePreferenceUpdate { it.copy(touchscreenRightStickSensitivity = value) }
            }
        }
        viewModelScope.launch {
            preferences.touchscreenLeftStick.collect { enabled ->
                applyGlobalRuntimePreferenceUpdate { it.copy(touchscreenLeftStick = enabled) }
            }
        }
        viewModelScope.launch {
            preferences.touchscreenLeftStickSensitivity.collect { value ->
                applyGlobalRuntimePreferenceUpdate { it.copy(touchscreenLeftStickSensitivity = value) }
            }
        }
        viewModelScope.launch {
            preferences.touchHaptics.collect { enabled ->
                applyGlobalRuntimePreferenceUpdate { it.copy(touchHaptics = enabled) }
            }
        }
        viewModelScope.launch {
            preferences.touchHapticsPreset.collect { value ->
                applyGlobalRuntimePreferenceUpdate { it.copy(touchHapticsPreset = value) }
            }
        }
        viewModelScope.launch {
            preferences.touchHapticsStrength.collect { value ->
                applyGlobalRuntimePreferenceUpdate { it.copy(touchHapticsStrength = value) }
            }
        }
        viewModelScope.launch { preferences.gyroMode.collect { value -> applyGlobalRuntimePreferenceUpdate { it.copy(gyroMode = value) } } }
        viewModelScope.launch { preferences.gyroStickTarget.collect { value -> applyGlobalRuntimePreferenceUpdate { it.copy(gyroStickTarget = value) } } }
        viewModelScope.launch { preferences.lightGunAimSource.collect { value -> applyGlobalRuntimePreferenceUpdate { it.copy(lightGunAimSource = value) } } }
        viewModelScope.launch { preferences.lightGunCursorEnabled.collect { value -> applyGlobalRuntimePreferenceUpdate { it.copy(lightGunCursorEnabled = value) } } }
        viewModelScope.launch { preferences.arcadeDevice1.collect { value -> applyGlobalRuntimePreferenceUpdate { it.copy(arcadeDevice1 = value) } } }
        viewModelScope.launch { preferences.arcadeDevice2.collect { value -> applyGlobalRuntimePreferenceUpdate { it.copy(arcadeDevice2 = value) } } }

        viewModelScope.launch { preferences.gyroSensitivity.collect { value -> applyGlobalRuntimePreferenceUpdate { it.copy(gyroSensitivity = value) } } }
        viewModelScope.launch { preferences.gyroSmoothing.collect { value -> applyGlobalRuntimePreferenceUpdate { it.copy(gyroSmoothing = value) } } }
        viewModelScope.launch { preferences.gyroInvertX.collect { value -> applyGlobalRuntimePreferenceUpdate { it.copy(gyroInvertX = value) } } }
        viewModelScope.launch { preferences.gyroInvertY.collect { value -> applyGlobalRuntimePreferenceUpdate { it.copy(gyroInvertY = value) } } }
        viewModelScope.launch {
            preferences.ntscFramerate.collect { value ->
                applyGlobalRuntimePreferenceUpdate { it.copy(ntscFramerate = value) }
            }
        }
        viewModelScope.launch {
            preferences.palFramerate.collect { value ->
                applyGlobalRuntimePreferenceUpdate { it.copy(palFramerate = value) }
            }
        }
        viewModelScope.launch {
            preferences.autoSaveEnabled.collect { enabled ->
                applyGlobalInterfacePreferenceUpdate { it.copy(autoSaveEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            preferences.autoSaveIntervalMinutes.collect { value ->
                applyGlobalInterfacePreferenceUpdate { it.copy(autoSaveIntervalMinutes = value.coerceIn(1, 999)) }
            }
        }

        viewModelScope.launch {
            while (isActive) {
                delay(250.milliseconds)
                pollNativePerformanceMetrics()
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(1_000.milliseconds)
                tickActivePlayTimeAndAutoSave()
            }
        }
        syncNativePerformanceOverlayState(_uiState.value)
    }

    private fun tickActivePlayTimeAndAutoSave() {
        val state = _uiState.value
        if (!state.isRunning || state.isStarting || state.isPaused || state.showMenu || isShuttingDown ||
            EmulatorBridge.runtimeFailure.value != null) {
            return
        }

        val nextPlayTimeMs = _activePlayTimeMs.value + 1_000L
        _activePlayTimeMs.value = nextPlayTimeMs
        if (playTimeSessionPending) {
            playTimeSessionPending = false
            currentGamePath?.takeIf { it.isNotBlank() }?.let { sessionPath ->
                playTimeSessionTracker.begin(
                    gamePath = sessionPath,
                    serial = currentGameSerial,
                    title = currentGameTitle,
                    coverArtPath = currentGameCoverArtPath,
                    platform = com.sbro.emucoreh.core.CoreRuntime.platform.takeIf { it.coreId != 0 }?.name,
                    startedAt = System.currentTimeMillis() - 1_000L
                )
            }
        }
        playTimeSessionTracker.onActiveTick(nextPlayTimeMs)
        if (shouldTrackCurrentProfilePlayTime) {
            pendingPlayTimeSyncMs += 1_000L
            if (pendingPlayTimeSyncMs >= PLAY_TIME_LOCAL_CACHE_INTERVAL_MS) {
                schedulePlayTimeSync()
            }
        }

        val intervalMs = state.autoSaveIntervalMinutes.coerceIn(1, 999) * 60_000L
        if (!state.autoSaveEnabled ||
            state.isActionInProgress ||
            state.isAutoSaveInProgress ||
            nextPlayTimeMs - lastAutoSavePlayTimeMs < intervalMs
        ) {
            return
        }

        lastAutoSavePlayTimeMs = nextPlayTimeMs
        performAutoSave()
    }

    private fun schedulePlayTimeSync() {
        if (playTimeSyncJob?.isActive == true) return
        playTimeSyncJob = viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    cachePendingPlayTime()
                    flushCachedPlayTimeIfDue(force = false)
                }
            } finally {
                playTimeSyncJob = null
            }
        }
    }

    private suspend fun cachePendingPlayTime() {
        playTimeSyncMutex.withLock {
            if (!shouldTrackCurrentProfilePlayTime) {
                pendingPlayTimeSyncMs = 0L
                shouldCountCurrentProfileSession = false
                return@withLock
            }
            val durationMs = pendingPlayTimeSyncMs
            if (durationMs <= 0L) return@withLock
            val path = currentGamePath
            val title = currentGameTitle
            val serial = currentGameSerial.takeIf { it.isNotBlank() }
            val coverArtPath = currentGameCoverArtPath
            pendingPlayTimeSyncMs = 0L
            val cached = runCatching {
                playTimeSyncCacheRepository.add(
                    PlayerPlayTimeDelta(
                        gamePath = path,
                        title = title,
                        serial = serial,
                        coverArtPath = coverArtPath,
                        durationMs = durationMs,
                        sessionCount = if (shouldCountCurrentProfileSession) 1L else 0L,
                        arcade = currentGameIsArcade,
                        platform = com.sbro.emucoreh.core.CoreRuntime.platform.takeIf { it.coreId != 0 }?.name
                    )
                )
            }.isSuccess
            if (cached) {
                shouldCountCurrentProfileSession = false
            } else {
                pendingPlayTimeSyncMs += durationMs
            }
        }
    }

    private suspend fun flushCachedPlayTimeIfDue(force: Boolean) {
        val nowMs = System.currentTimeMillis()
        val lastSyncAtMs = maxOf(lastCloudPlayTimeSyncAtMs, playTimeSyncCacheRepository.getLastCloudSyncAtMs())
        if (!force && nowMs - lastSyncAtMs < PLAY_TIME_CLOUD_SYNC_INTERVAL_MS) {
            return
        }
        if (!playerProfileRepository.hasSignedInUser()) {
            return
        }
        val entries = playTimeSyncCacheRepository.drain()
        if (entries.isEmpty()) return
        val synced = runCatching {
            playerProfileRepository.recordPlayTimeBatch(entries)
        }.isSuccess
        if (synced) {
            lastCloudPlayTimeSyncAtMs = nowMs
            playTimeSyncCacheRepository.setLastCloudSyncAtMs(nowMs)
        } else {
            playTimeSyncCacheRepository.restore(entries)
        }
    }

    private suspend fun syncPendingPlayTime(forceCloud: Boolean = true) {
        cachePendingPlayTime()
        flushCachedPlayTimeIfDue(force = forceCloud)
    }

    private fun syncCachedPlayTimeInBackground(forceCloud: Boolean = true) {
        val app = getApplication<Application>() as EmuCoreHApp
        app.applicationScope.launch {
            flushCachedPlayTimeIfDue(force = forceCloud)
        }
    }

    private fun performAutoSave() {
        viewModelScope.launch(Dispatchers.IO) {
            saveAutoSaveSlot(allowWhileMenu = false, allowPaused = false, showActionProgress = false)
        }
    }

    private suspend fun saveAutoSaveSlot(
        allowWhileMenu: Boolean,
        allowPaused: Boolean,
        showActionProgress: Boolean
    ): Boolean {
        val path = currentGamePath ?: return false
        val previousModified = saveStateLastModified(path, AUTO_SAVE_SLOT)
        val before = _uiState.value
        _uiState.value = before.copy(
            isAutoSaveInProgress = true,
            isActionInProgress = if (showActionProgress) true else before.isActionInProgress,
            actionLabel = if (showActionProgress) "saving" else before.actionLabel
        )
        val scheduled = lifecycleMutex.withLock {
            val state = _uiState.value
            if (isShuttingDown ||
                !state.isRunning ||
                (!allowPaused && state.isPaused) ||
                (!allowWhileMenu && state.showMenu)
            ) {
                false
            } else {
                try {
                    EmulatorBridge.saveState(AUTO_SAVE_SLOT)
                } catch (_: Exception) {
                    false
                }
            }
        }
        val success = scheduled && waitForSaveStateUpdate(path, AUTO_SAVE_SLOT, previousModified)
        val after = _uiState.value
        _uiState.value = after.copy(
            isAutoSaveInProgress = false,
            isActionInProgress = if (showActionProgress) false else after.isActionInProgress,
            actionLabel = if (showActionProgress) null else after.actionLabel
        )
        refreshSaveStateMetadata()
        AppAnalytics.logSaveStateAction(action = "save", automatic = true, success = success)
        return success
    }

    private var companionPerformanceRequested = false

    internal fun setCompanionPerformanceRequested(requested: Boolean) {
        if (companionPerformanceRequested != requested) {
            companionPerformanceRequested = requested
            syncNativePerformanceOverlayState(_uiState.value)
        }
    }

    private fun pollNativePerformanceMetrics() {
        val state = _uiState.value
        if (!state.isRunning || isShuttingDown || state.isPaused || (!state.showFps && !companionPerformanceRequested)) return
        val raw = NativeApp.getPerformanceMetricsSnapshot().orEmpty()
        if (raw.isBlank()) return

        val parts = raw.split('\n', limit = 3)
        if (parts.size < 3) return
        val fps = parts[0].toFloatOrNull() ?: return
        val speedPercent = parts[1].toFloatOrNull() ?: return
        val overlayText = replacePerformanceGpuName(
            replacePerformanceCpuName(parts[2], performanceCpuName),
            performanceGpuName
        )
        _performance.value = EmulationPerformance(
            fps = "%.1f".format(fps),
            overlayText = overlayText,
            speedPercent = speedPercent,
            speedLevel = emulationSpeedLevel(speedPercent, overlayText, _performance.value.speedLevel)
        )
    }

    /**
     * True when the content is an arcade ROM set rather than a Dreamcast disc
     * image. Document URIs often carry no file extension in the path itself,
     * so the provider's display name is used there.
     */
    private fun isArcadeContentPath(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        val name = if (path.startsWith("content://")) {
            DocumentPathResolver.getDisplayName(getApplication(), path)
        } else {
            path.substringAfterLast('/')
        }
        return !DreamcastBios.requiresConsoleBios(false, name)
    }

    fun startEmulation(
        path: String?,
        slotToLoad: Int? = null,
        bootToBios: Boolean = false,
        rendererOverride: Int? = null
    ) {
        if (com.sbro.emucoreh.BuildConfig.DEBUG) Log.i(
            TAG,
            "startEmulation requested path=$path bootBios=$bootToBios"
        )
        if (_uiState.value.isStarting) {
            if (com.sbro.emucoreh.BuildConfig.DEBUG) Log.w(TAG, "startEmulation skipped because another start is in progress")
            return
        }
        val normalizedSlotToLoad = slotToLoad?.let { normalizeSaveSlot(it) }
        val hasPendingStateLoad = !bootToBios && normalizedSlotToLoad != null
        cancelPendingStart = false
        pausedForBackground = false
        if (pendingPlayTimeSyncMs > 0L) {
            val _ = runCatching {
                kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                    cachePendingPlayTime()
                }
            }
        }
        currentGamePath = if (bootToBios) null else path?.takeIf { it.isNotBlank() }
        currentTouchPlatformIdentity = null
        // Read the per-game touch profile synchronously so the very first rendered frame
        // already uses it; otherwise the global layout flashes while the game is starting.
        val launchProfile = if (!bootToBios) {
            currentGamePath?.let(perGameSettingsRepository::get)
        } else {
            null
        }
        currentTouchControlsLayoutProfile = launchProfile?.touchControlsLayout
        currentCustomTouchControlsProfile = launchProfile?.customTouchControls
        setInterfaceSettingsProfile(launchProfile?.interfaceSettings)
        _keyboardMouseOverride.value = launchProfile?.keyboardMouse
        KeyboardMouseManager.setPerGameOverride(launchProfile?.keyboardMouse)
        currentGameCoverArtPath = null
        lastAutoSavePlayTimeMs = 0L
        pendingPlayTimeSyncMs = 0L
        shouldCountCurrentProfileSession = false
        shouldTrackCurrentProfilePlayTime = false
        playTimeSessionPending = false
        playTimeSessionTracker.finish(_activePlayTimeMs.value)
        _activePlayTimeMs.value = 0L
        currentGameIsArcade = false
        _uiState.value = _uiState.value
            .copy(
                currentSlotLastModified = 0L,
                currentSlotPreviewPath = null,
                autoSaveLastModified = 0L,
                autoSavePreviewPath = null,
                isAutoSaveInProgress = false
            )
            .withTouchControlsProfile(
                layout = currentTouchControlsLayoutProfile,
                customControls = currentCustomTouchControlsProfile
            )
            .let { applyInterfaceSettings(it) }

        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(
                statusMessage = "status_preparing"
            ) }

            if (_uiState.value.isRunning || EmulatorBridge.hasValidVm() || com.sbro.emucoreh.core.CoreRuntime.hasSession()) {
                performShutdown()
                delay(300.milliseconds)
                if (com.sbro.emucoreh.core.CoreRuntime.hasSession()) {
                    _uiState.update { it.copy(isStarting = false, toastMessage = "launch_failed") }
                    return@launch
                }
            }
            // Shutdown clears the previous crash/profile identity; restore the new request
            // before reading its overrides or persisting editor changes.
            currentGamePath = if (bootToBios) null else path?.takeIf { it.isNotBlank() }

            var finalLaunchPath: String? = null
            lifecycleMutex.withLock {
                if (isShuttingDown || cancelPendingStart) return@launch

                _uiState.update { it.copy(
                    isStarting = true,
                    launchFailed = false,
                    statusMessage = "status_checking_bios"
                ) }

                configureTouchPlatform(if (bootToBios || path.isNullOrBlank()) EmulationPlatform.DREAMCAST
                    else com.sbro.emucoreh.core.SegaPlatformDetector.detect(getApplication(), path))
                currentTouchPlatformIdentity = currentGamePath
                val config = loadLaunchConfig()
                if (currentTouchPlatform == EmulationPlatform.DREAMCAST ||
                    currentTouchPlatform == EmulationPlatform.SEGA_CD ||
                    currentTouchPlatform == EmulationPlatform.SEGA_32X || currentTouchPlatform.isSaturn) {
                    val savedBiosPaths = preferences.biosPaths.first()
                    if (savedBiosPaths.isNotEmpty()) {
                        com.sbro.emucoreh.core.BiosImport.restoreSelections(
                            getApplication(), savedBiosPaths,
                            force = if (currentTouchPlatform == EmulationPlatform.DREAMCAST)
                                !DreamcastBios.hasUsableBootRom(EmulatorStorage.flycastSystemDir(getApplication()).absolutePath)
                            else if (currentTouchPlatform.isSaturn) !com.sbro.emucoreh.core.SaturnBios.isInstalled(getApplication())
                            else if (currentTouchPlatform == EmulationPlatform.SEGA_32X)
                                com.sbro.emucoreh.core.Sega32XBios.Part.entries.any {
                                    !com.sbro.emucoreh.core.Sega32XBios.isInstalled(getApplication(), it)
                                }
                            else com.sbro.emucoreh.core.SegaCdBios.Region.entries.none {
                                com.sbro.emucoreh.core.SegaCdBios.isInstalled(getApplication(), it)
                            }
                        )
                    }
                }
                val renderer = if (currentTouchPlatform.isModel3) RendererDefaults.MODEL3_DEFAULT else rendererOverride ?: config.renderer
                com.sbro.emucoreh.core.CoreRuntime.selectedGpuDriverPath = config.gpuDriverPath

                _uiState.update { it.copy(
                    statusMessage = "status_applying_config"
                ) }
                delay(200.milliseconds)

                EmulatorBridge.applyRuntimeConfig(
                    biosPath = config.biosPath,
                    emulatorDataPath = config.emulatorDataPath,
                    renderer = renderer,
                    upscaleMultiplier = config.upscaleMultiplier,
                    gpuHardwareProfile = config.gpuHardwareProfile,
                    aspectRatio = config.aspectRatio,
                    localMultiplayerMode = config.localMultiplayerMode,
                    displayCrop = config.displayCrop,
                    audioVolume = config.audioVolume,
                    audioMuted = config.audioMuted,
                    audioOutputLatencyMs = config.audioOutputLatencyMs,
                    audioMinimalOutputLatency = config.audioMinimalOutputLatency,
                    frameLimitEnabled = config.frameLimitEnabled,
                    vSyncEnabled = config.vSyncEnabled,
                    fastForwardSpeed = config.fastForwardSpeed,
                    targetFps = config.targetFps,
                    ntscFramerate = config.ntscFramerate,
                    palFramerate = config.palFramerate,
                    shaderChainEnabled = config.shaderChainEnabled,
                    shaderChainPreset = config.shaderChainPreset,
                    pressureModifierAmount = config.pressureModifierAmount,
                )

                _uiState.update { it.copy(
                    statusMessage = "status_loading_game"
                ) }
                delay(200.milliseconds)

                // Detection opens SAF descriptors, so resolve the platform once
                // for both content preparation and the launch report.
                val launchPlatform = if (bootToBios || path.isNullOrBlank()) {
                    null
                } else {
                    com.sbro.emucoreh.core.SegaPlatformDetector.detect(getApplication(), path)
                }
                var missingParent: String? = null
                val launchPath = when {
                    bootToBios -> ""
                    path.isNullOrBlank() -> null
                    launchPlatform?.isModel3 == true -> {
                        runCatching { com.sbro.emucoreh.core.Model3ContentPreparer.prepare(getApplication(), path) }
                            .onFailure { if (com.sbro.emucoreh.BuildConfig.DEBUG) Log.e(TAG, "Unable to prepare Model 3 content", it) }
                            .onFailure { error ->
                                missingParent = generateSequence(error) { it.cause }
                                    .filterIsInstance<com.sbro.emucoreh.core.Model3ParentMissingException>()
                                    .firstOrNull()?.archive
                            }.getOrNull()
                    }
                    launchPlatform?.isSaturn == true -> {
                        runCatching { com.sbro.emucoreh.core.SaturnContentPreparer.prepare(getApplication(), path) }
                            .onFailure { if (com.sbro.emucoreh.BuildConfig.DEBUG) Log.e(TAG, "Unable to prepare Saturn content", it) }.getOrNull()
                    }
                    launchPlatform?.isSega == true -> {
                        // The previous session (including a failed one) has been unloaded above.
                        // Copy SAF content before taking CoreRuntime's lifecycle lock, so a
                        // background/surface-destroy callback cannot block on a large disc copy.
                        runCatching { com.sbro.emucoreh.core.JGenesisContentPreparer.prepare(getApplication(), path) }
                            .onFailure { if (com.sbro.emucoreh.BuildConfig.DEBUG) Log.e(TAG, "Unable to prepare Sega launch content", it) }.getOrNull()
                    }
                    else -> DocumentPathResolver.prepareGameLaunchPath(getApplication(), path)
                }

                if (!bootToBios && launchPath.isNullOrBlank()) {
                    AppAnalytics.logEmulationStartFailed(AnalyticsDimensions.launchType(bootToBios), "path_unavailable")
                    _uiState.update { it.copy(
                        isStarting = false,
                        launchFailed = true,
                        statusMessage = null,
                        toastMessage = missingParent?.let { "model3_parent_missing:$it" } ?: "launch_path_error"
                    ) }
                    delay(if (missingParent != null) 5000.milliseconds else 2500.milliseconds)
                    _uiState.update { it.copy(toastMessage = null) }
                    return@withLock
                }

                finalLaunchPath = launchPath
                if (com.sbro.emucoreh.BuildConfig.DEBUG) Log.i(TAG, "Prepared launch path=$launchPath originalPath=$path bootBios=$bootToBios")
                if (bootToBios) {
                    currentGameTitle = BIOS_SESSION_TITLE
                    currentGamePath = null
                    currentGameSerial = ""
                    currentGameRegionLabel = ""
                    currentGameCoverArtPath = null
                    currentGameCrc = ""
                    currentGameSource = "bios_only"
                    pendingPerGameCoreOptions = emptyMap()
                    setInterfaceSettingsProfile(null)
                    shouldCountCurrentProfileSession = false
                    shouldTrackCurrentProfilePlayTime = false
                    currentGameIsArcade = false
                    _uiState.update { it.copy(
                        currentGameTitle = currentGameTitle,
                        currentGameSubtitle = currentGameSubtitle(),
                        currentGameCoverPath = currentGameCoverArtPath,
                        gameSettingsProfileActive = false,
                        perGameCoreOptions = emptyMap(),
                        cheatsGameKey = null,
                        availableCheats = emptyList()
                    ) }
                } else {
                    val safePath = path.orEmpty()
                    val existingProfile = currentGamePath?.let(perGameSettingsRepository::get)
                    currentTouchControlsLayoutProfile = existingProfile?.touchControlsLayout
                    currentCustomTouchControlsProfile = existingProfile?.customTouchControls
                    setInterfaceSettingsProfile(existingProfile?.interfaceSettings)
                    val metadata = EmulatorBridge.getGameMetadata(safePath)
                    currentGameTitle = EmulatorBridge.cleanGameDisplayTitle(metadata.title, safePath)
                    currentGameSerial = metadata.serial?.takeIf { it.isNotBlank() }
                        ?.let(::formatDiscSerial).orEmpty()
                    currentGameRegionLabel = metadata.region
                        ?: resolveRegionLabel(currentGameSerial, safePath)
                    currentGameCoverArtPath = gameRepository.findCoverForGame(
                        path = safePath,
                        context = getApplication(),
                        serial = currentGameSerial.takeIf { it.isNotBlank() },
                        title = currentGameTitle
                    ) ?: libraryCacheRepository.findGameCoverPath(safePath)
                    currentGameCrc = metadata.serialWithCrc.extractCrc().orEmpty()
                    currentGameSource = when {
                        safePath.startsWith("content://") -> "content_uri"
                        launchPath?.startsWith("/") == true -> "file"
                        else -> "unknown"
                    }
                    shouldTrackCurrentProfilePlayTime = true
                    shouldCountCurrentProfileSession = shouldTrackCurrentProfilePlayTime
                    playTimeSessionPending = shouldTrackCurrentProfilePlayTime
                    currentGameIsArcade = isArcadeContentPath(launchPath ?: safePath)
                    pendingPerGameCoreOptions = (
                        existingProfile
                            ?: safePath.takeIf { it.isNotBlank() }?.let(perGameSettingsRepository::get)
                        )?.coreOptions.orEmpty()
                        .filterKeys { FlycastCoreOptions.supportsGameOverride(it) }
                    refreshCurrentGameCheats(metadata)
                    _uiState.update { it.copy(
                        currentGameTitle = currentGameTitle,
                        currentGameSubtitle = currentGameSubtitle(),
                        currentGameCoverPath = currentGameCoverArtPath,
                        gameSettingsProfileActive = existingProfile != null,
                        perGameCoreOptions = pendingPerGameCoreOptions
                    ) }
                    syncCurrentGameProfileMetadata()
                    DiscordIntegration.setPlaying(
                        title = currentGameTitle,
                        serial = currentGameSerial.takeIf { it.isNotBlank() }
                    )
                }
                _uiState.update { it.copy(
                    customTouchControls = currentCustomTouchControlsProfile
                        ?: currentGlobalSegaTouchProfile?.customControls
                        ?: preferences.customTouchControls.first()
                ) }
                updateCrashContext(
                    launchState = "starting",
                    launchPath = path
                )

                _uiState.update { it.copy(
                    isRunning = true,
                    isStarting = false,
                    statusMessage = "status_starting_core"
                ) }
                refreshSaveStateMetadata()
                if (!bootToBios && !path.isNullOrBlank()) {
                    preferences.markGameLaunched(
                        path = path,
                        title = currentGameTitle.ifBlank {
                            DocumentPathResolver.getDisplayName(getApplication(), path).substringBeforeLast('.')
                        },
                        serial = currentGameSerial.takeIf { it.isNotBlank() }
                    )
                }

                val liveRuntime = loadLiveRuntimeSnapshot()
                val overlaySnapshot = preferences.overlayLayoutSnapshot.first()
                globalInterfaceSettings = preferences.readInterfaceSettings()

                val runtimeState = _uiState.value.copy(
                    audioVolume = config.audioVolume,
                    audioMuted = config.audioMuted,
                    showFps = liveRuntime.showFps,
                    fpsOverlayMode = liveRuntime.fpsOverlayMode,
                    confirmSaveLoadActions = liveRuntime.confirmSaveLoadActions,
                    backButtonExitsGame = liveRuntime.backButtonExitsGame,
                    renderer = liveRuntime.renderer,
                    upscale = liveRuntime.upscale,
                    aspectRatio = liveRuntime.aspectRatio,
                    localMultiplayerMode = liveRuntime.localMultiplayerMode,
                    displayCrop = liveRuntime.displayCrop,
                    frameLimitEnabled = liveRuntime.frameLimitEnabled,
                    fastForwardSpeed = liveRuntime.fastForwardSpeed,
                    racingMode = liveRuntime.racingMode,
                    stickyButtons = liveRuntime.stickyButtons,
                    touchscreenRightStick = liveRuntime.touchscreenRightStick,
                    touchscreenRightStickSensitivity = liveRuntime.touchscreenRightStickSensitivity,
                    touchscreenLeftStick = liveRuntime.touchscreenLeftStick,
                    touchscreenLeftStickSensitivity = liveRuntime.touchscreenLeftStickSensitivity,
                    touchHaptics = liveRuntime.touchHaptics,
                    touchHapticsPreset = liveRuntime.touchHapticsPreset,
                    touchHapticsStrength = liveRuntime.touchHapticsStrength,
                    touchControlVisualStyle = liveRuntime.touchControlVisualStyle,
                    touchControlPressEffect = liveRuntime.touchControlPressEffect,
                    gyroMode = liveRuntime.gyroMode,
                    gyroStickTarget = liveRuntime.gyroStickTarget,
                    lightGunAimSource = liveRuntime.lightGunAimSource,
                    lightGunCursorEnabled = liveRuntime.lightGunCursorEnabled,
                    arcadeDevice1 = liveRuntime.arcadeDevice1,
                    arcadeDevice2 = liveRuntime.arcadeDevice2,
                    gyroSensitivity = liveRuntime.gyroSensitivity,
                    gyroSmoothing = liveRuntime.gyroSmoothing,
                    gyroInvertX = liveRuntime.gyroInvertX,
                    gyroInvertY = liveRuntime.gyroInvertY,
                    gamepadRightStickUpToR2 = liveRuntime.gamepadRightStickUpToR2,
                    gamepadRightStickDownToL2 = liveRuntime.gamepadRightStickDownToL2,
                    gamepadButtonHaptics = liveRuntime.gamepadButtonHaptics,
                    gamepadStickDeadzone = liveRuntime.gamepadStickDeadzone,
                    gamepadLeftStickSensitivity = liveRuntime.gamepadLeftStickSensitivity,
                    gamepadRightStickSensitivity = liveRuntime.gamepadRightStickSensitivity,
                    gamepadLeftStickNegativeDeadzone = liveRuntime.gamepadLeftStickNegativeDeadzone,
                    gamepadRightStickNegativeDeadzone = liveRuntime.gamepadRightStickNegativeDeadzone,
                    gamepadLeftStickAntiDeadzone = liveRuntime.gamepadLeftStickAntiDeadzone,
                    gamepadRightStickAntiDeadzone = liveRuntime.gamepadRightStickAntiDeadzone,
                    gamepadLeftStickCurve = liveRuntime.gamepadLeftStickCurve,
                    gamepadRightStickCurve = liveRuntime.gamepadRightStickCurve,
                    gamepadBindingsByPad = liveRuntime.gamepadBindingsByPad,
                    pressureModifierAmount = liveRuntime.pressureModifierAmount,
                    autoSaveOnExit = liveRuntime.autoSaveOnExit,
                    autoLoadOnStart = liveRuntime.autoLoadOnStart,
                    targetFps = liveRuntime.targetFps,
                    ntscFramerate = liveRuntime.ntscFramerate,
                    palFramerate = liveRuntime.palFramerate,
                )
                val overlayState = runtimeState.withOverlayLayoutSnapshot(overlaySnapshot)
                _uiState.value = resolvedTouchState(overlayState)
                syncNativePerformanceOverlayState(_uiState.value)
                GamepadManager.setPlatform(currentTouchPlatform)
                // Button remaps follow the game: its own profile, or its console's.
                val _ = runCatching {
                    com.sbro.emucoreh.data.InputRemapRepository(getApplication())
                        .activateGame(activePerGameKey(), currentTouchPlatform)
                }
                syncGamepadRuntimeSettings(_uiState.value)
                if (_uiState.value.gameSettingsProfileActive) {
                    val state = _uiState.value
                    GamepadManager.applyPerGameOverrides(
                        bindingsByPad = state.gamepadBindingsByPad,
                        deadzone = state.gamepadStickDeadzone,
                        leftSensitivity = state.gamepadLeftStickSensitivity,
                        rightSensitivity = state.gamepadRightStickSensitivity,
                        leftNegativeDeadzone = state.gamepadLeftStickNegativeDeadzone,
                        rightNegativeDeadzone = state.gamepadRightStickNegativeDeadzone,
                        leftAntiDeadzone = state.gamepadLeftStickAntiDeadzone,
                        rightAntiDeadzone = state.gamepadRightStickAntiDeadzone,
                        leftStickCurve = state.gamepadLeftStickCurve,
                        rightStickCurve = state.gamepadRightStickCurve
                    )
                }
                updateCrashContext(
                    launchState = "starting",
                    launchPath = path
                )
                // Record the launch before the core takes over: if the process
                // dies inside the native session, this is the entry that names
                // the game, platform and renderer the crash belongs to.
                com.sbro.emucoreh.core.CrashLogger.logLaunch(
                    platform = (launchPlatform ?: currentTouchPlatform).name,
                    title = if (bootToBios) BIOS_SESSION_TITLE else currentGameTitle,
                    serial = currentGameSerial,
                    renderer = _uiState.value.renderer,
                    rendererName = com.sbro.emucoreh.core.RendererDefaults.androidRendererName(_uiState.value.renderer),
                    source = if (bootToBios) "bios_only" else currentGameSource,
                    pathHint = (launchPath ?: path).orEmpty().let { raw ->
                        if (raw.startsWith("content://")) {
                            DocumentPathResolver.normalizeDisplayName(raw)
                        } else {
                            File(raw).name
                        }
                    },
                    biosOnly = bootToBios
                )
            }

            if (hasPendingStateLoad) {
                viewModelScope.launch(Dispatchers.IO) {
                    var vmReadyWaitFrames = 0
                    while (vmReadyWaitFrames < 60 && isActive) {
                        try {
                            if (EmulatorBridge.hasValidVm()) break
                        } catch (_: Exception) { }
                        delay(250.milliseconds)
                        vmReadyWaitFrames++
                    }
                    if (!isActive) return@launch

                    if (!EmulatorBridge.hasValidVm()) {
                        _uiState.update { it.copy(
                            statusMessage = null,
                            toastMessage = "load_failed"
                        ) }
                        delay(2500.milliseconds)
                        if (_uiState.value.toastMessage == "load_failed") {
                            _uiState.update { it.copy(toastMessage = null) }
                        }
                        return@launch
                    }

                    delay(500.milliseconds)
                    val loaded = EmulatorBridge.loadState(normalizedSlotToLoad)
                    AppAnalytics.logSaveStateAction(action = "load", automatic = false, success = loaded)
                    _uiState.update { it.copy(
                        isRunning = true,
                        statusMessage = if (loaded) "status_running" else null,
                        toastMessage = if (loaded) null else "load_failed"
                    ) }
                    refreshSaveStateMetadata()
                    delay(2000.milliseconds)
                    if (_uiState.value.statusMessage == "status_running") {
                        _uiState.update { it.copy(statusMessage = null) }
                    }
                    if (_uiState.value.toastMessage == "load_failed") {
                        delay(500.milliseconds)
                        if (_uiState.value.toastMessage == "load_failed") {
                            _uiState.update { it.copy(toastMessage = null) }
                        }
                    }
                }
            }

            val pathToLaunch = finalLaunchPath ?: return@launch

            if (cancelPendingStart) {
                if (!com.sbro.emucoreh.core.CoreRuntime.hasSession()) {
                    com.sbro.emucoreh.core.JGenesisContentPreparer.releasePreparedContent(getApplication())
                }
                _uiState.update { it.copy(
                    isRunning = false,
                    isStarting = false,
                    statusMessage = null
                ) }
                return@launch
            }

            if (!hasPendingStateLoad) {
                viewModelScope.launch(Dispatchers.IO) {
                    var waitFrames = 0
                    while (waitFrames < 60 && isActive) {
                        if (EmulatorBridge.hasValidVm()) {
                            if (tryAutoLoadOnStart()) {
                                break
                            }
                            _uiState.update { it.copy(statusMessage = "status_running") }
                            delay(2000.milliseconds)
                            if (_uiState.value.statusMessage == "status_running") {
                                _uiState.update { it.copy(statusMessage = null) }
                            }
                            break
                        }
                        delay(250.milliseconds)
                        waitFrames++
                    }
                }
            }

            com.sbro.emucoreh.core.CoreRuntime.launchCoreOptions = pendingPerGameCoreOptions
            _uiState.update { it.copy(launchFailed = false) }
            suspend fun attemptStart(launchTarget: String = pathToLaunch): Boolean = try {
                EmulatorBridge.startEmulation(
                    launchTarget,
                    saveStateIdentityPath = currentGamePath,
                    allowBiosBoot = bootToBios
                )
            } catch (error: Exception) {
                com.sbro.emucoreh.core.CrashLogger.logError(TAG, "EmulatorBridge.startEmulation failed", error)
                false
            }
            var started = attemptStart()
            if (!started &&
                (currentTouchPlatform == EmulationPlatform.SEGA_CD ||
                    com.sbro.emucoreh.core.CoreRuntime.platform == com.sbro.emucoreh.core.EmulationPlatform.SEGA_CD) &&
                !isShuttingDown &&
                !cancelPendingStart &&
                com.sbro.emucoreh.core.CoreRuntime.bridge.nativeLastBootError()
                    ?.contains("BIOS", ignoreCase = true) == true
            ) {
                val regionsBefore = com.sbro.emucoreh.core.SegaCdBios.Region.entries.filterTo(HashSet()) {
                    com.sbro.emucoreh.core.SegaCdBios.isInstalled(getApplication(), it)
                }
                val savedBiosPaths = preferences.biosPaths.first()
                if (savedBiosPaths.isNotEmpty()) {
                    com.sbro.emucoreh.core.BiosImport.restoreSelections(
                        getApplication(),
                        savedBiosPaths,
                        force = true
                    )
                }
                val regionsAfter = com.sbro.emucoreh.core.SegaCdBios.Region.entries.filterTo(HashSet()) {
                    com.sbro.emucoreh.core.SegaCdBios.isInstalled(getApplication(), it)
                }
                if ((regionsAfter - regionsBefore).isNotEmpty()) {
                    val retryTarget = when {
                        bootToBios -> pathToLaunch
                        File(pathToLaunch).isFile -> pathToLaunch
                        !path.isNullOrBlank() -> runCatching {
                            com.sbro.emucoreh.core.JGenesisContentPreparer.prepare(getApplication(), path)
                        }.getOrNull()
                        else -> null
                    }
                    if (!retryTarget.isNullOrBlank()) {
                        started = attemptStart(retryTarget)
                    }
                }
            }
            if (com.sbro.emucoreh.BuildConfig.DEBUG) Log.i(TAG, "EmulatorBridge.startEmulation returned $started path=$pathToLaunch")
            if (started) {
                AppAnalytics.logEmulationStarted(
                    launchType = AnalyticsDimensions.launchType(bootToBios),
                    renderer = _uiState.value.renderer,
                    upscaleMultiplier = _uiState.value.upscale,
                    performanceProfile = PerformanceProfiles.SAFE,
                    saveStateLoad = hasPendingStateLoad
                )
                // A background callback can arrive before the native VM exists.
                // Reconcile its retained intent after startup, without resuming a
                // manually paused/menu session or a launch already being canceled.
                lifecycleMutex.withLock {
                    val state = _uiState.value
                    val intentionallyPaused = state.showMenu || (state.isPaused && !pausedForBackground)
                    val backgrounded = !hostForeground
                    val shouldPause = backgrounded || intentionallyPaused || cancelPendingStart || isShuttingDown
                    if (shouldPause) EmulatorBridge.pause() else EmulatorBridge.resume()
                    pausedForBackground = backgrounded && !intentionallyPaused && !cancelPendingStart
                    _uiState.update { it.copy(isPaused = shouldPause) }
                    DiscordIntegration.setPaused(shouldPause)
                }
                _uiState.update { it.copy(
                    performanceOverlayHeader = buildPerformanceOverlayHeader(getApplication())
                ) }
                if (com.sbro.emucoreh.core.CoreRuntime.platform.coreId == 0) {
                    RetroAchievementsRepository.get(getApplication()).onGameStarted(pathToLaunch)
                }
                syncCheatsForCurrentGame()
                // Per-game core options win over the global store.
                pendingPerGameCoreOptions.forEach { (coreKey, coreValue) ->
                    NativeApp.applyCoreOption(coreKey, coreValue)
                }
                syncPadAnalogModeForLaunch()
            }
            updateCrashContext(
                launchState = if (started) "running" else "launch_failed",
                launchPath = path
            )

            if (!started &&
                !_uiState.value.isPaused &&
                !cancelPendingStart &&
                !isShuttingDown
            ) {
                // A Naomi/Naomi 2/Atomiswave ROM set needs its MAME BIOS
                // (naomi.zip, naomi2.zip, awbios.zip) before the core can boot
                // it. Surface that instead of a generic failure so it is clear
                // what has to be installed.
                val arcadeWithoutBios = isArcadeContentPath(pathToLaunch) &&
                    !DreamcastBios.hasArcadeBios(
                        EmulatorStorage.flycastSystemDir(getApplication()).absolutePath
                    )
                val lastBootError = com.sbro.emucoreh.core.CoreRuntime.bridge.nativeLastBootError()
                val hasAnySegaCdBios = com.sbro.emucoreh.core.SegaCdBios.Region.entries.any {
                    com.sbro.emucoreh.core.SegaCdBios.isInstalled(getApplication(), it)
                }
                val failureToast = when {
                        currentTouchPlatform.isSaturn && !com.sbro.emucoreh.core.SaturnBios.isInstalled(getApplication()) -> "saturn_bios_missing"
                        lastBootError?.startsWith("SEGA_32X_BIOS_REQUIRED:") == true -> "sega_32x_bios_missing"
                        lastBootError?.startsWith("UNSUPPORTED_DS_COLLECTION_ROM:") == true -> "sega_ds_collection_unsupported"
                        lastBootError?.startsWith("UNSUPPORTED_ALESTE_COLLECTION_ROM:") == true -> "sega_aleste_collection_unsupported"
                        (currentTouchPlatform == EmulationPlatform.SEGA_CD ||
                            com.sbro.emucoreh.core.CoreRuntime.platform == com.sbro.emucoreh.core.EmulationPlatform.SEGA_CD) &&
                            (!hasAnySegaCdBios || lastBootError?.contains("BIOS", ignoreCase = true) == true) ->
                            segaCdMissingBiosToastKey(lastBootError, hasOtherRegionBios = hasAnySegaCdBios)
                        currentTouchPlatform == EmulationPlatform.DREAMCAST && !isArcadeContentPath(pathToLaunch) &&
                            !DreamcastBios.hasUsableBootRom(EmulatorStorage.flycastSystemDir(getApplication()).absolutePath) -> "bios_missing"
                        arcadeWithoutBios -> "bios_missing"
                        else -> "launch_failed"
                }
                AppAnalytics.logEmulationStartFailed(
                    AnalyticsDimensions.launchType(bootToBios),
                    if (failureToast.endsWith("bios_missing") ||
                        failureToast.startsWith("sega_bios_missing") ||
                        failureToast.startsWith("sega_bios_wrong_region")
                    ) "bios_missing" else "native_start"
                )
                _uiState.update { it.copy(
                    isRunning = false,
                    launchFailed = true,
                    statusMessage = null,
                    toastMessage = failureToast
                ) }
                delay(if (_uiState.value.toastMessage in setOf("sega_ds_collection_unsupported", "sega_aleste_collection_unsupported", "sega_32x_bios_missing") ||
                    _uiState.value.toastMessage?.startsWith("sega_bios_missing") == true ||
                    _uiState.value.toastMessage?.startsWith("sega_bios_wrong_region") == true)
                    8000.milliseconds else 2500.milliseconds)
                _uiState.update { it.copy(toastMessage = null) }
            }
        }
    }

    fun toggleJitProfiler() {
        if (!com.sbro.emucoreh.BuildConfig.DEBUG) return
        val state = _uiState.value
        val nextState = !state.isJitProfilerActive
        _uiState.value = state.copy(isJitProfilerActive = nextState)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (nextState) {
                    EmulatorBridge.startJitProfiler()
                } else {
                    EmulatorBridge.stopJitProfiler()
                }
            } catch (_: Exception) {}
        }
    }

    fun toggleHangTrace() {
        if (!com.sbro.emucoreh.BuildConfig.DEBUG) return
        val state = _uiState.value
        val nextState = !state.isHangTraceActive
        _uiState.value = state.copy(isHangTraceActive = nextState)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (nextState) {
                    EmulatorBridge.startHangTrace()
                } else {
                    EmulatorBridge.stopHangTrace()
                }
            } catch (_: Exception) {}
        }
    }

    /** Turbo toggle from the quick dock: fast-forward stays on until toggled off or the game stops. */
    fun setFastForwardHeld(held: Boolean) {
        NativeApp.setFastForwardLatched(held)
    }

    fun togglePause() {
        val state = _uiState.value
        if (state.showMenu) {
            closeMenu()
            return
        }

        val isPaused = state.isPaused
        pausedForBackground = false
        _uiState.update { it.copy(
            isPaused = !isPaused,
            showMenu = if (isPaused) false else _uiState.value.showMenu
        ) }
        DiscordIntegration.setPaused(!isPaused)
        updateCrashContext(launchState = if (!isPaused) "paused" else "running")
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (isPaused) {
                    EmulatorBridge.resume()
                } else {
                    EmulatorBridge.pause()
                }
            } catch (_: Exception) { }
        }
    }

    fun toggleMenu() {
        val showMenu = !_uiState.value.showMenu
        if (showMenu) {
            pausedForBackground = false
            EmulatorBridge.resetKeyStatus()
            refreshSaveStateMetadata()
            _uiState.update { it.copy(showMenu = true, isPaused = true) }
            DiscordIntegration.setPaused(true)
            updateCrashContext(launchState = "paused")
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    EmulatorBridge.pause()
                } catch (_: Exception) { }
            }
        } else {
            closeMenu()
        }
    }

    fun swapDisc(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val context = getApplication<Application>()
            val displayName = DocumentPathResolver.getDisplayName(context, uri.toString())
            val readable = runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
            }.getOrDefault(false)

            if (!SetupValidator.isSupportedDiscImageName(displayName) || !readable) {
                _uiState.update { it.copy(toastMessage = "disc_swap_invalid") }
                delay(2500.milliseconds)
                if (_uiState.value.toastMessage == "disc_swap_invalid") {
                    _uiState.update { it.copy(toastMessage = null) }
                }
                return@launch
            }

            val _ = runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }

            _uiState.update { it.copy(
                isActionInProgress = true,
                actionLabel = "swapping_disc"
            ) }
            val success = lifecycleMutex.withLock {
                if (isShuttingDown || !_uiState.value.isRunning) {
                    false
                } else {
                    EmulatorBridge.changeDisc(uri.toString())
                }
            }

            // The Flycast disc-control adapter restores the old image on failure.
            // Either way the tray cycle must continue, so close the menu and resume.
            val _ = runCatching { EmulatorBridge.resume() }
            pausedForBackground = false
            _uiState.update { it.copy(
                isPaused = false,
                showMenu = false,
                isActionInProgress = false,
                actionLabel = null,
                toastMessage = if (success) "disc_swap_success" else "disc_swap_failed"
            ) }
            DiscordIntegration.setPaused(false)
            updateCrashContext(launchState = "running")
            delay(3000.milliseconds)
            val expectedToast = if (success) "disc_swap_success" else "disc_swap_failed"
            if (_uiState.value.toastMessage == expectedToast) {
                _uiState.update { it.copy(toastMessage = null) }
            }
        }
    }

    private fun closeMenu() {
        pausedForBackground = false
        _uiState.update { it.copy(showMenu = false, isPaused = false) }
        DiscordIntegration.setPaused(false)
        updateCrashContext(launchState = "running")
        viewModelScope.launch(Dispatchers.IO) {
            try {
                EmulatorBridge.resume()
            } catch (_: Exception) { }
        }
    }

    fun toggleControlsVisibility() {
        viewModelScope.launch {
            val newValue = !_uiState.value.controlsVisible
            persistInterfaceSetting("overlayShow", { it.copy(overlayShow = newValue) }) {
                preferences.setOverlayShow(newValue)
            }
        }
    }

    fun saveCurrentGameSettingsProfile() {
        viewModelScope.launch {
            persistRuntimeState(_uiState.value)
        }
    }

    fun resetCurrentGameSettingsProfile() {
        viewModelScope.launch {
            resetCurrentGameProfile()
        }
    }

    /**
     * Applies a Flycast core option while a game session is running.
     *
     * Core options edited in-game belong to the running game, so they are stored
     * in that game's profile instead of the global core-option store. A change
     * made while the core is live (BIOS only) still persists globally.
     */
    fun setCoreOption(key: String, value: String) {
        viewModelScope.launch {
            val gameKey = activePerGameKey()
            if (gameKey == null) {
                NativeApp.setCoreOption(key, value)
                return@launch
            }
            NativeApp.applyCoreOption(key, value)
            val title = resolvePerGameTitle(_uiState.value)
            val serial = currentGameSerial.takeIf { it.isNotBlank() }
            val coreOptions = onProfileWriter {
                var options = mapOf(key to value)
                perGameSettingsRepository.edit(gameKey) { existing ->
                    options = (existing?.coreOptions ?: emptyMap()) + (key to value)
                    existing?.copy(coreOptions = options) ?: PerGameSettings(
                        gameKey = gameKey,
                        gameTitle = title,
                        gameSerial = serial,
                        coreOptions = options,
                        providedKeys = setOf("coreOptions")
                    )
                }
                options
            }
            if (activePerGameKey() != gameKey) return@launch
            pendingPerGameCoreOptions =
                coreOptions.filterKeys { FlycastCoreOptions.supportsGameOverride(it) }
            com.sbro.emucoreh.core.CoreRuntime.launchCoreOptions = pendingPerGameCoreOptions
            _uiState.update { it.copy(
                gameSettingsProfileActive = true,
                perGameCoreOptions = pendingPerGameCoreOptions
            ) }
        }
    }

    fun setOverlayScale(value: Int) {
        viewModelScope.launch {
            persistInterfaceSetting("overlayScale", { it.copy(overlayScale = value.coerceIn(50, 150)) }) {
                preferences.setOverlayScale(value)
            }
        }
    }

    fun setOverlayOpacity(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(
                AppPreferences.OVERLAY_OPACITY_MIN,
                AppPreferences.OVERLAY_OPACITY_MAX
            )
            persistInterfaceSetting("overlayOpacity", { it.copy(overlayOpacity = normalized) }) {
                preferences.setOverlayOpacity(value)
            }
        }
    }

    fun setHideOverlayOnGamepad(enabled: Boolean) {
        viewModelScope.launch {
            persistInterfaceSetting("hideOverlayOnGamepad", { it.copy(hideOverlayOnGamepad = enabled) }) {
                preferences.setHideOverlayOnGamepad(enabled)
            }
        }
    }

    fun setCompactControls(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setCompactControls(enabled)
            _uiState.update { it.copy(compactControls = enabled) }
        }
    }

    fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch {
            persistInterfaceSetting("keepScreenOn", { it.copy(keepScreenOn = enabled) }) {
                preferences.setKeepScreenOn(enabled)
            }
        }
    }

    fun setStickScale(value: Int) {
        viewModelScope.launch {
            val scaledValue = value.coerceIn(
                AppPreferences.OVERLAY_CONTROL_SCALE_MIN,
                AppPreferences.OVERLAY_CONTROL_SCALE_MAX
            )
            val current = _uiState.value
            val updatedLayouts = current.controlLayouts.toMutableMap()
            listOf("left_stick", "right_stick").forEach { id ->
                val existing = updatedLayouts[id]
                if (existing != null) {
                    updatedLayouts[id] = existing.copy(scale = scaledValue)
                }
            }
            persistTouchControlsLayout(
                current.copy(
                    stickScale = scaledValue,
                    controlLayouts = updatedLayouts
                )
            )
        }
    }

    fun setLeftStickSensitivity(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(50, 200)
            persistInterfaceSetting("leftStickSensitivity", { it.copy(leftStickSensitivity = normalized) }) {
                preferences.setLeftStickSensitivity(normalized)
            }
        }
    }

    fun setRightStickSensitivity(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(50, 200)
            persistInterfaceSetting("rightStickSensitivity", { it.copy(rightStickSensitivity = normalized) }) {
                preferences.setRightStickSensitivity(normalized)
            }
        }
    }

    fun setInvertLeftStick(enabled: Boolean) {
        viewModelScope.launch {
            persistInterfaceSetting("invertLeftStick", { it.copy(invertLeftStick = enabled) }) {
                preferences.setInvertLeftStick(enabled)
            }
        }
    }

    fun setInvertRightStick(enabled: Boolean) {
        viewModelScope.launch {
            persistInterfaceSetting("invertRightStick", { it.copy(invertRightStick = enabled) }) {
                preferences.setInvertRightStick(enabled)
            }
        }
    }

    fun setInvertLeftStickHorizontal(enabled: Boolean) {
        viewModelScope.launch {
            persistInterfaceSetting("invertLeftStickHorizontal", { it.copy(invertLeftStickHorizontal = enabled) }) {
                preferences.setInvertLeftStickHorizontal(enabled)
            }
        }
    }

    fun setInvertRightStickHorizontal(enabled: Boolean) {
        viewModelScope.launch {
            persistInterfaceSetting("invertRightStickHorizontal", { it.copy(invertRightStickHorizontal = enabled) }) {
                preferences.setInvertRightStickHorizontal(enabled)
            }
        }
    }

    fun setGyroStickTarget(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(0, 1)
            persistRuntimeState(_uiState.value.copy(gyroStickTarget = normalized)) {
                preferences.setGyroStickTarget(normalized)
            }
        }
    }

    fun setLightGunAimSource(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(0, AppPreferences.LIGHT_GUN_AIM_MAX)
            persistRuntimeState(_uiState.value.copy(lightGunAimSource = normalized)) {
                preferences.setLightGunAimSource(normalized)
            }
        }
    }

    fun setLightGunCursorEnabled(value: Boolean) {
        viewModelScope.launch {
            val normalized = value
            persistRuntimeState(_uiState.value.copy(lightGunCursorEnabled = normalized)) {
                preferences.setLightGunCursorEnabled(normalized)
            }
        }
    }

    fun setArcadeDevice1(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(0, 2)
            persistRuntimeState(_uiState.value.copy(arcadeDevice1 = normalized)) {
                preferences.setArcadeDevice1(normalized)
            }
        }
    }

    fun setArcadeDevice2(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(0, 2)
            persistRuntimeState(_uiState.value.copy(arcadeDevice2 = normalized)) {
                preferences.setArcadeDevice2(normalized)
            }
        }
    }

    fun setGyroMode(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(0, 3)
            persistRuntimeState(_uiState.value.copy(gyroMode = normalized)) {
                preferences.setGyroMode(normalized)
            }
        }
    }

    fun setGyroSensitivity(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(25, 300)
            persistRuntimeState(_uiState.value.copy(gyroSensitivity = normalized)) {
                preferences.setGyroSensitivity(normalized)
            }
        }
    }

    fun setGyroSmoothing(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(0, 90)
            persistRuntimeState(_uiState.value.copy(gyroSmoothing = normalized)) {
                preferences.setGyroSmoothing(normalized)
            }
        }
    }

    fun setGyroInvertX(value: Boolean) {
        viewModelScope.launch {
            val normalized = value
            persistRuntimeState(_uiState.value.copy(gyroInvertX = normalized)) {
                preferences.setGyroInvertX(normalized)
            }
        }
    }

    fun setGyroInvertY(value: Boolean) {
        viewModelScope.launch {
            val normalized = value
            persistRuntimeState(_uiState.value.copy(gyroInvertY = normalized)) {
                preferences.setGyroInvertY(normalized)
            }
        }
    }

    fun setGamepadStickDeadzone(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(0, 35)
            preferences.setGamepadStickDeadzone(normalized)
            _uiState.update { it.copy(gamepadStickDeadzone = normalized) }
        }
    }

    fun setGamepadLeftStickSensitivity(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(50, 200)
            preferences.setGamepadLeftStickSensitivity(normalized)
            _uiState.update { it.copy(gamepadLeftStickSensitivity = normalized) }
        }
    }

    fun setGamepadRightStickSensitivity(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(50, 200)
            preferences.setGamepadRightStickSensitivity(normalized)
            _uiState.update { it.copy(gamepadRightStickSensitivity = normalized) }
        }
    }

    fun setGamepadLeftStickNegativeDeadzone(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(0, AppPreferences.GAMEPAD_STICK_NEGATIVE_DEADZONE_MAX)
            val finalState = persistRuntimeState(_uiState.value.copy(gamepadLeftStickNegativeDeadzone = normalized)) {
                preferences.setGamepadLeftStickNegativeDeadzone(normalized)
            }
            syncGamepadStickTuning(finalState)
        }
    }

    fun setGamepadRightStickNegativeDeadzone(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(0, AppPreferences.GAMEPAD_STICK_NEGATIVE_DEADZONE_MAX)
            val finalState = persistRuntimeState(_uiState.value.copy(gamepadRightStickNegativeDeadzone = normalized)) {
                preferences.setGamepadRightStickNegativeDeadzone(normalized)
            }
            syncGamepadStickTuning(finalState)
        }
    }

    fun setGamepadLeftStickAntiDeadzone(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(0, AppPreferences.GAMEPAD_STICK_ANTI_DEADZONE_MAX)
            val finalState = persistRuntimeState(_uiState.value.copy(gamepadLeftStickAntiDeadzone = normalized)) {
                preferences.setGamepadLeftStickAntiDeadzone(normalized)
            }
            syncGamepadStickTuning(finalState)
        }
    }

    fun setGamepadRightStickAntiDeadzone(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(0, AppPreferences.GAMEPAD_STICK_ANTI_DEADZONE_MAX)
            val finalState = persistRuntimeState(_uiState.value.copy(gamepadRightStickAntiDeadzone = normalized)) {
                preferences.setGamepadRightStickAntiDeadzone(normalized)
            }
            syncGamepadStickTuning(finalState)
        }
    }

    fun setGamepadLeftStickCurve(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(AppPreferences.GAMEPAD_STICK_CURVE_MIN, AppPreferences.GAMEPAD_STICK_CURVE_MAX)
            val finalState = persistRuntimeState(_uiState.value.copy(gamepadLeftStickCurve = normalized)) {
                preferences.setGamepadLeftStickCurve(normalized)
            }
            syncGamepadStickTuning(finalState)
        }
    }

    fun setGamepadRightStickCurve(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(AppPreferences.GAMEPAD_STICK_CURVE_MIN, AppPreferences.GAMEPAD_STICK_CURVE_MAX)
            val finalState = persistRuntimeState(_uiState.value.copy(gamepadRightStickCurve = normalized)) {
                preferences.setGamepadRightStickCurve(normalized)
            }
            syncGamepadStickTuning(finalState)
        }
    }

    /**
     * Pushes the per-stick tuning (negative/anti deadzone, response curve) of an active
     * per-game profile to the gamepad pipeline. Without a profile the global DataStore
     * collectors in [GamepadManager] already apply the new values.
     */
    private fun syncGamepadStickTuning(state: EmulationUiState) {
        if (!state.gameSettingsProfileActive) return
        GamepadManager.applyPerGameOverrides(
            bindingsByPad = null,
            deadzone = null,
            leftSensitivity = null,
            rightSensitivity = null,
            leftNegativeDeadzone = state.gamepadLeftStickNegativeDeadzone,
            rightNegativeDeadzone = state.gamepadRightStickNegativeDeadzone,
            leftAntiDeadzone = state.gamepadLeftStickAntiDeadzone,
            rightAntiDeadzone = state.gamepadRightStickAntiDeadzone,
            leftStickCurve = state.gamepadLeftStickCurve,
            rightStickCurve = state.gamepadRightStickCurve
        )
    }

    fun setGamepadRightStickUpToR2(enabled: Boolean) {
        viewModelScope.launch {
            val newState = _uiState.value.copy(gamepadRightStickUpToR2 = enabled)
            persistRuntimeState(newState) {
                preferences.setGamepadRightStickUpToR2(enabled)
            }
            syncGamepadRightStickTriggerMapping(newState)
        }
    }

    fun setGamepadRightStickDownToL2(enabled: Boolean) {
        viewModelScope.launch {
            val newState = _uiState.value.copy(gamepadRightStickDownToL2 = enabled)
            persistRuntimeState(newState) {
                preferences.setGamepadRightStickDownToL2(enabled)
            }
            syncGamepadRightStickTriggerMapping(newState)
        }
    }

    fun setTouchscreenRightStick(enabled: Boolean) {
        viewModelScope.launch {
            persistRuntimeState(_uiState.value.copy(touchscreenRightStick = enabled)) {
                preferences.setTouchscreenRightStick(enabled)
            }
        }
    }

    fun setTouchscreenRightStickSensitivity(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(
                AppPreferences.TOUCHSCREEN_RIGHT_STICK_SENSITIVITY_MIN,
                AppPreferences.TOUCHSCREEN_RIGHT_STICK_SENSITIVITY_MAX
            )
            persistRuntimeState(_uiState.value.copy(touchscreenRightStickSensitivity = normalized)) {
                preferences.setTouchscreenRightStickSensitivity(normalized)
            }
        }
    }

    fun setTouchscreenLeftStick(enabled: Boolean) {
        viewModelScope.launch {
            persistRuntimeState(_uiState.value.copy(touchscreenLeftStick = enabled)) {
                preferences.setTouchscreenLeftStick(enabled)
            }
        }
    }

    fun setTouchscreenLeftStickSensitivity(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(
                AppPreferences.TOUCHSCREEN_RIGHT_STICK_SENSITIVITY_MIN,
                AppPreferences.TOUCHSCREEN_RIGHT_STICK_SENSITIVITY_MAX
            )
            persistRuntimeState(_uiState.value.copy(touchscreenLeftStickSensitivity = normalized)) {
                preferences.setTouchscreenLeftStickSensitivity(normalized)
            }
        }
    }

    fun setGamepadBindingsByPad(bindingsByPad: Map<Int, Map<String, Int>>) {
        viewModelScope.launch {
            persistRuntimeState(_uiState.value.copy(gamepadBindingsByPad = bindingsByPad))
            GamepadManager.applyPerGameOverrides(
                bindingsByPad = bindingsByPad,
                deadzone = null,
                leftSensitivity = null,
                rightSensitivity = null
            )
        }
    }

    fun toggleLeftInputMode() {
        viewModelScope.launch {
            val current = _uiState.value
            val updatedLayouts = current.controlLayouts.toMutableMap()
            val defaults = AppPreferences.defaultOverlayControlLayouts(current.stickScale)
            val leftStickLayout = updatedLayouts["left_stick"] ?: defaults["left_stick"] ?: OverlayControlLayout(scale = current.stickScale)
            // Dedicated second D-pad owned by the toggle. It replaces the selected stick
            // and is never the extra D-pad users manage in the layout editor.
            val toggleDpad = updatedLayouts["dpad_toggle"] ?: defaults["dpad_toggle"] ?: OverlayControlLayout()

            // Keep the analog pad: hiding the touch stick only stops stick
            // input, it must not demote the port to a digital pad (which kills
            // rumble).
            NativeApp.setPadAnalogMode(0, true)

            // Two-state cycle for the left stick: stick <-> dedicated second D-pad.
            val (nextStick, nextToggleDpad) = if (leftStickLayout.visible) {
                leftStickLayout.copy(visible = false) to toggleDpad.copy(visible = true)
            } else {
                leftStickLayout.copy(visible = true) to toggleDpad.copy(visible = false)
            }
            updatedLayouts["left_stick"] = nextStick
            updatedLayouts["dpad_toggle"] = nextToggleDpad

            persistTouchControlsLayout(current.copy(controlLayouts = updatedLayouts))
        }
    }

    fun updateTouchControlOffset(controlId: String, offset: Pair<Float, Float>) {
        viewModelScope.launch {
            val current = _uiState.value
            val updatedLayouts = current.controlLayouts.toMutableMap()
            val defaults = AppPreferences.defaultOverlayControlLayouts(current.stickScale)
            val control = updatedLayouts[controlId] ?: defaults[controlId] ?: OverlayControlLayout()
            updatedLayouts[controlId] = control.copy(offset = offset)
            persistTouchControlsLayout(current.copy(controlLayouts = updatedLayouts))
        }
    }

    fun updateTouchControlOffsets(offsets: Map<String, Pair<Float, Float>>) {
        if (offsets.isEmpty()) return
        viewModelScope.launch {
            val current = _uiState.value
            val updatedLayouts = current.controlLayouts.toMutableMap()
            val defaults = AppPreferences.defaultOverlayControlLayouts(current.stickScale)
            offsets.forEach { (controlId, offset) ->
                val control = updatedLayouts[controlId] ?: defaults[controlId] ?: OverlayControlLayout()
                updatedLayouts[controlId] = control.copy(offset = offset)
            }
            persistTouchControlsLayout(current.copy(controlLayouts = updatedLayouts))
        }
    }

    fun updateTouchControlScale(controlId: String, scale: Int) {
        viewModelScope.launch {
            val current = _uiState.value
            val updatedLayouts = current.controlLayouts.toMutableMap()
            val defaults = AppPreferences.defaultOverlayControlLayouts(current.stickScale)
            val control = updatedLayouts[controlId] ?: defaults[controlId] ?: OverlayControlLayout()
            updatedLayouts[controlId] = control.copy(
                scale = scale.coerceIn(
                    AppPreferences.OVERLAY_CONTROL_SCALE_MIN,
                    AppPreferences.OVERLAY_CONTROL_SCALE_MAX
                )
            )
            persistTouchControlsLayout(current.copy(controlLayouts = updatedLayouts))
        }
    }

    fun updateTouchControlWidthScale(controlId: String, widthScale: Int) {
        viewModelScope.launch {
            val current = _uiState.value
            val updatedLayouts = current.controlLayouts.toMutableMap()
            val defaults = AppPreferences.defaultOverlayControlLayouts(current.stickScale)
            val control = updatedLayouts[controlId] ?: defaults[controlId] ?: OverlayControlLayout()
            updatedLayouts[controlId] = control.copy(widthScale = widthScale.coerceIn(100, 240))
            persistTouchControlsLayout(current.copy(controlLayouts = updatedLayouts))
        }
    }

    fun updateTouchControlOpacity(controlId: String, opacity: Int) {
        viewModelScope.launch {
            val current = _uiState.value
            val updatedLayouts = current.controlLayouts.toMutableMap()
            val defaults = AppPreferences.defaultOverlayControlLayouts(current.stickScale)
            val control = updatedLayouts[controlId] ?: defaults[controlId] ?: OverlayControlLayout()
            updatedLayouts[controlId] = control.copy(
                opacity = opacity.coerceIn(
                    AppPreferences.OVERLAY_CONTROL_OPACITY_MIN,
                    AppPreferences.OVERLAY_CONTROL_OPACITY_MAX
                )
            )
            persistTouchControlsLayout(current.copy(controlLayouts = updatedLayouts))
        }
    }

    fun updateTouchControlSecondaryAction(controlId: String, secondaryActionId: String?) {
        viewModelScope.launch {
            val current = _uiState.value
            val updatedLayouts = current.controlLayouts.toMutableMap()
            val defaults = AppPreferences.defaultOverlayControlLayouts(current.stickScale)
            val control = updatedLayouts[controlId] ?: defaults[controlId] ?: OverlayControlLayout()
            updatedLayouts[controlId] = control.copy(
                secondaryActionId = secondaryActionId
                    ?.takeIf { it in CustomTouchControl.ALLOWED_ACTION_IDS }
            )
            persistTouchControlsLayout(current.copy(controlLayouts = updatedLayouts))
        }
    }

    fun setTouchControlVisible(controlId: String, visible: Boolean) {
        viewModelScope.launch {
            val current = _uiState.value
            val updatedLayouts = current.controlLayouts.toMutableMap()
            val defaults = AppPreferences.defaultOverlayControlLayouts(current.stickScale)
            val control = updatedLayouts[controlId] ?: defaults[controlId] ?: OverlayControlLayout()
            updatedLayouts[controlId] = control.copy(visible = visible)
            persistTouchControlsLayout(current.copy(controlLayouts = updatedLayouts))
        }
    }

    fun setTouchStickSurfaceMode(controlId: String, enabled: Boolean) {
        if (controlId != "left_stick" && controlId != "right_stick") return
        viewModelScope.launch {
            val current = _uiState.value
            val updatedLayouts = current.controlLayouts.toMutableMap()
            val defaults = AppPreferences.defaultOverlayControlLayouts(current.stickScale)
            val control = updatedLayouts[controlId] ?: defaults[controlId] ?: OverlayControlLayout()
            updatedLayouts[controlId] = control.copy(surfaceOnly = enabled)
            persistTouchControlsLayout(current.copy(controlLayouts = updatedLayouts))
        }
    }

    /** Replaces the whole layout of the current scope (editor undo/redo and saved layouts). */
    fun restoreTouchControlsLayout(layouts: Map<String, OverlayControlLayout>, library: CustomTouchControlLibrary) {
        viewModelScope.launch {
            persistTouchControlsLayout(_uiState.value.copy(controlLayouts = layouts))
            val sanitized = library.sanitized()
            if (sanitized != _uiState.value.customTouchControls) setCustomTouchControls(sanitized)
        }
    }

    fun resetTouchControlsLayout() {
        viewModelScope.launch {
            resetTouchControlsLayoutForCurrentScope()
        }
    }

    fun setCustomTouchControls(library: CustomTouchControlLibrary) {
        viewModelScope.launch {
            val sanitized = library.sanitized()
            val gameKey = activePerGameKey()
            if (gameKey != null) {
                val title = resolvePerGameTitle(_uiState.value)
                val serial = currentGameSerial.takeIf { it.isNotBlank() }
                onProfileWriter {
                    perGameSettingsRepository.edit(gameKey) { existing ->
                        existing.withCustomTouchControls(
                            gameKey = gameKey,
                            gameTitle = title,
                            gameSerial = serial,
                            library = sanitized
                        )
                    }
                }
                currentCustomTouchControlsProfile = sanitized
                _uiState.update { it.copy(
                    customTouchControls = sanitized,
                    gameSettingsProfileActive = true
                ) }
            } else {
                currentCustomTouchControlsProfile = null
                if (currentTouchPlatform.usesPlatformTouchLayouts) {
                    segaTouchPreferences.save(currentTouchPlatform, _uiState.value.toTouchControlsLayoutProfile(), sanitized)
                } else preferences.setCustomTouchControls(sanitized)
                _uiState.update { it.copy(customTouchControls = sanitized) }
            }
        }
    }

    fun toggleFpsVisibility() {
        viewModelScope.launch {
            val newValue = !_uiState.value.showFps
            persistRuntimeState(_uiState.value.copy(showFps = newValue)) {
                preferences.setShowFps(newValue)
            }
        }
    }

    fun setFpsOverlayMode(mode: Int) {
        viewModelScope.launch {
            persistRuntimeState(_uiState.value.copy(fpsOverlayMode = mode)) {
                preferences.setFpsOverlayMode(mode)
            }
        }
    }

    fun setFpsOverlayCorner(corner: Int) {
        viewModelScope.launch {
            persistInterfaceSetting("fpsOverlayCorner", { it.copy(fpsOverlayCorner = corner) }) {
                preferences.setFpsOverlayCorner(corner)
            }
        }
    }

    /**
     * Reboots the running session on [targetRenderer] after the runtime could
     * not create the requested hardware context (Flycast-style fallback). The
     * switch is silent for the player: the choice is persisted so the next
     * launch does not hit the same wall, and only the crash log records it.
     */
    private suspend fun handleRendererFallback(targetRenderer: Int) {
        val requested = EmulatorBridge.consumeRendererFallbackRequest() ?: return
        if (isShuttingDown || cancelPendingStart) return
        val path = currentGamePath
        val bootToBios = path == null
        NativeApp.logCrashBreadcrumb(
            "renderer fallback engaged -> " +
                "${RendererDefaults.coreRendererName(RendererDefaults.toCoreRenderer(requested))}($requested)"
        )
        persistRuntimeState(_uiState.value.copy(renderer = requested)) {
            if (currentTouchPlatform.isModel3) preferences.setModel3Renderer(requested) else preferences.setRenderer(requested)
        }
        startEmulation(path = path, bootToBios = bootToBios, rendererOverride = requested)
    }

    fun setRenderer(renderer: Int) {
        if (currentTouchPlatform.isModel3) return
        viewModelScope.launch {
            if (!EmulatorBridge.setRenderer(renderer)) return@launch
            // A renderer switch recreates the core session, which drops the
            // per-game core-option overrides applied after the last launch.
            pendingPerGameCoreOptions.forEach { (key, value) -> NativeApp.applyCoreOption(key, value) }
            persistRuntimeState(_uiState.value.copy(renderer = renderer)) {
                if (currentTouchPlatform.isModel3) preferences.setModel3Renderer(renderer) else preferences.setRenderer(renderer)
            }
            updateCrashContext()
            // The session was rebooted on the new backend; close the menu so the
            // restarted game is visible immediately.
            closeMenu()
        }
    }

    fun setUpscale(upscale: Float) {
        viewModelScope.launch {
            val normalizedUpscale = normalizeUpscaleForPlatform(upscale, com.sbro.emucoreh.core.CoreRuntime.platform)
            persistRuntimeState(_uiState.value.copy(upscale = normalizedUpscale)) {
                preferences.setUpscaleMultiplier(normalizedUpscale)
            }
            EmulatorBridge.setUpscaleMultiplier(normalizedUpscale)
            updateCrashContext()
        }
    }

    fun setAspectRatio(value: Int) {
        viewModelScope.launch {
            persistRuntimeState(_uiState.value.copy(aspectRatio = value)) {
                preferences.setAspectRatio(value)
            }
            EmulatorBridge.setAspectRatio(value)
            updateCrashContext()
        }
    }

    fun setLocalMultiplayerMode(value: Int) {
        viewModelScope.launch {
            val normalized = value.coerceIn(
                AppPreferences.LOCAL_MULTIPLAYER_OFF,
                AppPreferences.LOCAL_MULTIPLAYER_HORIZONTAL_CROP_SWAPPED
            )
            persistRuntimeState(_uiState.value.copy(localMultiplayerMode = normalized)) {
                preferences.setLocalMultiplayerMode(normalized)
            }
            EmulatorBridge.setLocalMultiplayerMode(normalized)
            updateCrashContext()
        }
    }

    fun setDisplayCrop(value: DisplayCrop) {
        viewModelScope.launch {
            val crop = value.sanitized()
            persistRuntimeState(_uiState.value.copy(displayCrop = crop)) {
                preferences.setDisplayCrop(crop)
            }
            EmulatorBridge.setDisplayCrop(crop)
            updateCrashContext()
        }
    }

    fun setFpsOverlayScale(scale: Int) {
        viewModelScope.launch {
            persistInterfaceSetting("fpsOverlayScale", { it.copy(fpsOverlayScale = scale) }) {
                preferences.setFpsOverlayScale(scale)
            }
        }
    }

    fun setFpsOverlayMetrics(metrics: Int) {
        viewModelScope.launch {
            persistInterfaceSetting("fpsOverlayMetrics", { it.copy(fpsOverlayMetrics = metrics) }) {
                preferences.setFpsOverlayMetrics(metrics)
            }
        }
    }

    fun setCheatEnabled(blockId: String, enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val gameKey = _uiState.value.cheatsGameKey ?: return@launch
            // Only this ID is written, so toggles made in the cheat manager
            // (which share the same state file) are preserved.
            cheatRepository.setBlockEnabled(gameKey, blockId, enabled)
            withContext(Dispatchers.Main.immediate) {
                val state = _uiState.value
                persistRuntimeState(state.copy(availableCheats = state.availableCheats.map { block ->
                    if (block.id == blockId) block.copy(enabled = enabled) else block
                }))
            }
            syncCheatsForCurrentGame(gameKey)
        }
    }

    /** Enables or disables every cheat in a group (category) at once. */
    fun setCheatGroupEnabled(blockIds: Collection<String>, enabled: Boolean) {
        if (blockIds.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val gameKey = _uiState.value.cheatsGameKey ?: return@launch
            val idSet = blockIds.toSet()
            cheatRepository.setBlocksEnabled(gameKey, idSet, enabled)
            withContext(Dispatchers.Main.immediate) {
                val state = _uiState.value
                persistRuntimeState(state.copy(availableCheats = state.availableCheats.map { block ->
                    if (block.id in idSet) block.copy(enabled = enabled) else block
                }))
            }
            syncCheatsForCurrentGame(gameKey)
        }
    }

    /**
     * Re-reads the installed cheats from storage so changes made in the cheat
     * manager (or a freshly installed pack) are reflected in the in-game menu.
     */
    fun refreshAvailableCheats() {
        viewModelScope.launch(Dispatchers.IO) {
            val path = currentGamePath
            val metadata = path?.takeIf { it.isNotBlank() }?.let { EmulatorBridge.getGameMetadata(it) }
            val learned = currentSegaCheatKey() ?: learnedSerialForCurrentGame()
            val serial = currentSegaCheatKey() ?: currentGameSerial.takeIf { it.isNotBlank() }
                ?: learned
                ?: metadata?.serial?.takeIf { it.isNotBlank() }
                .orEmpty()
            val crc = currentGameCrc.takeIf { it.isNotBlank() }
                ?: metadata?.serialWithCrc.extractCrc()
                .orEmpty()
            val keys = linkedSetOf<String>()
            metadata?.let {
                keys.addAll(
                    cheatLookupKeys(
                        it,
                        listOfNotNull(learned, currentGameSerial.takeIf(String::isNotBlank))
                    )
                )
            }
            if (serial.isNotBlank() && crc.isNotBlank()) keys.add("${serial}_$crc")
            if (crc.isNotBlank()) keys.add(crc)
            if (serial.isNotBlank()) {
                keys.add(serial)
                DiscSerial.normalize(serial)?.let(keys::add)
            }
            val config = cheatRepository.getGameConfig(
                gameKeys = keys.toList(),
                serial = serial,
                crc = crc.takeIf { it.isNotBlank() }
            ) ?: return@launch
            _uiState.update { it.copy(
                cheatsGameKey = config.gameKey,
                availableCheats = config.blocks
            ) }
            // Packs that were installed or toggled in the manager while the
            // game was already running have to reach the core as well.
            syncCheatsForCurrentGame(config.gameKey)
        }
    }

    /**
     * Loads (or reuses) the online cheat catalog and selects the packs that match
     * the running game. Called when the Cheats tab is opened; [forceRefresh]
     * bypasses a previous result for the same game.
     */
    fun loadCheatPacks(forceRefresh: Boolean = false) {
        val serial = currentGameSerial.trim()
        val crc = currentGameCrc.trim().uppercase(Locale.US)
        val catalogPlatform = currentCheatCatalogPlatform()
        val title = currentCheatCatalogGameTitle(catalogPlatform).takeIf {
            it.isNotEmpty() && !it.equals(BIOS_SESSION_TITLE, ignoreCase = true)
        }
        val identityKey = "$serial|$crc|${title.orEmpty()}"
        val snapshot = _cheatPackBrowser.value
        if (cheatPackCatalogJob?.isActive == true || cheatPackInstallJob?.isActive == true) return
        val alreadyLoaded = snapshot.identityKey == identityKey &&
            (snapshot.phase == CheatPackBrowserPhase.Content || snapshot.phase == CheatPackBrowserPhase.Empty)
        if (!forceRefresh && alreadyLoaded) return
        if (serial.isEmpty() && crc.isEmpty() && title == null) {
            _cheatPackBrowser.value = CheatPackBrowserState(
                phase = CheatPackBrowserPhase.Empty,
                identityKey = identityKey
            )
            return
        }
        _cheatPackBrowser.value = snapshot.beginCatalogLoad(identityKey, serial, crc)
        val gameKey = resolveCheatPackGameKey(serial, crc)
        cheatPackCatalogJob = viewModelScope.launch(Dispatchers.IO) {
            // "Installed" badges must survive a game/app restart, so read the
            // packs recorded on disk instead of relying on session memory.
            val persistedInstalledIds = gameKey
                ?.let { key ->
                    runCatching { cheatRepository.getInstalledCheatPackIds(key) }
                        .getOrDefault(emptySet())
                }
                .orEmpty()
            val remote = runCatching {
                remoteContentCatalogRepository.loadCheatCatalog(forceRefresh)
            }.getOrNull()
            val entries = remote?.entries.orEmpty()
            val selection = if (entries.isEmpty()) {
                null
            } else {
                runCatching {
                    selectInGameCheatPacks(
                        entries = entries,
                        serial = serial,
                        crc = crc,
                        gameTitle = title.orEmpty(),
                        platform = catalogPlatform
                    )
                }.getOrNull()
            }
            _cheatPackBrowser.update { current ->
                if (current.identityKey != identityKey) {
                    current
                } else {
                    current.applyCatalogSelection(selection).copy(
                        installedPackIds = current.installedPackIds + persistedInstalledIds
                    )
                }
            }
        }
    }

    /**
     * Downloads and installs a catalog pack for the running game. Existing user
     * cheats are merged, enabled blocks are preserved, and only the newly added
     * blocks start disabled, exactly like the cheat manager.
     */
    fun installCheatPack(pack: RemoteCheatPack) {
        if (cheatPackInstallJob?.isActive == true) return
        val serial = currentGameSerial.trim()
        val crc = currentGameCrc.trim().uppercase(Locale.US)
        val gameKey = resolveCheatPackGameKey(serial, crc)
        if (gameKey == null) {
            _cheatPackBrowser.update { it.failPackInstall(pack.id) }
            return
        }
        _cheatPackBrowser.update { it.startPackInstall(pack.id) }
        cheatPackInstallJob = viewModelScope.launch(Dispatchers.IO) {
            val installedBlocks = runCatching {
                val contents = remoteContentCatalogRepository.downloadCheatText(pack)
                cheatRepository.importCheatFile(
                    gameKey = gameKey,
                    contents = contents,
                    enableAllByDefault = false,
                    mergeWithExisting = true,
                    installedPack = InstalledCheatPack(
                        id = pack.id,
                        title = pack.title,
                        crc = pack.crc,
                        blockCount = pack.blockCount
                    )
                )
            }.getOrDefault(0)
            if (installedBlocks <= 0) {
                _cheatPackBrowser.update { it.failPackInstall(pack.id) }
                return@launch
            }
            finishCheatPackInstall(packId = pack.id)
        }
    }

    /**
     * Installs a user-selected PNACH file for the running game. Mirrors the cheat
     * manager: the file replaces the current one for this game and the newly
     * imported blocks start disabled.
     */
    fun importCheatPackText(contents: String, fallbackName: String?) {
        if (cheatPackInstallJob?.isActive == true) return
        val gameKey = resolveCheatPackGameKey(
            serial = currentGameSerial,
            crc = currentGameCrc,
            fallbackName = fallbackName
        ) ?: "cheat_${System.currentTimeMillis()}"
        _cheatPackBrowser.update { it.startImport() }
        cheatPackInstallJob = viewModelScope.launch(Dispatchers.IO) {
            val importedBlocks = if (contents.isBlank()) {
                0
            } else {
                runCatching {
                    cheatRepository.importCheatFile(
                        gameKey = gameKey,
                        contents = contents,
                        enableAllByDefault = false
                    )
                }.getOrDefault(0)
            }
            if (importedBlocks <= 0) {
                _cheatPackBrowser.update { it.failImport() }
                return@launch
            }
            finishCheatPackInstall(packId = null)
        }
    }

    /**
     * Publishes a finished install and pushes the new cheat file to the core.
     * Cheats have no global on/off switch in this app, so re-reading the game's
     * blocks is all that a fresh pack needs to become usable.
     */
    private fun finishCheatPackInstall(packId: String?) {
        _cheatPackBrowser.update { it.finishInstall(packId) }
        refreshAvailableCheats()
    }

    /**
     * Loads the preset catalog and re-resolves the effective shader selection.
     * Called when the in-game Shaders tab is opened so a shader changed in the
     * game manager (or the app-wide setting) is shown immediately.
     */
    fun refreshShaderBrowser() {
        if (shaderBrowserJob?.isActive == true || shaderPackInstallJob?.isActive == true) return
        val generation = ++shaderBrowserRefreshGeneration
        _shaderBrowser.update { it.copy(loading = true, message = null) }
        shaderBrowserJob = viewModelScope.launch(Dispatchers.IO) {
            val selection = loadShaderSelection()
            val presets = runCatching { retroArchShaderRepository.listPresets() }.getOrDefault(emptyList())
            val installed = runCatching { retroArchShaderRepository.hasInstalledPack() }.getOrDefault(false)
            _shaderBrowser.update { current ->
                if (current.busy || generation != shaderBrowserRefreshGeneration) {
                    // A pack install started while the scan was running; do not
                    // replace its progress with the pre-install catalog.
                    current.copy(loading = false, selection = selection)
                } else {
                    current.copy(
                        loading = false,
                        presets = presets,
                        installed = installed,
                        selection = selection
                    )
                }
            }
        }
    }

    private suspend fun refreshShaderBrowserSelection() {
        val selection = loadShaderSelection()
        _shaderBrowser.update { it.copy(selection = selection) }
    }

    private suspend fun loadShaderSelection(): ShaderChainSelection {
        val settings = preferences.settingsSnapshot.first()
        val profile = activePerGameKey()?.let(perGameSettingsRepository::get)
        return resolveShaderChainSelection(
            globalEnabled = settings.shaderChainEnabled,
            globalPreset = settings.shaderChainPreset,
            profile = profile
        )
    }

    /** Downloads the official RetroArch Slang shader pack from inside the game. */
    fun downloadOfficialShaderPack() {
        if (shaderPackInstallJob?.isActive == true || _shaderBrowser.value.busy) return
        ++shaderBrowserRefreshGeneration
        _shaderBrowser.update {
            it.copy(
                busy = true,
                progress = ShaderPackInstallProgress(ShaderPackInstallStage.DOWNLOADING),
                message = null
            )
        }
        shaderPackInstallJob = viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching {
                retroArchShaderRepository.downloadOfficialPack { progress ->
                    _shaderBrowser.update { it.copy(progress = progress) }
                }
            }
            finishShaderPackInstall(succeeded = result.isSuccess)
        }
    }

    /** Imports a user-provided shader-pack archive while the game is running. */
    fun importShaderPack(uri: Uri) {
        if (shaderPackInstallJob?.isActive == true || _shaderBrowser.value.busy) return
        ++shaderBrowserRefreshGeneration
        _shaderBrowser.update {
            it.copy(
                busy = true,
                progress = ShaderPackInstallProgress(ShaderPackInstallStage.INSTALLING),
                message = null
            )
        }
        shaderPackInstallJob = viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching { retroArchShaderRepository.importArchive(uri) }
            finishShaderPackInstall(succeeded = result.isSuccess)
        }
    }

    private suspend fun finishShaderPackInstall(succeeded: Boolean) {
        val presets = runCatching { retroArchShaderRepository.listPresets() }.getOrDefault(emptyList())
        val installed = runCatching { retroArchShaderRepository.hasInstalledPack() }.getOrDefault(false)
        val selection = loadShaderSelection()
        _shaderBrowser.update {
            it.copy(
                busy = false,
                loading = false,
                progress = null,
                presets = presets,
                installed = installed,
                selection = selection,
                message = if (succeeded) ShaderPackMessage.Installed else ShaderPackMessage.Failed
            )
        }
    }

    /**
     * Selects a preset for the running game. The write always goes to the
     * per-game profile; the app-wide shader preference stays untouched.
     */
    fun selectShaderPreset(path: String) {
        val preset = path.trim()
        applyShaderChainUpdate(
            if (preset.isEmpty()) {
                ShaderChainUpdate.GameDisabled
            } else {
                ShaderChainUpdate.gameEnabled(preset)
            }
        )
    }

    /** Restores inheritance from the app-wide shader setting for this game. */
    fun useGlobalShaderSettings() {
        applyShaderChainUpdate(ShaderChainUpdate.InheritGlobal)
    }

    /**
     * Enables or disables the shader chain for the running game. Disabling
     * writes a game-only override but keeps the game preset so enabling the
     * switch again restores it; the global preference is never edited.
     */
    fun setInGameShadersEnabled(enabled: Boolean) {
        val selection = _shaderBrowser.value.selection
        if (!enabled) {
            applyShaderChainUpdate(
                ShaderChainUpdate(
                    overrideEnabled = false,
                    preset = selection.gamePreset
                )
            )
            return
        }
        val targetPreset = when {
            selection.usesGameProfile && selection.gamePreset.isNotEmpty() -> selection.gamePreset
            selection.globalPreset.isNotEmpty() -> selection.globalPreset
            selection.gamePreset.isNotEmpty() -> selection.gamePreset
            else -> return
        }
        val inheritGlobal = selection.globalEnabled &&
            selection.globalPreset.isNotEmpty() &&
            !(selection.usesGameProfile && selection.gamePreset.isNotEmpty())
        applyShaderChainUpdate(
            if (inheritGlobal) {
                ShaderChainUpdate.InheritGlobal
            } else {
                ShaderChainUpdate.gameEnabled(targetPreset)
            }
        )
    }

    private fun applyShaderChainUpdate(update: ShaderChainUpdate) {
        viewModelScope.launch(Dispatchers.IO) {
            shaderSelectionMutex.withLock {
                runCatching {
                    val gameKey = activePerGameKey()
                    if (gameKey != null) {
                        // Inheriting the global shader does not need a profile:
                        // do not create one just for returning to the default.
                        val hasProfile = perGameSettingsRepository.get(gameKey) != null
                        if (hasProfile || update.overrideEnabled != null) {
                            withContext(Dispatchers.Main.immediate) {
                                persistRuntimeState(_uiState.value, shaderChainUpdate = update)
                            }
                        }
                    } else {
                        // BIOS-only sessions have no per-game profile. The
                        // app-wide value is the only scope that can persist.
                        when (update.overrideEnabled) {
                            null -> Unit
                            true -> preferences.setShaderChain(true, update.preset)
                            false -> preferences.setShaderChain(false, "")
                        }
                    }
                    // Keep the app-wide "RetroArch shaders" switch in sync with
                    // a game profile that just enabled shaders. The global
                    // preset is intentionally left untouched: enabling it for
                    // other games would change the app-wide selection. When a
                    // global preset is already chosen but switched off, leave
                    // that deliberate choice alone.
                    if (gameKey != null && update.overrideEnabled == true) {
                        val globalSettings = preferences.settingsSnapshot.first()
                        if (!globalSettings.shaderChainEnabled && globalSettings.shaderChainPreset.isBlank()) {
                            preferences.setShaderChain(enabled = true, preset = "")
                        }
                    }
                    val selection = loadShaderSelection()
                    _shaderBrowser.update { it.copy(selection = selection, message = null) }
                    pushShaderChainToNative(selection)
                }.onFailure { error ->
                    Log.w(TAG, "Could not apply the in-game shader selection", error)
                }
            }
        }
    }

    private suspend fun pushShaderChainToNative(selection: ShaderChainSelection) {
        EmulatorBridge.setSetting(
            "EmuCoreH/Runtime",
            "ShaderChainEnabled",
            "bool",
            selection.effectiveEnabled.toString()
        )
        EmulatorBridge.setSetting(
            "EmuCoreH/Runtime",
            "ShaderChainPreset",
            "string",
            selection.effectivePreset
        )
    }

    /**
     * Catalog platform of the running game. Sega cores share one catalog with
     * distinct platform tags, so the in-game browser has to ask for the same
     * platform the cheat manager uses.
     */
    private fun currentCheatCatalogPlatform(): String {
        val path = currentGamePath?.takeIf(String::isNotBlank) ?: return "FLYCAST"
        val platform = runCatching {
            com.sbro.emucoreh.core.SegaPlatformDetector.detect(getApplication(), path)
        }.getOrNull()
        return platform?.takeIf { it.isSega }?.name ?: "FLYCAST"
    }

    /**
     * Title used for catalog matching. Flycast matches on the clean display
     * title, while Sega revisions are only distinguishable in the file name
     * (region/revision markers), which is what the cheat manager matches too.
     */
    private fun currentCheatCatalogGameTitle(catalogPlatform: String): String {
        val displayTitle = currentGameTitle.trim()
        if (catalogPlatform == "FLYCAST") return displayTitle
        val path = currentGamePath?.takeIf(String::isNotBlank) ?: return displayTitle
        val fileName = if (path.startsWith("content://")) {
            DocumentPathResolver.getDisplayName(getApplication(), path)
        } else {
            File(path).name
        }
        return fileName.substringBeforeLast('.').takeIf(String::isNotBlank) ?: displayTitle
    }

    fun toggleFrameLimit() {
        setFrameLimitEnabled(!_uiState.value.frameLimitEnabled)
    }

    fun setFrameLimitEnabled(enabled: Boolean) {
        viewModelScope.launch {
            persistRuntimeState(_uiState.value.copy(frameLimitEnabled = enabled)) {
                preferences.setFrameLimitEnabled(enabled)
            }
            EmulatorBridge.setFrameLimitEnabled(enabled)
            updateCrashContext()
        }
    }

    fun setTargetFps(value: Int) {
        viewModelScope.launch {
            val clamped = if (value <= 0) 0 else value.coerceIn(20, 120)
            persistRuntimeState(_uiState.value.copy(targetFps = clamped)) {
                preferences.setTargetFps(clamped)
            }
            EmulatorBridge.setTargetFps(clamped, _uiState.value.ntscFramerate, _uiState.value.palFramerate)
            updateCrashContext()
        }
    }

    fun setNtscFramerate(value: Float) {
        viewModelScope.launch {
            val sanitized = if (value.isFinite()) {
                value.coerceIn(AppPreferences.MIN_REGION_FRAMERATE, AppPreferences.MAX_REGION_FRAMERATE)
            } else {
                AppPreferences.DEFAULT_NTSC_FRAMERATE
            }
            persistRuntimeState(_uiState.value.copy(ntscFramerate = sanitized)) {
                preferences.setNtscFramerate(sanitized)
            }
            EmulatorBridge.setTargetFps(
                _uiState.value.targetFps,
                sanitized,
                _uiState.value.palFramerate
            )
            updateCrashContext()
        }
    }

    fun setPalFramerate(value: Float) {
        viewModelScope.launch {
            val sanitized = if (value.isFinite()) {
                value.coerceIn(AppPreferences.MIN_REGION_FRAMERATE, AppPreferences.MAX_REGION_FRAMERATE)
            } else {
                AppPreferences.DEFAULT_PAL_FRAMERATE
            }
            persistRuntimeState(_uiState.value.copy(palFramerate = sanitized)) {
                preferences.setPalFramerate(sanitized)
            }
            EmulatorBridge.setTargetFps(
                _uiState.value.targetFps,
                _uiState.value.ntscFramerate,
                sanitized
            )
            updateCrashContext()
        }
    }

    fun setAudioVolume(value: Int) {
        viewModelScope.launch {
            val clamped = value.coerceIn(AudioDefaults.VOLUME_MIN, AudioDefaults.VOLUME_MAX)
            val newState = _uiState.value.copy(audioVolume = clamped)
            persistRuntimeState(newState) {
                preferences.setAudioVolume(clamped)
            }
            EmulatorBridge.setSetting("EmuCoreH/Audio", "Volume", "int", clamped.toString())
            updateCrashContext()
        }
    }

    fun setAudioMuted(muted: Boolean) {
        viewModelScope.launch {
            val newState = _uiState.value.copy(audioMuted = muted)
            persistRuntimeState(newState) {
                preferences.setAudioMuted(muted)
            }
            EmulatorBridge.setSetting("EmuCoreH/Audio", "Mute", "bool", muted.toString())
            updateCrashContext()
        }
    }

    private suspend fun configureTouchPlatform(platform: EmulationPlatform) {
        if (currentTouchPlatform == platform && (!platform.usesPlatformTouchLayouts || currentGlobalSegaTouchProfile != null)) return
        segaTouchProfileJob?.cancel()
        currentTouchPlatform = platform
        currentGlobalSegaTouchProfile = if (platform.usesPlatformTouchLayouts) segaTouchPreferences.load(platform) else null
        val baseState = if (platform.usesPlatformTouchLayouts) _uiState.value else
            _uiState.value.withOverlayLayoutSnapshot(preferences.overlayLayoutSnapshot.first())
                .copy(customTouchControls = preferences.customTouchControls.first())
        _uiState.value = resolvedTouchState(baseState)
        if (platform.usesPlatformTouchLayouts) segaTouchProfileJob = viewModelScope.launch {
            segaTouchPreferences.observe(platform).collect { profile ->
                if (currentTouchPlatform != platform) return@collect
                currentGlobalSegaTouchProfile = profile
                _uiState.value = resolvedTouchState(_uiState.value)
            }
        }
    }

    /** Touch layout (the game's, else the console's) plus the effective interface settings. */
    private fun resolvedTouchState(state: EmulationUiState): EmulationUiState = applyInterfaceSettings(
        state.withTouchControlsProfile(
            layout = currentTouchControlsLayoutProfile ?: currentGlobalSegaTouchProfile?.layout,
            customControls = currentCustomTouchControlsProfile ?: currentGlobalSegaTouchProfile?.customControls
        )
    )

    private fun applyOverlayLayoutSnapshot(snapshot: OverlayLayoutSnapshot) {
        globalInterfaceSettings = globalInterfaceSettings.withOverlayLayoutSnapshot(snapshot).sanitized()
        val overlayState = _uiState.value.withOverlayLayoutSnapshot(snapshot)
        _uiState.value = resolvedTouchState(overlayState)
    }

    private fun EmulationUiState.withOverlayLayoutSnapshot(snapshot: OverlayLayoutSnapshot): EmulationUiState {
        return copy(
            overlayScale = snapshot.overlayScale,
            overlayOpacity = snapshot.overlayOpacity,
            hideOverlayOnGamepad = snapshot.hideOverlayOnGamepad,
            dpadOffset = snapshot.dpadOffset,
            lstickOffset = snapshot.lstickOffset,
            rstickOffset = snapshot.rstickOffset,
            actionOffset = snapshot.actionOffset,
            lbtnOffset = snapshot.lbtnOffset,
            rbtnOffset = snapshot.rbtnOffset,
            centerOffset = snapshot.centerOffset,
            stickScale = snapshot.stickScale,
            leftStickSensitivity = snapshot.leftStickSensitivity,
            rightStickSensitivity = snapshot.rightStickSensitivity,
            invertLeftStick = snapshot.invertLeftStick,
            invertRightStick = snapshot.invertRightStick,
            invertLeftStickHorizontal = snapshot.invertLeftStickHorizontal,
            invertRightStickHorizontal = snapshot.invertRightStickHorizontal,
            stickSurfaceMode = snapshot.stickSurfaceMode,
            controlLayouts = snapshot.controlLayouts
        )
    }

    private fun EmulationUiState.toTouchControlsLayoutProfile(): TouchControlsLayoutProfile {
        return TouchControlsLayoutProfile(
            dpadOffset = dpadOffset,
            lstickOffset = lstickOffset,
            rstickOffset = rstickOffset,
            actionOffset = actionOffset,
            lbtnOffset = lbtnOffset,
            rbtnOffset = rbtnOffset,
            centerOffset = centerOffset,
            stickScale = stickScale,
            controlLayouts = controlLayouts
        )
    }

    private fun currentGameSubtitle(): String = buildList {
        currentGameSerial.takeIf { it.isNotBlank() }?.let(::add)
        currentGameRegionLabel.takeIf { it.isNotBlank() }?.let(::add)
        currentGameCrc.takeIf { it.isNotBlank() }?.let(::add)
    }.joinToString("  /  ")

    private fun formatDiscSerial(serial: String): String {
        val trimmed = serial.uppercase().trim()
        // Dreamcast product codes are already hyphenated (MK-51035, T-17702D-50).
        if (trimmed.contains('-')) return trimmed
        val compact = trimmed.replace(Regex("[^A-Z0-9]"), "")
        return if (compact.length >= 8) "${compact.take(4)}-${compact.substring(4)}" else serial
    }

    private fun resolveRegionLabel(serial: String, path: String): String {
        return serialRegionLabel(serial) ?: filenameRegionLabel(path).orEmpty()
    }

    private fun serialRegionLabel(serial: String): String? {
        val prefix = serial.uppercase().replace(Regex("[^A-Z0-9]"), "").take(4)
        if (prefix.length < 4) return null
        return when (prefix) {
            "UCUS", "ULUS", "NPUH", "UCJS", "ULJS", "ULJM", "NPJH",
            "UCAS", "ULAS", "NPUG" -> "NTSC"
            "UCES", "ULES", "NPEH", "NPEG" -> "PAL"
            else -> null
        }
    }

    private fun filenameRegionLabel(path: String?): String? {
        if (path.isNullOrBlank()) return null
        val name = if (path.startsWith("content://")) {
            DocumentPathResolver.getDisplayName(getApplication(), path)
        } else {
            File(path).name
        }
        val lower = name.lowercase()
        return when {
            "usa" in lower || "(u)" in lower || "ntsc-u" in lower || "us " in lower -> "NTSC"
            "japan" in lower || "jpn" in lower || "(j)" in lower || "ntsc-j" in lower -> "NTSC"
            "europe" in lower || "eur" in lower || "(e)" in lower || "pal" in lower -> "PAL"
            else -> null
        }
    }

    private fun activePerGameKey(): String? = currentGamePath?.takeIf { it.isNotBlank() }

    private fun resolvePerGameTitle(state: EmulationUiState): String {
        return state.currentGameTitle
            .takeIf { it.isNotBlank() && it != BIOS_SESSION_TITLE }
            ?: currentGameTitle.takeIf { it.isNotBlank() && it != BIOS_SESSION_TITLE }
            ?: activePerGameKey()?.let { DocumentPathResolver.getDisplayName(getApplication(), it).substringBeforeLast('.') }
            ?: "Unknown Game"
    }

    private suspend fun persistGlobalTouchControlsLayout(state: EmulationUiState) {
        if (currentTouchPlatform.usesPlatformTouchLayouts) {
            segaTouchPreferences.save(currentTouchPlatform, state.toTouchControlsLayoutProfile(), state.customTouchControls)
        } else preferences.saveTouchControlsLayout(state.toTouchControlsLayoutProfile())
    }

    private suspend fun persistTouchControlsLayout(updatedState: EmulationUiState): EmulationUiState {
        val gameKey = activePerGameKey()
        return if (gameKey != null) {
            val layout = updatedState.toTouchControlsLayoutProfile()
            val title = resolvePerGameTitle(updatedState)
            val serial = currentGameSerial.takeIf { it.isNotBlank() }
            // The screen first, the file after it (see persistRuntimeState).
            currentTouchControlsLayoutProfile = layout
            val finalState = updatedState.copy(gameSettingsProfileActive = true)
            _uiState.value = finalState
            onProfileWriter {
                perGameSettingsRepository.edit(gameKey) { existing ->
                    existing.withTouchControlsLayout(
                        gameKey = gameKey,
                        gameTitle = title,
                        gameSerial = serial,
                        layout = layout
                    )
                }
            }
            finalState
        } else {
            currentTouchControlsLayoutProfile = null
            _uiState.value = updatedState
            persistGlobalTouchControlsLayout(updatedState)
            updatedState
        }
    }

    private suspend fun resetTouchControlsLayoutForCurrentScope() {
        val gameKey = activePerGameKey()
        if (gameKey == null) {
            currentTouchControlsLayoutProfile = null
            currentCustomTouchControlsProfile = null
            if (currentTouchPlatform.usesPlatformTouchLayouts) {
                segaTouchPreferences.reset(currentTouchPlatform)
                currentGlobalSegaTouchProfile = segaTouchPreferences.load(currentTouchPlatform)
                _uiState.value = resolvedTouchState(_uiState.value)
                return
            }
            preferences.resetControlsLayout()
            _uiState.value = _uiState.value
                .withOverlayLayoutSnapshot(preferences.overlayLayoutSnapshot.first())
                .copy(customTouchControls = preferences.customTouchControls.first())
                .let { applyInterfaceSettings(it) }
            return
        }

        // Reset to the built-in defaults for this game; dropping the override would
        // silently inherit the customized global layout.
        val resetLayout = if (currentTouchPlatform.usesPlatformTouchLayouts) SegaTouchLayouts.defaultProfile(currentTouchPlatform)
            else TouchControlsLayoutProfile()
        val platformLayouts = currentTouchPlatform.usesPlatformTouchLayouts
        val title = resolvePerGameTitle(_uiState.value)
        val serial = currentGameSerial.takeIf { it.isNotBlank() }
        val customControls = onProfileWriter {
            var kept: CustomTouchControlLibrary? = null
            perGameSettingsRepository.edit(gameKey) { existing ->
                kept = existing?.customTouchControls
                val reset = existing.withTouchControlsLayout(gameKey, title, serial, resetLayout)
                if (platformLayouts) {
                    reset.withCustomTouchControls(gameKey, title, serial, CustomTouchControlLibrary.Empty)
                } else reset
            }
            kept
        }

        currentTouchControlsLayoutProfile = resetLayout
        currentCustomTouchControlsProfile = if (platformLayouts) CustomTouchControlLibrary.Empty else customControls
        _uiState.value = _uiState.value
            .withOverlayLayoutSnapshot(preferences.overlayLayoutSnapshot.first())
            .withTouchControlsLayout(resetLayout)
            .copy(
                customTouchControls = currentCustomTouchControlsProfile
                    ?: currentGlobalSegaTouchProfile?.customControls
                    ?: preferences.customTouchControls.first(),
                gameSettingsProfileActive = true
            )
            .let { applyInterfaceSettings(it) }
    }

    /** Call it on the main thread: it publishes [updatedState] at once and then writes the file. */
    private suspend fun persistRuntimeState(
        updatedState: EmulationUiState,
        shaderChainUpdate: ShaderChainUpdate? = null,
        persistGlobal: suspend () -> Unit = {}
    ): EmulationUiState {
        val gameKey = activePerGameKey()
        val finalState = if (gameKey != null) updatedState.copy(gameSettingsProfileActive = true) else updatedState
        // The switch moves at once and nothing that changes while the file is written (the menu
        // being closed, the next switch) is put back afterwards.
        _uiState.value = finalState
        syncNativePerformanceOverlayState(finalState)
        if (gameKey == null) {
            persistGlobal()
            return finalState
        }
        val title = resolvePerGameTitle(updatedState)
        val serial = currentGameSerial.takeIf { it.isNotBlank() }
        val sessionTouchLayout = currentTouchControlsLayoutProfile
        val sessionCustomControls = currentCustomTouchControlsProfile
        onProfileWriter {
            val runtimeProfile = updatedState.toPerGameSettings(
                gameKey = gameKey,
                gameTitle = title,
                gameSerial = serial
            )
            perGameSettingsRepository.edit(gameKey) { existingProfile ->
                // Shader fields are absent from EmulationUiState, so an unrelated
                // in-game change preserves the stored selection. A shader action
                // passes its new override explicitly.
                val resolvedShaderOverrideEnabled = if (shaderChainUpdate != null) {
                    shaderChainUpdate.overrideEnabled
                } else {
                    existingProfile?.shaderChainOverrideEnabled
                }
                val resolvedShaderPreset = if (shaderChainUpdate != null) {
                    shaderChainUpdate.preset
                } else {
                    existingProfile?.shaderChainPreset.orEmpty()
                }
                val touchControlsLayout = existingProfile?.touchControlsLayout ?: sessionTouchLayout
                val customTouchControls = existingProfile?.customTouchControls
                    ?: sessionCustomControls
                val visualStyleOverride = existingProfile?.touchControlVisualStyle
                    ?: runtimeProfile.touchControlVisualStyle
                val pressEffectOverride = existingProfile?.touchControlPressEffect
                    ?: runtimeProfile.touchControlPressEffect
                val keyboardMouseOverride = existingProfile?.keyboardMouse
                val visualOverrideKeys = buildSet {
                    if (visualStyleOverride != null) add("touchControlVisualStyle")
                    if (pressEffectOverride != null) add("touchControlPressEffect")
                    if (keyboardMouseOverride != null) add("keyboardMouse")
                    if (existingProfile?.interfaceSettings != null) add("interfaceSettings")
                }
                // The state has the volume in use. The latency fields are not in it, so the stored ones stay.
                val audioOverrideKeys = existingProfile?.let { profile ->
                    if (profile.providedKeys == null) {
                        PER_GAME_AUDIO_KEYS
                    } else {
                        profile.providedKeys.intersect(PER_GAME_AUDIO_KEYS)
                    }
                }.orEmpty()
                val providedKeys = when {
                    runtimeProfile.providedKeys == null -> null
                    else -> buildSet<String> {
                        addAll(runtimeProfile.providedKeys)
                        addAll(visualOverrideKeys)
                        addAll(audioOverrideKeys)
                        if (touchControlsLayout != null) add(PER_GAME_TOUCH_CONTROLS_LAYOUT_KEY)
                        if (customTouchControls != null) add(PER_GAME_CUSTOM_TOUCH_CONTROLS_KEY)
                        if (existingProfile?.gpuDriverOverride != null) add("gpuDriverOverride")
                    }
                }
                runtimeProfile.copy(
                    touchControlsLayout = touchControlsLayout,
                    gpuDriverOverride = existingProfile?.gpuDriverOverride,
                    customTouchControls = customTouchControls,
                    touchControlVisualStyle = visualStyleOverride,
                    touchControlPressEffect = pressEffectOverride,
                    keyboardMouse = keyboardMouseOverride,
                    coreOptions = existingProfile?.coreOptions ?: runtimeProfile.coreOptions,
                    interfaceSettings = existingProfile?.interfaceSettings,
                    shaderChainOverrideEnabled = resolvedShaderOverrideEnabled,
                    shaderChainPreset = resolvedShaderPreset,
                    audioOutputLatencyMs = if ("audioOutputLatencyMs" in audioOverrideKeys) {
                        existingProfile?.audioOutputLatencyMs ?: runtimeProfile.audioOutputLatencyMs
                    } else {
                        runtimeProfile.audioOutputLatencyMs
                    },
                    audioMinimalOutputLatency = if ("audioMinimalOutputLatency" in audioOverrideKeys) {
                        existingProfile?.audioMinimalOutputLatency ?: runtimeProfile.audioMinimalOutputLatency
                    } else {
                        runtimeProfile.audioMinimalOutputLatency
                    },
                    providedKeys = providedKeys
                )
            }
        }
        return finalState
    }

    private fun syncCurrentGameProfileMetadata() {
        val gameKey = activePerGameKey() ?: return
        val resolvedTitle = resolvePerGameTitle(_uiState.value)
        val serial = currentGameSerial.takeIf { it.isNotBlank() }
        perGameSettingsRepository.edit(gameKey) { profile ->
            profile?.takeIf { it.gameTitle != resolvedTitle || it.gameSerial != serial }
                ?.copy(gameTitle = resolvedTitle, gameSerial = serial)
        }
    }

    private suspend fun resetCurrentGameProfile() {
        val gameKey = activePerGameKey() ?: return
        onProfileWriter { perGameSettingsRepository.delete(gameKey) }
        currentTouchControlsLayoutProfile = null
        currentCustomTouchControlsProfile = null
        setInterfaceSettingsProfile(null)
        publishInterfaceSettings()
        GamepadManager.clearPerGameOverrides()
        refreshKeyboardMouseOverride()
        // Restore the global/core-default value of any option that was overridden
        // only by this game, so the live core matches the reset profile.
        pendingPerGameCoreOptions.keys.forEach { key ->
            NativeApp.getCoreOption(key)?.let { baseValue -> NativeApp.applyCoreOption(key, baseValue) }
        }
        pendingPerGameCoreOptions = emptyMap()
        _uiState.update { it.copy(
            gameSettingsProfileActive = false,
            perGameCoreOptions = emptyMap(),
            gamepadBindingsByPad = emptyMap()
        ) }
        viewModelScope.launch {
            val settings = preferences.settingsSnapshot.first()
            globalInterfaceSettings = preferences.readInterfaceSettings()
            _uiState.value = _uiState.value
                .withOverlayLayoutSnapshot(preferences.overlayLayoutSnapshot.first())
                .withInterfaceSettings(globalInterfaceSettings)
                .copy(
                    touchControlVisualStyle = settings.touchControlVisualStyle,
                    touchControlPressEffect = settings.touchControlPressEffect,
                    customTouchControls = currentGlobalSegaTouchProfile?.customControls ?: settings.customTouchControls,
                    gameSettingsProfileActive = false,
                    perGameCoreOptions = emptyMap(),
                    gamepadStickDeadzone = settings.gamepadStickDeadzone,
                    gamepadLeftStickSensitivity = settings.gamepadLeftStickSensitivity,
                    gamepadRightStickSensitivity = settings.gamepadRightStickSensitivity,
                    gamepadLeftStickNegativeDeadzone = settings.gamepadLeftStickNegativeDeadzone,
                    gamepadRightStickNegativeDeadzone = settings.gamepadRightStickNegativeDeadzone,
                    gamepadLeftStickAntiDeadzone = settings.gamepadLeftStickAntiDeadzone,
                    gamepadRightStickAntiDeadzone = settings.gamepadRightStickAntiDeadzone,
                    gamepadLeftStickCurve = settings.gamepadLeftStickCurve,
                    gamepadRightStickCurve = settings.gamepadRightStickCurve
                ).let(::resolvedTouchState)
            // The deleted profile may have overridden the shader chain: fall
            // back to the app-wide selection and apply it to the live core.
            refreshShaderBrowserSelection()
            pushShaderChainToNative(_shaderBrowser.value.selection)
        }
    }

    private suspend fun loadLaunchConfig(): EmulationLaunchConfig {
        val profile = activePerGameKey()?.let(perGameSettingsRepository::get)
        val settings = preferences.settingsSnapshot.first()
        if (settings.customDriverPath != null || !profile?.gpuDriverOverride.isNullOrBlank()) {
            withContext(Dispatchers.IO) { com.sbro.emucoreh.core.DeviceGpuInfoProvider.preload(getApplication()) }
        }
        return EmulationLaunchConfig(
            gpuDriverPath = com.sbro.emucoreh.data.resolveGpuDriverSelection(settings.customDriverPath, profile?.gpuDriverOverride),
            biosPath = settings.biosPath,
            emulatorDataPath = settings.emulatorDataPath,
            renderer = if (currentTouchPlatform.isModel3) settings.model3Renderer else settings.renderer,
            upscaleMultiplier = settings.upscaleMultiplier,
            gpuHardwareProfile = settings.gpuHardwareProfile,
            aspectRatio = settings.aspectRatio,
            localMultiplayerMode = settings.localMultiplayerMode,
            displayCrop = settings.displayCrop,
            audioVolume = settings.audioVolume,
            audioMuted = settings.audioMuted,
            audioOutputLatencyMs = settings.audioOutputLatencyMs,
            audioMinimalOutputLatency = settings.audioMinimalOutputLatency,
            frameLimitEnabled = settings.frameLimitEnabled,
            vSyncEnabled = settings.vSyncEnabled,
            fastForwardSpeed = settings.fastForwardSpeed,
            targetFps = settings.targetFps,
            ntscFramerate = settings.ntscFramerate,
            palFramerate = settings.palFramerate,
            shaderChainEnabled = settings.shaderChainEnabled,
            shaderChainPreset = settings.shaderChainPreset,
            pressureModifierAmount = settings.pressureModifierAmount,
        ).applyProfile(profile)
    }

    private suspend fun loadLiveRuntimeSnapshot(): LiveRuntimeSnapshot {
        val profile = activePerGameKey()?.let(perGameSettingsRepository::get)
        val settings = preferences.settingsSnapshot.first()
        return LiveRuntimeSnapshot(
            showFps = settings.showFps,
            fpsOverlayMode = settings.fpsOverlayMode,
            confirmSaveLoadActions = settings.confirmSaveLoadActions,
            backButtonExitsGame = settings.backButtonExitsGame,
            renderer = if (currentTouchPlatform.isModel3) settings.model3Renderer else settings.renderer,
            upscale = settings.upscaleMultiplier,
            aspectRatio = settings.aspectRatio,
            localMultiplayerMode = settings.localMultiplayerMode,
            displayCrop = settings.displayCrop,
            frameLimitEnabled = settings.frameLimitEnabled,
            fastForwardSpeed = settings.fastForwardSpeed,
            racingMode = settings.racingMode,
            stickyButtons = settings.stickyButtons,
            touchscreenRightStick = settings.touchscreenRightStick,
            touchscreenRightStickSensitivity = settings.touchscreenRightStickSensitivity,
            touchscreenLeftStick = settings.touchscreenLeftStick,
            touchscreenLeftStickSensitivity = settings.touchscreenLeftStickSensitivity,
            touchHaptics = settings.touchHaptics,
            touchHapticsPreset = settings.touchHapticsPreset,
            touchHapticsStrength = settings.touchHapticsStrength,
            touchControlVisualStyle = settings.touchControlVisualStyle,
            touchControlPressEffect = settings.touchControlPressEffect,
            gyroMode = settings.gyroMode,
            gyroStickTarget = settings.gyroStickTarget,
            lightGunAimSource = settings.lightGunAimSource,
            lightGunCursorEnabled = settings.lightGunCursorEnabled,
            arcadeDevice1 = settings.arcadeDevice1,
            arcadeDevice2 = settings.arcadeDevice2,
            gyroSensitivity = settings.gyroSensitivity,
            gyroSmoothing = settings.gyroSmoothing,
            gyroInvertX = settings.gyroInvertX,
            gyroInvertY = settings.gyroInvertY,
            gamepadRightStickUpToR2 = settings.gamepadRightStickUpToR2,
            gamepadRightStickDownToL2 = settings.gamepadRightStickDownToL2,
            gamepadButtonHaptics = settings.gamepadButtonHaptics,
            gamepadStickDeadzone = settings.gamepadStickDeadzone,
            gamepadLeftStickSensitivity = settings.gamepadLeftStickSensitivity,
            gamepadRightStickSensitivity = settings.gamepadRightStickSensitivity,
            gamepadLeftStickNegativeDeadzone = settings.gamepadLeftStickNegativeDeadzone,
            gamepadRightStickNegativeDeadzone = settings.gamepadRightStickNegativeDeadzone,
            gamepadLeftStickAntiDeadzone = settings.gamepadLeftStickAntiDeadzone,
            gamepadRightStickAntiDeadzone = settings.gamepadRightStickAntiDeadzone,
            gamepadLeftStickCurve = settings.gamepadLeftStickCurve,
            gamepadRightStickCurve = settings.gamepadRightStickCurve,
            // Only a game's own buttons; GamepadManager adds the console's.
            gamepadBindingsByPad = emptyMap(),
            pressureModifierAmount = settings.pressureModifierAmount,
            autoSaveOnExit = false,
            autoLoadOnStart = false,
            targetFps = settings.targetFps,
            ntscFramerate = settings.ntscFramerate,
            palFramerate = settings.palFramerate,
        ).applyProfile(profile)
    }

    private fun EmulationLaunchConfig.applyProfile(profile: PerGameSettings?): EmulationLaunchConfig {
        if (profile == null) return this
        val resolvedShaderChain = profile.resolveShaderChain(
            globalEnabled = shaderChainEnabled,
            globalPreset = shaderChainPreset
        )
        fun <T> pick(key: String, current: T, value: PerGameSettings.() -> T): T {
            val keys = profile.providedKeys
            return if (keys == null || key in keys) profile.value() else current
        }
        return copy(
            renderer = if (currentTouchPlatform.isModel3) RendererDefaults.MODEL3_DEFAULT else pick("renderer", renderer) { renderer },
            upscaleMultiplier = pick("upscaleMultiplier", upscaleMultiplier) { upscaleMultiplier },
            aspectRatio = pick("aspectRatio", aspectRatio) { aspectRatio },
            localMultiplayerMode = pick("localMultiplayerMode", localMultiplayerMode) { localMultiplayerMode },
            displayCrop = pick("displayCrop", displayCrop) { displayCrop },
            frameLimitEnabled = pick("frameLimitEnabled", frameLimitEnabled) { frameLimitEnabled },
            targetFps = pick("targetFps", targetFps) { targetFps },
            ntscFramerate = pick("ntscFramerate", ntscFramerate) { ntscFramerate },
            palFramerate = pick("palFramerate", palFramerate) { palFramerate },
            shaderChainEnabled = resolvedShaderChain.enabled,
            shaderChainPreset = resolvedShaderChain.preset,
            pressureModifierAmount = pick("pressureModifierAmount", pressureModifierAmount) { pressureModifierAmount },
            audioVolume = pick("audioVolume", audioVolume) { audioVolume },
            audioMuted = pick("audioMuted", audioMuted) { audioMuted },
            audioOutputLatencyMs = pick("audioOutputLatencyMs", audioOutputLatencyMs) { audioOutputLatencyMs },
            audioMinimalOutputLatency = pick("audioMinimalOutputLatency", audioMinimalOutputLatency) { audioMinimalOutputLatency },
        )
    }

    private fun LiveRuntimeSnapshot.applyProfile(profile: PerGameSettings?): LiveRuntimeSnapshot {
        if (profile == null) return this
        fun <T> pick(key: String, current: T, value: PerGameSettings.() -> T): T {
            val keys = profile.providedKeys
            return if (keys == null || key in keys) profile.value() else current
        }
        return copy(
            showFps = pick("showFps", showFps) { showFps },
            fpsOverlayMode = pick("fpsOverlayMode", fpsOverlayMode) { fpsOverlayMode },
            racingMode = pick("racingMode", racingMode) { racingMode },
            stickyButtons = pick("stickyButtons", stickyButtons) { stickyButtons },
            touchscreenRightStick = pick("touchscreenRightStick", touchscreenRightStick) { touchscreenRightStick },
            touchscreenRightStickSensitivity = pick(
                "touchscreenRightStickSensitivity",
                touchscreenRightStickSensitivity
            ) { touchscreenRightStickSensitivity },
            touchscreenLeftStick = pick("touchscreenLeftStick", touchscreenLeftStick) { touchscreenLeftStick },
            touchscreenLeftStickSensitivity = pick(
                "touchscreenLeftStickSensitivity",
                touchscreenLeftStickSensitivity
            ) { touchscreenLeftStickSensitivity },
            touchHaptics = pick("touchHaptics", touchHaptics) { touchHaptics },
            touchHapticsPreset = pick("touchHapticsPreset", touchHapticsPreset) { touchHapticsPreset },
            touchHapticsStrength = touchHapticsStrength,
            touchControlVisualStyle = profile.touchControlVisualStyle ?: touchControlVisualStyle,
            touchControlPressEffect = profile.touchControlPressEffect ?: touchControlPressEffect,
            gyroMode = pick("gyroMode", gyroMode) { gyroMode },
            gyroStickTarget = pick("gyroStickTarget", gyroStickTarget) { gyroStickTarget },
            lightGunAimSource = pick("lightGunAimSource", lightGunAimSource) { lightGunAimSource },
            lightGunCursorEnabled = pick("lightGunCursorEnabled", lightGunCursorEnabled) { lightGunCursorEnabled },
            arcadeDevice1 = pick("arcadeDevice1", arcadeDevice1) { arcadeDevice1 },
            arcadeDevice2 = pick("arcadeDevice2", arcadeDevice2) { arcadeDevice2 },
            gyroSensitivity = pick("gyroSensitivity", gyroSensitivity) { gyroSensitivity },
            gyroSmoothing = pick("gyroSmoothing", gyroSmoothing) { gyroSmoothing },
            gyroInvertX = pick("gyroInvertX", gyroInvertX) { gyroInvertX },
            gyroInvertY = pick("gyroInvertY", gyroInvertY) { gyroInvertY },
            gamepadRightStickUpToR2 = pick("gamepadRightStickUpToR2", gamepadRightStickUpToR2) { gamepadRightStickUpToR2 },
            gamepadRightStickDownToL2 = pick("gamepadRightStickDownToL2", gamepadRightStickDownToL2) { gamepadRightStickDownToL2 },
            gamepadButtonHaptics = pick("gamepadButtonHaptics", gamepadButtonHaptics) { gamepadButtonHaptics },
            gamepadStickDeadzone = pick("gamepadStickDeadzone", gamepadStickDeadzone) { gamepadStickDeadzone },
            gamepadLeftStickSensitivity = pick("gamepadLeftStickSensitivity", gamepadLeftStickSensitivity) { gamepadLeftStickSensitivity },
            gamepadRightStickSensitivity = pick("gamepadRightStickSensitivity", gamepadRightStickSensitivity) { gamepadRightStickSensitivity },
            gamepadLeftStickNegativeDeadzone = pick("gamepadLeftStickNegativeDeadzone", gamepadLeftStickNegativeDeadzone) { gamepadLeftStickNegativeDeadzone },
            gamepadRightStickNegativeDeadzone = pick("gamepadRightStickNegativeDeadzone", gamepadRightStickNegativeDeadzone) { gamepadRightStickNegativeDeadzone },
            gamepadLeftStickAntiDeadzone = pick("gamepadLeftStickAntiDeadzone", gamepadLeftStickAntiDeadzone) { gamepadLeftStickAntiDeadzone },
            gamepadRightStickAntiDeadzone = pick("gamepadRightStickAntiDeadzone", gamepadRightStickAntiDeadzone) { gamepadRightStickAntiDeadzone },
            gamepadLeftStickCurve = pick("gamepadLeftStickCurve", gamepadLeftStickCurve) { gamepadLeftStickCurve },
            gamepadRightStickCurve = pick("gamepadRightStickCurve", gamepadRightStickCurve) { gamepadRightStickCurve },
            gamepadBindingsByPad = if (profile.providedKeys == null || "gamepadBindingsByPad" in profile.providedKeys) profile.gamepadBindingsByPad else gamepadBindingsByPad,
            pressureModifierAmount = pick("pressureModifierAmount", pressureModifierAmount) { pressureModifierAmount },
            autoSaveOnExit = pick("autoSaveOnExit", autoSaveOnExit) { autoSaveOnExit },
            autoLoadOnStart = pick("autoLoadOnStart", autoLoadOnStart) { autoLoadOnStart },
            renderer = if (currentTouchPlatform.isModel3) RendererDefaults.MODEL3_DEFAULT else pick("renderer", renderer) { renderer },
            upscale = pick("upscaleMultiplier", upscale) { upscaleMultiplier },
            aspectRatio = pick("aspectRatio", aspectRatio) { aspectRatio },
            localMultiplayerMode = pick("localMultiplayerMode", localMultiplayerMode) { localMultiplayerMode },
            displayCrop = pick("displayCrop", displayCrop) { displayCrop },
            frameLimitEnabled = pick("frameLimitEnabled", frameLimitEnabled) { frameLimitEnabled },
            targetFps = pick("targetFps", targetFps) { targetFps },
            ntscFramerate = pick("ntscFramerate", ntscFramerate) { ntscFramerate },
            palFramerate = pick("palFramerate", palFramerate) { palFramerate },
        )
    }

    private suspend fun EmulationUiState.toPerGameSettings(
        gameKey: String,
        gameTitle: String,
        gameSerial: String?
    ): PerGameSettings {
        val settings = preferences.settingsSnapshot.first()
        val profile = buildPerGameSettingsProfile(
            gameKey = gameKey,
            gameTitle = gameTitle,
            gameSerial = gameSerial,
            settings = settings
        )
        val providedKeys = computeProvidedKeys(settings, profile)
        return profile.copy(providedKeys = providedKeys)
    }

    private fun EmulationUiState.buildPerGameSettingsProfile(
        gameKey: String,
        gameTitle: String,
        gameSerial: String?,
        settings: SettingsSnapshot
    ): PerGameSettings {
        return PerGameSettings(
            gameKey = gameKey,
            gameTitle = gameTitle,
            gameSerial = gameSerial,
            renderer = renderer,
            upscaleMultiplier = upscale,
            aspectRatio = aspectRatio,
            localMultiplayerMode = localMultiplayerMode,
            displayCrop = displayCrop,
            showFps = showFps,
            fpsOverlayMode = fpsOverlayMode,
            frameLimitEnabled = frameLimitEnabled,
            racingMode = racingMode,
            stickyButtons = stickyButtons,
            touchscreenRightStick = touchscreenRightStick,
            touchscreenRightStickSensitivity = touchscreenRightStickSensitivity,
            touchscreenLeftStick = touchscreenLeftStick,
            touchscreenLeftStickSensitivity = touchscreenLeftStickSensitivity,
            touchHaptics = touchHaptics,
            touchHapticsPreset = touchHapticsPreset,
            touchControlVisualStyle = touchControlVisualStyle.takeIf { it != settings.touchControlVisualStyle },
            touchControlPressEffect = touchControlPressEffect.takeIf { it != settings.touchControlPressEffect },
            gyroMode = gyroMode,
            gyroStickTarget = gyroStickTarget,
            lightGunAimSource = lightGunAimSource,
            lightGunCursorEnabled = lightGunCursorEnabled,
            arcadeDevice1 = arcadeDevice1,
            arcadeDevice2 = arcadeDevice2,
            gyroSensitivity = gyroSensitivity,
            gyroSmoothing = gyroSmoothing,
            gyroInvertX = gyroInvertX,
            gyroInvertY = gyroInvertY,
            gamepadRightStickUpToR2 = gamepadRightStickUpToR2,
            gamepadRightStickDownToL2 = gamepadRightStickDownToL2,
            gamepadButtonHaptics = gamepadButtonHaptics,
            gamepadStickDeadzone = gamepadStickDeadzone,
            gamepadLeftStickSensitivity = gamepadLeftStickSensitivity,
            gamepadRightStickSensitivity = gamepadRightStickSensitivity,
            gamepadLeftStickNegativeDeadzone = gamepadLeftStickNegativeDeadzone,
            gamepadRightStickNegativeDeadzone = gamepadRightStickNegativeDeadzone,
            gamepadLeftStickAntiDeadzone = gamepadLeftStickAntiDeadzone,
            gamepadRightStickAntiDeadzone = gamepadRightStickAntiDeadzone,
            gamepadLeftStickCurve = gamepadLeftStickCurve,
            gamepadRightStickCurve = gamepadRightStickCurve,
            gamepadBindingsByPad = gamepadBindingsByPad,
            pressureModifierAmount = pressureModifierAmount,
            autoSaveOnExit = autoSaveOnExit,
            autoLoadOnStart = autoLoadOnStart,
            targetFps = targetFps,
            ntscFramerate = ntscFramerate,
            palFramerate = palFramerate,
            audioVolume = audioVolume,
            audioMuted = audioMuted,
        )
    }

    private fun EmulationUiState.computeProvidedKeys(
        settings: SettingsSnapshot,
        profile: PerGameSettings
    ): Set<String> = buildSet {
        if (renderer != (if (currentTouchPlatform.isModel3) settings.model3Renderer else settings.renderer)) add("renderer")
        if (upscale != settings.upscaleMultiplier) add("upscaleMultiplier")
        if (aspectRatio != settings.aspectRatio) add("aspectRatio")
        if (localMultiplayerMode != settings.localMultiplayerMode) add("localMultiplayerMode")
        if (displayCrop != settings.displayCrop) add("displayCrop")
        if (showFps != settings.showFps) add("showFps")
        if (fpsOverlayMode != settings.fpsOverlayMode) add("fpsOverlayMode")
        if (frameLimitEnabled != settings.frameLimitEnabled) add("frameLimitEnabled")
        if (racingMode != settings.racingMode) add("racingMode")
        if (stickyButtons != settings.stickyButtons) add("stickyButtons")
        if (touchscreenRightStick != settings.touchscreenRightStick) add("touchscreenRightStick")
        if (touchscreenRightStickSensitivity != settings.touchscreenRightStickSensitivity) {
            add("touchscreenRightStickSensitivity")
        }
        if (touchscreenLeftStick != settings.touchscreenLeftStick) add("touchscreenLeftStick")
        if (touchscreenLeftStickSensitivity != settings.touchscreenLeftStickSensitivity) {
            add("touchscreenLeftStickSensitivity")
        }
        if (touchHaptics != settings.touchHaptics) add("touchHaptics")
        if (touchHapticsPreset != settings.touchHapticsPreset) add("touchHapticsPreset")
        if (profile.touchControlVisualStyle != null) add("touchControlVisualStyle")
        if (profile.touchControlPressEffect != null) add("touchControlPressEffect")
        if (gyroMode != settings.gyroMode) add("gyroMode")
        if (gyroStickTarget != settings.gyroStickTarget) add("gyroStickTarget")
        if (lightGunAimSource != settings.lightGunAimSource) add("lightGunAimSource")
        if (lightGunCursorEnabled != settings.lightGunCursorEnabled) add("lightGunCursorEnabled")
        if (arcadeDevice1 != settings.arcadeDevice1) add("arcadeDevice1")
        if (arcadeDevice2 != settings.arcadeDevice2) add("arcadeDevice2")

        if (gyroSensitivity != settings.gyroSensitivity) add("gyroSensitivity")
        if (gyroSmoothing != settings.gyroSmoothing) add("gyroSmoothing")
        if (gyroInvertX != settings.gyroInvertX) add("gyroInvertX")
        if (gyroInvertY != settings.gyroInvertY) add("gyroInvertY")
        if (gamepadRightStickUpToR2 != settings.gamepadRightStickUpToR2) add("gamepadRightStickUpToR2")
        if (gamepadRightStickDownToL2 != settings.gamepadRightStickDownToL2) add("gamepadRightStickDownToL2")
        if (gamepadButtonHaptics != settings.gamepadButtonHaptics) add("gamepadButtonHaptics")
        if (gamepadStickDeadzone != settings.gamepadStickDeadzone) add("gamepadStickDeadzone")
        if (gamepadLeftStickSensitivity != settings.gamepadLeftStickSensitivity) add("gamepadLeftStickSensitivity")
        if (gamepadRightStickSensitivity != settings.gamepadRightStickSensitivity) add("gamepadRightStickSensitivity")
        if (gamepadLeftStickNegativeDeadzone != settings.gamepadLeftStickNegativeDeadzone) add("gamepadLeftStickNegativeDeadzone")
        if (gamepadRightStickNegativeDeadzone != settings.gamepadRightStickNegativeDeadzone) add("gamepadRightStickNegativeDeadzone")
        if (gamepadLeftStickAntiDeadzone != settings.gamepadLeftStickAntiDeadzone) add("gamepadLeftStickAntiDeadzone")
        if (gamepadRightStickAntiDeadzone != settings.gamepadRightStickAntiDeadzone) add("gamepadRightStickAntiDeadzone")
        if (gamepadLeftStickCurve != settings.gamepadLeftStickCurve) add("gamepadLeftStickCurve")
        if (gamepadRightStickCurve != settings.gamepadRightStickCurve) add("gamepadRightStickCurve")
        if (gamepadBindingsByPad.isNotEmpty()) add("gamepadBindingsByPad")
        if (pressureModifierAmount != settings.pressureModifierAmount) add("pressureModifierAmount")
        if (autoSaveOnExit) add("autoSaveOnExit")
        if (autoLoadOnStart) add("autoLoadOnStart")
        if (targetFps != settings.targetFps) add("targetFps")
        if (ntscFramerate != settings.ntscFramerate) add("ntscFramerate")
        if (palFramerate != settings.palFramerate) add("palFramerate")
        if (audioVolume != settings.audioVolume) add("audioVolume")
        if (audioMuted != settings.audioMuted) add("audioMuted")
    }

    private fun refreshCurrentGameCheats(
        metadata: com.sbro.emucoreh.core.GameMetadata
    ) {
        val segaKey = currentSegaCheatKey()
        val learned = segaKey ?: learnedSerialForCurrentGame()
        val serial = segaKey ?: metadata.serial?.takeIf { it.isNotBlank() }
            ?: learned
            ?: currentGameSerial.takeIf { it.isNotBlank() }
            .orEmpty()
        val crc = metadata.serialWithCrc.extractCrc()
        val config = cheatRepository.getGameConfig(
            gameKeys = cheatLookupKeys(
                metadata,
                listOfNotNull(learned, currentGameSerial.takeIf(String::isNotBlank))
            ),
            serial = serial,
            crc = crc
        )
        _uiState.update { it.copy(
            cheatsGameKey = config?.gameKey,
            availableCheats = config?.blocks.orEmpty()
        ) }
        if (config != null) {
            cheatRepository.syncActiveCheats(config.gameKey, serial, crc)
        }
    }

    /**
     * Product code the library learned from the running core. Container games
     * (and content URIs) do not expose their serial while scanning, so the
     * cheat manager files their packs under this value while the launch
     * metadata alone cannot look them up.
     */
    private fun learnedSerialForCurrentGame(): String? {
        val path = currentGamePath?.takeIf { it.isNotBlank() } ?: return null
        val fileName = if (path.startsWith("content://")) {
            DocumentPathResolver.getDisplayName(getApplication(), path)
        } else {
            File(path).name
        }
        return runCatching {
            LearnedSerialRepository.forContext(getApplication()).serialFor(fileName)
        }.getOrNull()
    }

    /**
     * Presents an analog controller on both ports. The core keeps it in
     * digital mode until a game enables analog/rumble, and the analog class is
     * what drives vibration, so rumble works with touch controls and gamepads
     * alike.
     */
    private fun syncPadAnalogModeForLaunch() {
        NativeApp.setPadAnalogMode(0, true)
        NativeApp.setPadAnalogMode(1, true)
    }

    private fun currentSegaCheatKey(): String? {
        val path = currentGamePath?.takeIf(String::isNotBlank) ?: return null
        val platform = com.sbro.emucoreh.core.SegaPlatformDetector.detect(getApplication(), path)
        return if (platform.isSega) com.sbro.emucoreh.data.SegaCheatIdentity.key(path, platform.name) else null
    }

    private fun syncCheatsForCurrentGame(gameKeyOverride: String? = null) {
        val state = _uiState.value
        val serial = currentSegaCheatKey() ?: currentGameSerial.takeIf { it.isNotBlank() }
            ?: learnedSerialForCurrentGame()
        val crc = currentGameCrc.takeIf { it.isNotBlank() }
        val gameKey = gameKeyOverride
            ?: state.cheatsGameKey
            ?: serial
            ?: crc
            ?: "game"
        cheatRepository.syncActiveCheats(
            gameKey = gameKey,
            serial = serial,
            crc = crc
        )
        val coreCheatFile = cheatRepository.activeCoreCheatFile(gameKey, serial, crc)
        if (coreCheatFile != null) {
            NativeApp.loadCheats(coreCheatFile.absolutePath)
        } else {
            NativeApp.clearCheats()
        }
    }

    private fun cheatLookupKeys(
        metadata: com.sbro.emucoreh.core.GameMetadata,
        extraSerials: Collection<String> = emptyList()
    ): List<String> {
        val keys = linkedSetOf<String>()
        metadata.serialWithCrc?.trim()?.takeIf { it.isNotBlank() }?.let(keys::add)
        metadata.serialWithCrc.extractSerialAndCrcKey()?.let(keys::add)
        metadata.serialWithCrc.extractCrc()?.let(keys::add)
        (listOf(metadata.serial) + extraSerials).forEach { raw ->
            val value = raw?.trim()?.takeIf { it.isNotBlank() } ?: return@forEach
            keys += value
            DiscSerial.normalize(value)?.let { keys += it }
        }
        metadata.title.trim().takeIf { it.isNotBlank() }?.let(keys::add)
        return keys.toList()
    }

    fun setSlot(slot: Int) {
        _uiState.update { it.copy(currentSlot = normalizeManualSaveSlot(slot)) }
        refreshSaveStateMetadata()
    }

    private fun normalizeSaveSlot(slot: Int): Int = slot.coerceIn(AUTO_SAVE_SLOT, 10)

    private fun normalizeManualSaveSlot(slot: Int): Int = slot.coerceIn(1, 10)

    fun setAutoSaveEnabled(enabled: Boolean) {
        viewModelScope.launch {
            persistInterfaceSetting("autoSaveEnabled", { it.copy(autoSaveEnabled = enabled) }) {
                preferences.setAutoSaveEnabled(enabled)
            }
        }
    }

    fun setAutoSaveIntervalMinutes(value: Int) {
        viewModelScope.launch {
            persistInterfaceSetting("autoSaveIntervalMinutes", { it.copy(autoSaveIntervalMinutes = value.coerceIn(1, 999)) }) {
                preferences.setAutoSaveIntervalMinutes(value)
            }
        }
    }

    fun setAutoSaveOnExit(enabled: Boolean) {
        viewModelScope.launch {
            val updated = _uiState.value.copy(autoSaveOnExit = enabled)
            persistRuntimeState(updated)
        }
    }

    fun setAutoLoadOnStart(enabled: Boolean) {
        viewModelScope.launch {
            val updated = _uiState.value.copy(autoLoadOnStart = enabled)
            persistRuntimeState(updated)
        }
    }

    @Synchronized
    private fun refreshSaveStateMetadata() {
        val path = currentGamePath
        savePreviewJob?.cancel()
        if (path.isNullOrBlank()) {
            _uiState.update { it.copy(
                currentSlotLastModified = 0L,
                currentSlotPreviewPath = null,
                autoSaveLastModified = 0L,
                autoSavePreviewPath = null
            ) }
            return
        }

        val slot = _uiState.value.currentSlot
        val platform = if (currentTouchPlatformIdentity == path) currentTouchPlatform else null
        savePreviewJob = viewModelScope.launch(Dispatchers.IO) {
            val currentSlotFile = resolveSaveStateFile(path, slot, platform)?.takeIf { it.exists() }
            val autoSaveFile = resolveSaveStateFile(path, AUTO_SAVE_SLOT, platform)?.takeIf { it.exists() }
            ensureActive()
            val currentPreview = currentSlotFile?.let { file ->
                runCatching { saveStateRepository.getPreviewImagePath(file) }.getOrNull()
            }
            ensureActive()
            val autoSavePreview = autoSaveFile?.let { file ->
                runCatching { saveStateRepository.getPreviewImagePath(file) }.getOrNull()
            }
            val currentModified = currentSlotFile?.lastModified() ?: 0L
            val autoSaveModified = autoSaveFile?.lastModified() ?: 0L
            val currentPreviewVersion = currentPreview?.let { File(it).lastModified() } ?: 0L
            val autoSavePreviewVersion = autoSavePreview?.let { File(it).lastModified() } ?: 0L
            withContext(Dispatchers.Main.immediate) {
                if (currentGamePath != path || _uiState.value.currentSlot != slot) return@withContext
                _uiState.update { it.copy(
                    currentSlotLastModified = currentModified,
                    autoSaveLastModified = autoSaveModified,
                    currentSlotPreviewPath = currentPreview,
                    autoSavePreviewPath = autoSavePreview,
                    currentSlotPreviewVersion = currentPreviewVersion,
                    autoSavePreviewVersion = autoSavePreviewVersion
                ) }
            }
        }
    }

    /** Every manual slot with its time and picture, for the second display's save gallery. */
    internal suspend fun companionSaveSlots(): List<CompanionSaveSlot> = withContext(Dispatchers.IO) {
        val path = currentGamePath ?: return@withContext emptyList()
        (1..10).map { slot ->
            val file = resolveSaveStateFile(path, slot)?.takeIf { it.exists() }
            CompanionSaveSlot(
                slot = slot,
                modified = file?.lastModified() ?: 0L,
                previewPath = file?.let { runCatching { saveStateRepository.getPreviewImagePath(it) }.getOrNull() }
            )
        }
    }

    private fun saveStateLastModified(gamePath: String, slot: Int): Long {
        val file = resolveSaveStateFile(gamePath, slot) ?: return 0L
        return file.takeIf { it.exists() }?.lastModified() ?: 0L
    }

    private suspend fun waitForSaveStateUpdate(gamePath: String, slot: Int, previousModified: Long): Boolean {
        val statePath = runCatching { NativeApp.getCurrentSaveStatePath(slot) }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: runCatching { NativeApp.getSaveStatePathForFile(gamePath, slot) }.getOrNull()
            ?: return false
        val fallbackFile = File(statePath)
        repeat(40) {
            val file = resolveSaveStateFile(gamePath, slot) ?: fallbackFile
            val modified = file.takeIf { it.exists() }?.lastModified() ?: 0L
            if (modified > 0L && modified != previousModified) {
                return true
            }
            delay(250.milliseconds)
        }
        return (resolveSaveStateFile(gamePath, slot) ?: fallbackFile).exists()
    }

    private fun resolveSaveStateFile(gamePath: String, slot: Int, platform: EmulationPlatform? = null): File? {
        // The identity path is what the native writer actually uses; fall back
        // to the caller's path and finally to a serial-named scan.
        val identityFile = runCatching { NativeApp.getCurrentSaveStatePath(slot, platform?.name) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let(::File)
        if (identityFile?.exists() == true) return identityFile
        val nativeFile = runCatching { NativeApp.getSaveStatePathForFile(gamePath, slot, platform?.name) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let(::File)
        if (nativeFile?.exists() == true) return nativeFile
        return findSaveStateFileForCurrentGame(slot) ?: nativeFile
    }

    private fun findSaveStateFileForCurrentGame(slot: Int): File? {
        val targetSerial = currentGameSerial.normalizeSaveSerialKey() ?: return null
        val matches = EmulatorStorage.saveStatesDir(getApplication(), preferences.getEmulatorDataPathSync())
            .listFiles()
            .orEmpty()
            .mapNotNull { file ->
                if (!file.isFile) return@mapNotNull null
                val parsed = SAVE_STATE_FILE_REGEX.matchEntire(file.name) ?: return@mapNotNull null
                val fileSlot = parsed.groupValues[2].toIntOrNull() ?: return@mapNotNull null
                if (fileSlot != slot) return@mapNotNull null
                val fileSerial = parsed.groupValues[1].normalizeSaveSerialKey() ?: return@mapNotNull null
                if (fileSerial != targetSerial) return@mapNotNull null
                file
            }
        if (matches.isEmpty()) return null
        return matches.maxByOrNull { it.lastModified() }
    }

    fun quickSave() {
        val slot = _uiState.value.currentSlot
        viewModelScope.launch(Dispatchers.IO) {
            val path = currentGamePath
            val previousModified = path?.let { saveStateLastModified(it, slot) } ?: 0L
            _uiState.update { it.copy(
                isActionInProgress = true,
                actionLabel = "saving"
            ) }
            val scheduled = lifecycleMutex.withLock {
                if (isShuttingDown) {
                    false
                } else {
                    try {
                        EmulatorBridge.saveState(slot)
                    } catch (_: Exception) { false }
                }
            }
            val success = scheduled && path != null && waitForSaveStateUpdate(path, slot, previousModified)
            AppAnalytics.logSaveStateAction(action = "save", automatic = false, success = success)
            _uiState.update { it.copy(
                isActionInProgress = false,
                actionLabel = null,
                toastMessage = if (success) "saved" else "save_failed"
            ) }
            // Refresh even on failure: whatever is on disk is the truth, and a
            // silent failure used to leave the slot looking empty.
            refreshSaveStateMetadata()
            delay(2000.milliseconds)
            _uiState.update { it.copy(toastMessage = null) }
        }
    }

    /** The game runs as soon as a state is loaded, so the menu must not stay open over it. */
    private suspend fun showLoadedGame() = withContext(Dispatchers.Main.immediate) {
        if (_uiState.value.showMenu) closeMenu()
    }

    fun quickLoad() {
        val slot = _uiState.value.currentSlot
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(
                isActionInProgress = true,
                actionLabel = "loading"
            ) }
            val success = lifecycleMutex.withLock {
                if (isShuttingDown) {
                    false
                } else {
                    try {
                        EmulatorBridge.loadState(slot)
                    } catch (_: Exception) { false }
                }
            }
            AppAnalytics.logSaveStateAction(action = "load", automatic = false, success = success)
            if (success) showLoadedGame()
            _uiState.update { it.copy(
                isActionInProgress = false,
                actionLabel = null,
                toastMessage = if (success) "loaded" else null
            ) }
            delay(2000.milliseconds)
            _uiState.update { it.copy(toastMessage = null) }
        }
    }

    fun loadAutoSave() {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(
                isActionInProgress = true,
                actionLabel = "loading"
            ) }
            val success = lifecycleMutex.withLock {
                if (isShuttingDown) {
                    false
                } else {
                    try {
                        EmulatorBridge.loadState(AUTO_SAVE_SLOT)
                    } catch (_: Exception) { false }
                }
            }
            AppAnalytics.logSaveStateAction(action = "load", automatic = true, success = success)
            if (success) showLoadedGame()
            _uiState.update { it.copy(
                isActionInProgress = false,
                actionLabel = null,
                toastMessage = if (success) "loaded" else null
            ) }
            delay(2000.milliseconds)
            _uiState.update { it.copy(toastMessage = null) }
        }
    }

    private suspend fun tryAutoLoadOnStart(): Boolean {
        val path = currentGamePath ?: return false
        if (!_uiState.value.autoLoadOnStart || saveStateLastModified(path, AUTO_SAVE_SLOT) <= 0L) {
            return false
        }
        _uiState.update { it.copy(
            isActionInProgress = true,
            actionLabel = "loading",
            statusMessage = "status_loading_state"
        ) }
        val success = lifecycleMutex.withLock {
            if (isShuttingDown || !_uiState.value.isRunning) {
                false
            } else {
                try {
                    EmulatorBridge.loadState(AUTO_SAVE_SLOT)
                } catch (_: Exception) {
                    false
                }
            }
        }
        AppAnalytics.logSaveStateAction(action = "load", automatic = true, success = success)
        _uiState.update { it.copy(
            isActionInProgress = false,
            actionLabel = null,
            statusMessage = if (success) "status_running" else null,
            toastMessage = if (success) "loaded" else "load_failed"
        ) }
        refreshSaveStateMetadata()
        delay(2000.milliseconds)
        if (_uiState.value.statusMessage == "status_running") {
            _uiState.update { it.copy(statusMessage = null) }
        }
        if (_uiState.value.toastMessage == "loaded" || _uiState.value.toastMessage == "load_failed") {
            _uiState.update { it.copy(toastMessage = null) }
        }
        return success
    }

    fun stopEmulation(onExit: (() -> Unit)? = null) {
        cancelPendingStart = true
        pausedForBackground = false
        viewModelScope.launch(Dispatchers.IO) {
            if (_uiState.value.shouldAutoSaveOnExit(currentGamePath, EmulatorBridge.runtimeFailure.value)) {
                saveAutoSaveSlot(
                    allowWhileMenu = true,
                    allowPaused = true,
                    showActionProgress = true
                )
            }
            cachePendingPlayTime()
            performShutdown()
            syncCachedPlayTimeInBackground()
            if (onExit != null) {
                withContext(Dispatchers.Main) {
                    onExit.invoke()
                }
            }
        }
    }

    fun onHostBackgrounded() {
        hostForeground = false
        // Process death in the background must not lose the minute since the last heartbeat.
        playTimeSessionTracker.flush(_activePlayTimeMs.value)
        com.sbro.emucoreh.core.CoreRuntime.setHostForeground(false)
        viewModelScope.launch(Dispatchers.IO) {
            val paused = lifecycleMutex.withLock {
                val state = _uiState.value
                if (hostForeground || !state.isRunning || state.isStarting || state.isPaused || state.showMenu || isShuttingDown) {
                    return@withLock false
                }
                try {
                    EmulatorBridge.pause()
                    pausedForBackground = true
                    _uiState.update { it.copy(isPaused = true) }
                    DiscordIntegration.setPaused(true)
                    updateCrashContext(launchState = "paused")
                } catch (_: Exception) { }
                true
            }
            // Outside the lock: this may wait for the network, and the return to the game would wait with it.
            if (paused) syncPendingPlayTime(forceCloud = false)
        }
    }

    fun onHostForegrounded() {
        hostForeground = true
        com.sbro.emucoreh.core.CoreRuntime.setHostForeground(true)
        viewModelScope.launch(Dispatchers.IO) {
            lifecycleMutex.withLock {
                val state = _uiState.value
                if (!hostForeground || !pausedForBackground ||
                    !state.isRunning ||
                    state.isStarting ||
                    !state.isPaused ||
                    state.showMenu ||
                    isShuttingDown
                ) {
                    return@withLock
                }
                try {
                    EmulatorBridge.resume()
                    pausedForBackground = false
                    _uiState.update { it.copy(isPaused = false) }
                    DiscordIntegration.setPaused(false)
                    updateCrashContext(launchState = "running")
                } catch (_: Exception) { }
            }
        }
    }

    private suspend fun performShutdown() {
        lifecycleMutex.withLock {
            if (!_uiState.value.isRunning && !_uiState.value.isStarting &&
                !EmulatorBridge.isVmActive() && EmulatorBridge.runtimeFailure.value == null) return
            if (isShuttingDown) return
            val analyticsState = _uiState.value
            val completedRunningSession = analyticsState.isRunning
            isShuttingDown = true
            pausedForBackground = false
            playTimeSessionPending = false
            val completedPlayTimeMs = _activePlayTimeMs.value
            playTimeSessionTracker.finish(completedPlayTimeMs)
            try {
                try {
                    EmulatorBridge.resetKeyStatus()
                } catch (_: Exception) { }
                try {
                    GamepadManager.clearPerGameOverrides()
                    GamepadManager.setPlatform(com.sbro.emucoreh.core.EmulationPlatform.DREAMCAST)
                } catch (_: Exception) { }
                try {
                    _keyboardMouseOverride.value = null
                    KeyboardMouseManager.setPerGameOverride(null)
                } catch (_: Exception) { }
                try {
                    if (_uiState.value.isHangTraceActive) {
                        EmulatorBridge.stopHangTrace()
                    }
                } catch (_: Exception) { }
                try {
                    EmulatorBridge.shutdown()
                    var waitTime = 0
                    while (EmulatorBridge.isVmActive() && waitTime < 2000) {
                        delay(50.milliseconds)
                        waitTime += 50
                    }
                    DocumentPathResolver.releasePreparedLaunchHandles()
                } catch (_: Exception) { }
                _uiState.update { it.copy(
                    isRunning = false,
                    isStarting = false,
                    launchFailed = false,
                    isPaused = false,
                    showMenu = false,
                    isActionInProgress = false,
                    actionLabel = null,
                    isJitProfilerActive = false,
                    isHangTraceActive = false,
                    statusMessage = null
                ) }
                _performance.value = EmulationPerformance()
                syncNativePerformanceOverlayState(_uiState.value)
                clearCrashContext()
                RetroAchievementsRepository.get(getApplication()).onGameStopped()
                if (completedRunningSession) {
                    AppAnalytics.logEmulationEnded(
                        activePlayTimeMs = completedPlayTimeMs,
                        renderer = analyticsState.renderer
                    )
                }
            } finally {
                isShuttingDown = false
            }
        }
    }

    private fun updateCrashContext(
        launchState: String? = null,
        launchPath: String? = null
    ) {
        val state = _uiState.value
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextString("emu_launch_state", launchState ?: when {
            state.isStarting -> "starting"
            state.isPaused -> "paused"
            state.isRunning -> "running"
            else -> "idle"
        })
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextString("emu_game_title", currentGameTitle)
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextString("emu_game_serial", currentGameSerial)
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextString("emu_game_source", currentGameSource)
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextString("emu_game_path_hint", launchPath?.let { File(it).name }.orEmpty())
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextInt("emu_renderer", state.renderer)
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextString("emu_renderer_name", when (state.renderer) {
            12 -> "OpenGL"
            13 -> "Software"
            14 -> "Vulkan"
            else -> "Unknown(${state.renderer})"
        })
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextString("emu_upscale", state.upscale.toString())
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextInt("emu_aspect_ratio", state.aspectRatio)
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextInt("emu_local_multiplayer_mode", state.localMultiplayerMode)
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextInt("emu_crop_left", state.displayCrop.left)
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextInt("emu_crop_top", state.displayCrop.top)
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextInt("emu_crop_right", state.displayCrop.right)
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextInt("emu_crop_bottom", state.displayCrop.bottom)
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextBool("emu_frame_limit_enabled", state.frameLimitEnabled)
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextInt("emu_target_fps", state.targetFps)
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextString("emu_device_model", Build.MODEL.orEmpty())
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextString("emu_soc_model", if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else "")
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextBool("emu_running", state.isRunning)
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextBool("emu_paused", state.isPaused)
    }

    private fun clearCrashContext() {
        DiscordIntegration.clearGame()
        currentGameTitle = ""
        currentGamePath = null
        currentTouchControlsLayoutProfile = null
        currentCustomTouchControlsProfile = null
        // The game's interface overrides end with it: fall back to the app-wide values.
        setInterfaceSettingsProfile(null)
        currentGameSerial = ""
        currentGameCoverArtPath = null
        currentGameCrc = ""
        currentGameIsArcade = false
        _uiState.value = applyInterfaceSettings(
            _uiState.value.copy(
                currentGameTitle = "",
                currentGameSubtitle = "",
                currentGameCoverPath = null,
                gameSettingsProfileActive = false
            )
        )
        currentGameSource = ""
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextString("emu_launch_state", "idle")
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextString("emu_game_title", "")
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextString("emu_game_serial", "")
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextString("emu_game_source", "")
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextString("emu_game_path_hint", "")
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextBool("emu_running", false)
        if (com.sbro.emucoreh.BuildConfig.DEBUG) NativeApp.setCrashContextBool("emu_paused", false)
    }

    fun onPadInput(padIndex: Int, keyCode: Int, range: Int = 0, pressed: Boolean) {
        try {
            EmulatorBridge.setPadButton(padIndex, keyCode, range, pressed)
        } catch (_: Exception) { }
    }

    override fun onCleared() {
        playTimeSessionTracker.finish(_activePlayTimeMs.value)
        DiscordIntegration.clearGame()
        com.sbro.emucoreh.data.InputRemapRepository.deactivate()
        NativeApp.setFastForwardLatched(false)
        androidGamePerformance.update(AndroidGamePhase.Idle)
        NativeApp.setPerformanceMetricsEnabled(visible = false, detailed = false)
        if (_uiState.value.isRunning) {
            EmulatorBridge.resetKeyStatus()
            val _ = runCatching {
                kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                    EmulatorBridge.shutdown()
                }
            }
        }
    }
}

private fun String?.extractCrc(): String? {
    val raw = this?.trim().orEmpty()
    if (raw.isBlank()) return null
    val parenthesized = raw.substringAfter('(', "").substringBefore(')').trim()
    if (parenthesized.matches(Regex("[0-9A-Fa-f]{8}"))) return parenthesized.uppercase()
    return Regex("([0-9A-Fa-f]{8})(?!.*[0-9A-Fa-f]{8})")
        .find(raw)
        ?.groupValues
        ?.getOrNull(1)
        ?.uppercase()
}

private fun String?.extractSerialAndCrcKey(): String? {
    val raw = this?.trim().orEmpty()
    if (raw.isBlank()) return null
    val crc = raw.extractCrc()
    val serial = raw.substringBefore('(')
        .replace(Regex("_[0-9A-Fa-f]{8}$"), "")
        .trim()
    return if (serial.isNotBlank() && !crc.isNullOrBlank()) "${serial}_$crc" else null
}

private fun String?.normalizeSaveSerialKey(): String? {
    if (this.isNullOrBlank()) return null
    val cleanSerial = trim().uppercase(Locale.ROOT)
    val splitRegex = Regex("([A-Z]{4})[^A-Z0-9]*([0-9]{3})[^A-Z0-9]*([0-9]{2})")
    val compactRegex = Regex("([A-Z]{4})[^A-Z0-9]*([0-9]{5})")
    splitRegex.find(cleanSerial)?.let { match ->
        return "${match.groupValues[1]}-${match.groupValues[2]}${match.groupValues[3]}"
    }
    compactRegex.find(cleanSerial)?.let { match ->
        return "${match.groupValues[1]}-${match.groupValues[2]}"
    }
    return cleanSerial.replace(Regex("[^A-Z0-9_-]"), "").takeIf { it.isNotBlank() }
}

internal fun EmulationUiState.withTouchControlsLayout(profile: TouchControlsLayoutProfile): EmulationUiState {
    return copy(
        dpadOffset = profile.dpadOffset,
        lstickOffset = profile.lstickOffset,
        rstickOffset = profile.rstickOffset,
        actionOffset = profile.actionOffset,
        lbtnOffset = profile.lbtnOffset,
        rbtnOffset = profile.rbtnOffset,
        centerOffset = profile.centerOffset,
        stickScale = profile.stickScale,
        controlLayouts = profile.controlLayouts
    )
}

// Applies a per-game touch profile before the first frame so the global layout is
// never shown while the game is still starting.
internal fun EmulationUiState.withTouchControlsProfile(
    layout: TouchControlsLayoutProfile?,
    customControls: CustomTouchControlLibrary?
): EmulationUiState {
    val withLayout = layout?.let { withTouchControlsLayout(it) } ?: this
    return customControls?.let { withLayout.copy(customTouchControls = it) } ?: withLayout
}
