package com.sbro.emucoreh.core

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.input.InputManager
import android.os.Build
import android.os.CombinedVibration
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import com.sbro.emucoreh.data.AppPreferences
import com.sbro.emucoreh.data.GamepadBindingRules
import com.sbro.emucoreh.data.PadKeys
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

object GamepadManager {
    data class MappableButtonAction(
        val id: String,
        val padKey: Int?,
        val defaultKeyCodes: List<Int>
    )

    data class GamepadShortcutAction(
        val padIndex: Int,
        val actionId: String
    )

    data class ConnectedGamepad(
        val padIndex: Int,
        val deviceId: Int,
        val name: String
    )

    data class AvailableGamepad(
        val key: String,
        val deviceId: Int,
        val name: String,
        val isExternal: Boolean,
        val padIndex: Int? = null
    )

    private data class BindingCaptureState(
        val padIndex: Int,
        val onCaptured: (Int) -> Unit,
        /** A pressed key without a name that may only repeat a trigger; its release or the trigger decides. */
        var unnamedKey: Int? = null
    )

    private data class AnalogState(
        var prevLeftX: Float = 0f,
        var prevLeftY: Float = 0f,
        var prevRightX: Float = 0f,
        var prevRightY: Float = 0f,
        var prevLT: Float = 0f,
        var prevRT: Float = 0f,
        var prevLTPadKey: Int? = PadKey.L2,
        var prevRTPadKey: Int? = PadKey.R2,
        var prevRightStickYFromTriggers: Float = 0f,
        var prevHatX: Float = 0f,
        var prevHatY: Float = 0f,
        val leftPull: TriggerPull = TriggerPull(),
        val rightPull: TriggerPull = TriggerPull(),
        /** D-pad directions the axes hold on the emulated pad. */
        val heldDirections: MutableSet<Int> = mutableSetOf(),
        /** Keys an axis has pressed through [dispatchSyntheticKey] and still has to release. */
        val pressedKeys: MutableSet<Int> = mutableSetOf(),
        /** The lowest value seen of each generic axis bound as a button: where it rests. */
        val axisBaselines: MutableMap<Int, Float> = mutableMapOf()
    )

    /** What never changes while a device stays connected. Asking Android again costs a call to another process. */
    private class DeviceProfile(val isController: Boolean, val layout: GamepadLayout?)

    private data class RightStickTriggerReset(
        val padIndex: Int,
        val releaseRightStickY: Boolean,
        val releaseL2PadKey: Int?,
        val releaseR2PadKey: Int?
    )

    private data class RumbleState(
        var lastAmplitude: Int = 0,
        var lastUpdateElapsedMs: Long = 0L
    )

    private data class FallbackRumbleState(
        val amplitude: Int,
        val durationMs: Long,
        val expiresAtElapsedMs: Long
    )

    private data class ResolvedVibrationTarget(
        val target: VibrationTarget,
        val isSystemFallback: Boolean
    )

    private sealed class VibrationTarget {
        data class Single(val vibrator: Vibrator) : VibrationTarget()
        data class Managed(val manager: VibratorManager) : VibrationTarget()
    }

    private const val TAG = "GamepadManager"
    private const val MAX_PAD_SLOTS = 2
    private const val RUMBLE_UPDATE_INTERVAL_MS = 40L
    private const val RUMBLE_PULSE_DURATION_MS = 80L
    private const val PHONE_SMALL_MOTOR_WEIGHT = 0.35f
    private const val TEST_RUMBLE_DURATION_MS = 260L
    private const val MISSING_VIBRATOR_LOG_INTERVAL_MS = 1500L
    const val ACTION_QUICK_SAVE = "quick_save"
    const val ACTION_QUICK_LOAD = "quick_load"
    const val ACTION_FAST_FORWARD = "fast_forward"
    /** Hotkey-only actions (Select + partner); never bound as plain buttons. */
    const val ACTION_PAUSE = "pause"
    const val ACTION_OPEN_MENU = "open_menu"
    // Negative codes stand for keys Android has no code for, only the kernel's scan code; codes in
    // [AXIS_CODE_BASE, AXIS_CODE_BASE + 0xFFFF] stand for a generic axis pushed past a threshold.
    private const val SCAN_CODE_BASE = 0x10000
    private const val AXIS_CODE_BASE = 0x20000
    private const val AXIS_BUTTON_PRESS = 0.65f
    private const val AXIS_BUTTON_RELEASE = 0.35f
    private const val AXIS_BUTTON_MIN_DELTA = 0.5f
    private const val AXIS_REST_MAX = 0.35f
    private val BINDABLE_BUTTON_AXES = intArrayOf(
        MotionEvent.AXIS_GENERIC_1, MotionEvent.AXIS_GENERIC_2, MotionEvent.AXIS_GENERIC_3,
        MotionEvent.AXIS_GENERIC_4, MotionEvent.AXIS_GENERIC_5, MotionEvent.AXIS_GENERIC_6,
        MotionEvent.AXIS_GENERIC_7, MotionEvent.AXIS_GENERIC_8, MotionEvent.AXIS_GENERIC_9,
        MotionEvent.AXIS_GENERIC_10, MotionEvent.AXIS_GENERIC_11, MotionEvent.AXIS_GENERIC_12,
        MotionEvent.AXIS_GENERIC_13, MotionEvent.AXIS_GENERIC_14, MotionEvent.AXIS_GENERIC_15,
        MotionEvent.AXIS_GENERIC_16, MotionEvent.AXIS_THROTTLE, MotionEvent.AXIS_RUDDER
    )
    private val RESERVED_SYSTEM_KEY_CODES = setOf(
        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_POWER,
        KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE,
        KeyEvent.KEYCODE_APP_SWITCH, KeyEvent.KEYCODE_ASSIST, KeyEvent.KEYCODE_SLEEP,
        KeyEvent.KEYCODE_WAKEUP
    )
    private val FINGERPRINT_UINPUT_DEVICE_TOKENS = setOf(
        "uinput-fpc",
        "uinput-goodix",
        "uinput-synaptics",
        "uinput-elan",
        "uinput-vfs",
        "uinput-atrus"
    )
    private val GAMEPAD_BUTTON_KEY_CODES = intArrayOf(
        KeyEvent.KEYCODE_BUTTON_A,
        KeyEvent.KEYCODE_BUTTON_B,
        KeyEvent.KEYCODE_BUTTON_X,
        KeyEvent.KEYCODE_BUTTON_Y,
        KeyEvent.KEYCODE_BUTTON_L1,
        KeyEvent.KEYCODE_BUTTON_R1,
        KeyEvent.KEYCODE_BUTTON_L2,
        KeyEvent.KEYCODE_BUTTON_R2,
        KeyEvent.KEYCODE_BUTTON_THUMBL,
        KeyEvent.KEYCODE_BUTTON_THUMBR,
        KeyEvent.KEYCODE_BUTTON_SELECT,
        KeyEvent.KEYCODE_BUTTON_START,
        KeyEvent.KEYCODE_BUTTON_1,
        KeyEvent.KEYCODE_BUTTON_2,
        KeyEvent.KEYCODE_BUTTON_3,
        KeyEvent.KEYCODE_BUTTON_4,
        KeyEvent.KEYCODE_BUTTON_5,
        KeyEvent.KEYCODE_BUTTON_6,
        KeyEvent.KEYCODE_BUTTON_7,
        KeyEvent.KEYCODE_BUTTON_8,
        KeyEvent.KEYCODE_BUTTON_9,
        KeyEvent.KEYCODE_BUTTON_10,
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT
    )
    private val JOYSTICK_AXIS_CODES = intArrayOf(
        MotionEvent.AXIS_X,
        MotionEvent.AXIS_Y,
        MotionEvent.AXIS_Z,
        MotionEvent.AXIS_RX,
        MotionEvent.AXIS_RY,
        MotionEvent.AXIS_RZ,
        MotionEvent.AXIS_LTRIGGER,
        MotionEvent.AXIS_RTRIGGER,
        MotionEvent.AXIS_BRAKE,
        MotionEvent.AXIS_GAS,
        MotionEvent.AXIS_HAT_X,
        MotionEvent.AXIS_HAT_Y
    )
    private val ANALOG_STICK_DIRECTION_KEYS = setOf(
        PadKey.LeftStickUp,
        PadKey.LeftStickRight,
        PadKey.LeftStickDown,
        PadKey.LeftStickLeft,
        PadKey.RightStickUp,
        PadKey.RightStickRight,
        PadKey.RightStickDown,
        PadKey.RightStickLeft
    )

    @Volatile
    private var emulationInputEnabled = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    @Volatile
    private var initialized = false
    @Volatile
    private var bindingCaptureState: BindingCaptureState? = null
    @Volatile
    private var vibrationEnabled = true
    @Volatile
    private var vibrationStrength = AppPreferences.DEFAULT_PAD_VIBRATION_STRENGTH / 100f
    @Volatile
    private var vibrationFallbackEnabled = true
    @Volatile
    private var buttonHapticsEnabled = false
    @Volatile
    private var buttonHapticsStrength = AppPreferences.DEFAULT_TOUCH_HAPTICS_STRENGTH
    @Volatile
    private var buttonHapticsPreset = AppPreferences.DEFAULT_TOUCH_HAPTICS_PRESET
    @Volatile
    private var customBindingsByPad: Map<Int, Map<String, Int>> = emptyMap()
    @Volatile
    private var customShortcutBindingsByPadAndKeyCode: Map<Int, Map<Int, String>> = emptyMap()
    // Dreamcast and arcade mappings are stored separately (like Flycast's own
    // per-system mapping files). [customBindingsByPad] is whichever profile is
    // active, optionally replaced by a per-game override.
    @Volatile
    private var consoleBindingsByPad: Map<Int, Map<String, Int>> = emptyMap()
    @Volatile
    private var arcadeBindingsByPad: Map<Int, Map<String, Int>> = emptyMap()
    @Volatile
    private var analogDeadzone = AppPreferences.DEFAULT_GAMEPAD_STICK_DEADZONE / 100f
    @Volatile
    private var leftStickSensitivity = AppPreferences.DEFAULT_GAMEPAD_STICK_SENSITIVITY / 100f
    @Volatile
    private var rightStickSensitivity = AppPreferences.DEFAULT_GAMEPAD_STICK_SENSITIVITY / 100f
    @Volatile
    private var leftNegativeDeadzone = AppPreferences.DEFAULT_GAMEPAD_STICK_NEGATIVE_DEADZONE / 100f
    @Volatile
    private var rightNegativeDeadzone = AppPreferences.DEFAULT_GAMEPAD_STICK_NEGATIVE_DEADZONE / 100f
    @Volatile
    private var leftAntiDeadzone = AppPreferences.DEFAULT_GAMEPAD_STICK_ANTI_DEADZONE / 100f
    @Volatile
    private var rightAntiDeadzone = AppPreferences.DEFAULT_GAMEPAD_STICK_ANTI_DEADZONE / 100f
    @Volatile
    private var leftStickCurve = AppPreferences.DEFAULT_GAMEPAD_STICK_CURVE / 100f
    @Volatile
    private var rightStickCurve = AppPreferences.DEFAULT_GAMEPAD_STICK_CURVE / 100f
    @Volatile
    private var invertLeftStick = false
    @Volatile
    private var invertRightStick = false
    @Volatile
    private var invertLeftStickHorizontal = false
    @Volatile
    private var invertRightStickHorizontal = false
    @Volatile
    private var rightStickUpToR2 = false
    @Volatile
    private var rightStickDownToL2 = false
    @Volatile
    private var singleGamepadReplacesTouch = true
    @Volatile
    private var preferExternalGamepadAsPlayerOne = AppPreferences.DEFAULT_PREFER_EXTERNAL_GAMEPAD_PLAYER_ONE
    @Volatile
    private var deviceAssignmentKeysByPad: Map<Int, String> = emptyMap()
    @Volatile
    private var ignoredDeviceKeys: Set<String> = emptySet()

    @Volatile
    private var perGameBindingsActive = false
    @Volatile
    private var perGameBindingsOverride: Map<Int, Map<String, Int>>? = null
    @Volatile
    private var savedGlobalAnalogDeadzone: Float = analogDeadzone
    @Volatile
    private var savedGlobalLeftStickSensitivity: Float = leftStickSensitivity
    @Volatile
    private var savedGlobalRightStickSensitivity: Float = rightStickSensitivity
    @Volatile
    private var savedGlobalLeftNegativeDeadzone: Float = leftNegativeDeadzone
    @Volatile
    private var savedGlobalRightNegativeDeadzone: Float = rightNegativeDeadzone
    @Volatile
    private var savedGlobalLeftAntiDeadzone: Float = leftAntiDeadzone
    @Volatile
    private var savedGlobalRightAntiDeadzone: Float = rightAntiDeadzone
    @Volatile
    private var savedGlobalLeftStickCurve: Float = leftStickCurve
    @Volatile
    private var savedGlobalRightStickCurve: Float = rightStickCurve

    private val connectionLock = Any()
    private var appContext: Context? = null
    private val deviceToPadIndex = linkedMapOf<Int, Int>()
    private val deviceProfiles = ConcurrentHashMap<Int, DeviceProfile>()
    /** Devices the last [refreshConnectedGamepads] saw, with or without a pad slot. */
    @Volatile
    private var knownDeviceIds: Set<Int> = emptySet()
    private val analogStatesByDeviceId = mutableMapOf<Int, AnalogState>()
    private val rumbleStatesByPad = mutableMapOf<Int, RumbleState>()
    private val fallbackRumbleStatesByPad = mutableMapOf<Int, FallbackRumbleState>()
    private var lastMissingVibratorLogElapsedMs = 0L

    @Suppress("ConstPropertyName")
    private object PadKey {
        const val Up = 19
        const val Right = 22
        const val Down = 20
        const val Left = 21
        const val Triangle = 100
        const val Circle = 97
        const val Cross = 96
        const val Square = 99
        const val Select = 109
        const val Start = 108
        const val L1 = 102
        const val L2 = 104
        const val R1 = 103
        const val R2 = 105
        const val L3 = 106
        const val R3 = 107
        const val LeftStickUp = 110
        const val LeftStickRight = 111
        const val LeftStickDown = 112
        const val LeftStickLeft = 113
        const val RightStickUp = 120
        const val RightStickRight = 121
        const val RightStickDown = 122
        const val RightStickLeft = 123
        const val Pressure = 124
        const val AnalogToggle = 125
        const val FastForward = 126
        const val GunTrigger = 135
        const val GunPedal = 136
        const val GunReload = 137
        const val GunRecalibrate = 138
        const val ArcadeCoin = 139
        const val ArcadeTest = 140
        const val ArcadeService = 141
    }

    // D-pad direction bits tracked while the D-pad aims the light gun.
    private const val DPAD_DIRECTION_UP = 1
    private const val DPAD_DIRECTION_DOWN = 2
    private const val DPAD_DIRECTION_LEFT = 4
    private const val DPAD_DIRECTION_RIGHT = 8

    private val mappableActions = listOf(
        MappableButtonAction("cross", PadKey.Cross, listOf(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_1)),
        MappableButtonAction("circle", PadKey.Circle, listOf(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_2)),
        MappableButtonAction("square", PadKey.Square, listOf(KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_3)),
        MappableButtonAction("triangle", PadKey.Triangle, listOf(KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_4)),
        MappableButtonAction("l1", PadKey.L1, listOf(KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_5)),
        MappableButtonAction("r1", PadKey.R1, listOf(KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_6)),
        MappableButtonAction("l2", PadKey.L2, listOf(KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_7)),
        MappableButtonAction("r2", PadKey.R2, listOf(KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_8)),
        MappableButtonAction("l3", PadKey.L3, listOf(KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_11)),
        MappableButtonAction("r3", PadKey.R3, listOf(KeyEvent.KEYCODE_BUTTON_THUMBR, KeyEvent.KEYCODE_BUTTON_12)),
        MappableButtonAction("select", PadKey.Select, listOf(KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BUTTON_9)),
        // Named cabinet actions have independent state from ordinary controller buttons.
        MappableButtonAction("coin", PadKey.ArcadeCoin, listOf(KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BUTTON_9)),
        MappableButtonAction("test", PadKey.ArcadeTest, listOf(KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_11)),
        MappableButtonAction("service", PadKey.ArcadeService, listOf(KeyEvent.KEYCODE_BUTTON_THUMBR, KeyEvent.KEYCODE_BUTTON_12)),
        MappableButtonAction("gun_trigger", PadKey.GunTrigger, emptyList()),
        MappableButtonAction("gun_pedal", PadKey.GunPedal, emptyList()),
        MappableButtonAction("gun_reload", PadKey.GunReload, emptyList()),
        MappableButtonAction("gun_recalibrate", PadKey.GunRecalibrate, emptyList()),
        MappableButtonAction("start", PadKey.Start, listOf(KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_10)),
        MappableButtonAction("left_input_toggle", PadKey.AnalogToggle, emptyList()),
        MappableButtonAction("walk", PadKeys.WALK, emptyList()),
        MappableButtonAction(ACTION_QUICK_SAVE, null, emptyList()),
        MappableButtonAction(ACTION_QUICK_LOAD, null, emptyList()),
        MappableButtonAction(ACTION_FAST_FORWARD, PadKey.FastForward, emptyList()),
        MappableButtonAction("dpad_up", PadKey.Up, listOf(KeyEvent.KEYCODE_DPAD_UP)),
        MappableButtonAction("dpad_down", PadKey.Down, listOf(KeyEvent.KEYCODE_DPAD_DOWN)),
        MappableButtonAction("dpad_left", PadKey.Left, listOf(KeyEvent.KEYCODE_DPAD_LEFT)),
        MappableButtonAction("dpad_right", PadKey.Right, listOf(KeyEvent.KEYCODE_DPAD_RIGHT)),
        MappableButtonAction("left_stick_up", PadKey.LeftStickUp, emptyList()),
        MappableButtonAction("left_stick_down", PadKey.LeftStickDown, emptyList()),
        MappableButtonAction("left_stick_left", PadKey.LeftStickLeft, emptyList()),
        MappableButtonAction("left_stick_right", PadKey.LeftStickRight, emptyList()),
        MappableButtonAction("right_stick_up", PadKey.RightStickUp, emptyList()),
        MappableButtonAction("right_stick_down", PadKey.RightStickDown, emptyList()),
        MappableButtonAction("right_stick_left", PadKey.RightStickLeft, emptyList()),
        MappableButtonAction("right_stick_right", PadKey.RightStickRight, emptyList())
    )
    private val actionsById = mappableActions.associateBy { it.id }
    private val shortcutActionIds = setOf(ACTION_QUICK_SAVE, ACTION_QUICK_LOAD)
    private val TRIGGER_ONLY_ACTION_IDS = setOf("l2", "r2", "l3", "r3")
    /** Pad keys that take one press, not a position: an axis bound to one of them has to act as a key. */
    private val PRESS_ONLY_KEYS = setOf(
        PadKey.Start, PadKey.FastForward, PadKey.AnalogToggle, PadKey.GunRecalibrate,
        PadKey.ArcadeCoin, PadKey.ArcadeTest, PadKey.ArcadeService
    )
    /** The codes Android gives the d-pad keys; the pad keys of the directions are the same numbers. */
    private val DPAD_KEYS = intArrayOf(PadKey.Left, PadKey.Right, PadKey.Up, PadKey.Down)
    private val gunActionIds = setOf("gun_trigger", "gun_pedal", "gun_reload", "gun_recalibrate")
    @Volatile private var arcadeModeActive = false
    @Volatile private var lightGunPorts: Set<Int> = emptySet()
    @Volatile private var lightGunAimSource = 0
    /**
     * Signed stick vectors, already adjusted for deadzone, sensitivity and inversion. Read once a frame while
     * a light gun is aimed; not a flow, because it changes with every move of the stick.
     */
    @Volatile
    var lightGunStickByPad: Map<Int, Pair<Float, Float>> = emptyMap()
        private set(value) {
            field = value
            _lightGunStickMoved.value = value.values.any { it.first != 0f || it.second != 0f }
        }
    private val _lightGunStickMoved = MutableStateFlow(false)

    /** True while a stick or D-pad pushes a light gun's aim in some direction. */
    val lightGunStickMoved: StateFlow<Boolean> = _lightGunStickMoved.asStateFlow()

    // Currently held D-pad directions per pad, so the D-pad can aim the light
    // gun on controllers without analog sticks.
    private val dpadDirectionsByPad = java.util.concurrent.ConcurrentHashMap<Int, Int>()

    fun setArcadeModeActive(active: Boolean) {
        if (arcadeModeActive == active) return
        arcadeModeActive = active
        refreshActiveBindings()
        resetModeInputState((0 until MAX_PAD_SLOTS).toSet())
    }

    @Volatile private var activePlatform = EmulationPlatform.DREAMCAST

    fun setPlatform(platform: EmulationPlatform) {
        if (activePlatform == platform) return
        activePlatform = platform
        if (platform.usesPlatformTouchLayouts) {
            lightGunPorts = emptySet()
            lightGunAimSource = 0
        }
        perGameBindingsOverride = null
        refreshActiveBindings()
        resetModeInputState((0 until MAX_PAD_SLOTS).toSet())
    }

    fun refreshSegaProfile(platform: EmulationPlatform) {
        if (activePlatform == platform) refreshActiveBindings()
    }

    private fun activeProfileBindings(): Map<Int, Map<String, Int>> =
        if (activePlatform.usesPlatformTouchLayouts) appContext?.let { SegaControlProfiles.load(it, activePlatform) }.orEmpty()
        else if (arcadeModeActive) arcadeBindingsByPad else consoleBindingsByPad

    /** Generic axes bound as buttons, see [axisButtonCode]. */
    @Volatile
    private var boundAxisCodesByPad: Map<Int, List<Int>> = emptyMap()

    /** Recomputes [customBindingsByPad] after a profile or override change. */
    private fun refreshActiveBindings() {
        val desired = if (perGameBindingsActive) {
            GamepadBindingRules.merge(activeProfileBindings(), perGameBindingsOverride.orEmpty())
        } else {
            activeProfileBindings()
        }
        val previousBindingsByPad = customBindingsByPad
        customBindingsByPad = desired
        boundAxisCodesByPad = desired.mapValues { (_, bindings) -> bindings.values.filter(::isAxisButtonCode).distinct() }
            .filterValues { it.isNotEmpty() }
        customShortcutBindingsByPadAndKeyCode = desired.mapValues { (_, bindings) ->
            bindings.entries.mapNotNull { (actionId, keyCode) ->
                actionId.takeIf { it in shortcutActionIds }?.let { keyCode to it }
            }.toMap()
        }
        resetChangedBindingStates(previousBindingsByPad, desired)
    }

    fun setLightGunModeActive(active: Boolean, aimSource: Int = 0) {
        setLightGunPorts(if (active) (0 until MAX_PAD_SLOTS).toSet() else emptySet(), aimSource)
    }

    fun setLightGunPorts(activePadIndices: Set<Int>, aimSource: Int = 0) {
        val ports = if (activePlatform.isSega || activePlatform.isSaturn) emptySet() else
            activePadIndices.filterTo(mutableSetOf()) { it in 0 until MAX_PAD_SLOTS }
        val source = aimSource.coerceIn(0, AppPreferences.LIGHT_GUN_AIM_MAX)
        if (lightGunPorts == ports && lightGunAimSource == source) return
        val changedPorts = lightGunPorts + ports
        lightGunPorts = ports
        lightGunAimSource = source
        resetModeInputState(changedPorts)
    }

    private fun resetModeInputState(padIndices: Set<Int>) {
        forgetAxisState(padIndices)
        padIndices.forEach(dpadDirectionsByPad::remove)
        lightGunStickByPad = lightGunStickByPad.filterKeys { it !in padIndices }
        if (emulationInputEnabled) padIndices.forEach(EmulatorBridge::resetPadState)
    }
    private val _gamepadShortcutActions = MutableSharedFlow<GamepadShortcutAction>(extraBufferCapacity = 8)
    val gamepadShortcutActions: SharedFlow<GamepadShortcutAction> = _gamepadShortcutActions
    private val _connectedGamepadCountState = MutableStateFlow(0)
    val connectedGamepadCountState: StateFlow<Int> = _connectedGamepadCountState
    private val _availableGamepadsState = MutableStateFlow<List<AvailableGamepad>>(emptyList())
    val availableGamepadsState: StateFlow<List<AvailableGamepad>> = _availableGamepadsState
    private val _gamepadDeviceAssignmentsState = MutableStateFlow<Map<Int, String>>(emptyMap())
    val gamepadDeviceAssignmentsState: StateFlow<Map<Int, String>> = _gamepadDeviceAssignmentsState
    private val _ignoredGamepadDevicesState = MutableStateFlow<Set<String>>(emptySet())
    val ignoredGamepadDevicesState: StateFlow<Set<String>> = _ignoredGamepadDevicesState
    private var connectedGamepadSnapshot: List<ConnectedGamepad> = emptyList()

    fun ensureInitialized(context: Context) {
        if (initialized) return
        initialized = true
        appContext = context.applicationContext
        val preferences = AppPreferences(context.applicationContext)
        scope.launch {
            preferences.gamepadBindingsByPad.collectLatest { bindingsByPad ->
                consoleBindingsByPad = bindingsByPad
                if (!arcadeModeActive) refreshActiveBindings()
            }
        }
        scope.launch {
            preferences.gamepadArcadeBindingsByPad.collectLatest { bindingsByPad ->
                arcadeBindingsByPad = bindingsByPad
                if (arcadeModeActive) refreshActiveBindings()
            }
        }
        scope.launch {
            preferences.padVibration.collectLatest { enabled ->
                vibrationEnabled = enabled
                if (!enabled) {
                    stopAllGamepadVibrations()
                }
            }
        }
        scope.launch {
            preferences.padVibrationStrength.collectLatest { value ->
                vibrationStrength = value.coerceIn(0, 150) / 100f
            }
        }
        scope.launch {
            preferences.padVibrationFallback.collectLatest { enabled ->
                vibrationFallbackEnabled = enabled
                if (!enabled) {
                    stopAllGamepadVibrations()
                }
            }
        }
        scope.launch {
            preferences.gamepadDeviceAssignments.collectLatest { assignments ->
                deviceAssignmentKeysByPad = assignments
                _gamepadDeviceAssignmentsState.value = assignments
                refreshConnectedGamepads()
            }
        }
        scope.launch {
            preferences.ignoredGamepadDevices.collectLatest { ignored ->
                ignoredDeviceKeys = ignored
                _ignoredGamepadDevicesState.value = ignored
                refreshConnectedGamepads()
            }
        }
        scope.launch {
            preferences.holdStartFastForward.collectLatest { enabled -> NativeApp.holdStartFastForward = enabled }
        }
        // Runtime-only gamepad controls are pushed by EmulationViewModel so per-game
        // profiles are not overwritten by unrelated global DataStore updates.
        scope.launch {
            preferences.touchHapticsStrength.collectLatest { value ->
                buttonHapticsStrength = value.coerceIn(10, 100)
            }
        }
        scope.launch {
            preferences.gamepadStickDeadzone.collectLatest { value ->
                analogDeadzone = (value.coerceIn(0, 35) / 100f)
            }
        }
        scope.launch {
            preferences.gamepadLeftStickSensitivity.collectLatest { value ->
                leftStickSensitivity = value.coerceIn(50, 200) / 100f
            }
        }
        scope.launch {
            preferences.gamepadRightStickSensitivity.collectLatest { value ->
                rightStickSensitivity = value.coerceIn(50, 200) / 100f
            }
        }
        scope.launch {
            preferences.gamepadLeftStickNegativeDeadzone.collectLatest { value ->
                val normalized = value.coerceIn(0, 30) / 100f
                if (perGameBindingsActive) savedGlobalLeftNegativeDeadzone = normalized else leftNegativeDeadzone = normalized
            }
        }
        scope.launch {
            preferences.gamepadRightStickNegativeDeadzone.collectLatest { value ->
                val normalized = value.coerceIn(0, 30) / 100f
                if (perGameBindingsActive) savedGlobalRightNegativeDeadzone = normalized else rightNegativeDeadzone = normalized
            }
        }
        scope.launch {
            preferences.gamepadLeftStickAntiDeadzone.collectLatest { value ->
                val normalized = value.coerceIn(0, 50) / 100f
                if (perGameBindingsActive) savedGlobalLeftAntiDeadzone = normalized else leftAntiDeadzone = normalized
            }
        }
        scope.launch {
            preferences.gamepadRightStickAntiDeadzone.collectLatest { value ->
                val normalized = value.coerceIn(0, 50) / 100f
                if (perGameBindingsActive) savedGlobalRightAntiDeadzone = normalized else rightAntiDeadzone = normalized
            }
        }
        scope.launch {
            preferences.gamepadLeftStickCurve.collectLatest { value ->
                val normalized = value.coerceIn(50, 200) / 100f
                if (perGameBindingsActive) savedGlobalLeftStickCurve = normalized else leftStickCurve = normalized
            }
        }
        scope.launch {
            preferences.gamepadRightStickCurve.collectLatest { value ->
                val normalized = value.coerceIn(50, 200) / 100f
                if (perGameBindingsActive) savedGlobalRightStickCurve = normalized else rightStickCurve = normalized
            }
        }
        scope.launch {
            preferences.invertLeftStick.collectLatest { enabled ->
                invertLeftStick = enabled
            }
        }
        scope.launch {
            preferences.invertRightStick.collectLatest { enabled ->
                invertRightStick = enabled
            }
        }
        scope.launch {
            preferences.invertLeftStickHorizontal.collectLatest { enabled ->
                invertLeftStickHorizontal = enabled
            }
        }
        scope.launch {
            preferences.invertRightStickHorizontal.collectLatest { enabled ->
                invertRightStickHorizontal = enabled
            }
        }
        scope.launch {
            preferences.enableAutoGamepad.collectLatest { enabled ->
                singleGamepadReplacesTouch = enabled
                refreshConnectedGamepads()
            }
        }
        scope.launch {
            preferences.preferExternalGamepadPlayerOne.collectLatest { enabled ->
                preferExternalGamepadAsPlayerOne = enabled
                refreshConnectedGamepads()
            }
        }
        (context.applicationContext.getSystemService(Context.INPUT_SERVICE) as InputManager)
            .registerInputDeviceListener(deviceListener, Handler(Looper.getMainLooper()))
        refreshConnectedGamepads()
    }

    fun mappableButtonActions(
        includeTriggerActions: Boolean = false
    ): List<MappableButtonAction> =
        if (includeTriggerActions) {
            mappableActions
        } else {
            mappableActions.filterNot { it.id in TRIGGER_ONLY_ACTION_IDS }
        }

    /** True when the key is bound to some action for the pad that owns the event's device. */
    fun isKeyBound(event: KeyEvent): Boolean {
        val padIndex = resolvePadIndexForDevice(event.deviceId) ?: return false
        val code = physicalKeyCode(event.keyCode, event.scanCode)
        return customBindingsByPad[normalizePadIndex(padIndex)]?.containsValue(code) == true
    }

    /** The key's Android code, or one made of its scan code when Android has none for it. */
    internal fun physicalKeyCode(keyCode: Int, scanCode: Int): Int =
        if (keyCode == KeyEvent.KEYCODE_UNKNOWN && scanCode > 0) -(SCAN_CODE_BASE or (scanCode and 0xFFFF)) else keyCode

    /** True for a code [physicalKeyCode] made of a scan code. */
    internal fun isScanButtonCode(code: Int): Boolean = code <= -SCAN_CODE_BASE

    internal fun axisButtonCode(axis: Int): Int = AXIS_CODE_BASE or axis

    internal fun isAxisButtonCode(code: Int): Boolean = code >= AXIS_CODE_BASE && code < AXIS_CODE_BASE + 0x10000

    internal fun isReservedSystemKey(keyCode: Int): Boolean = keyCode in RESERVED_SYSTEM_KEY_CODES

    /**
     * True if [event] comes from a second device of a connected controller: paddles, M1/M2 and Share often
     * arrive on one Android takes for a keyboard. They can be bound, and do only what they are bound to.
     */
    fun isExtraControllerKey(event: KeyEvent): Boolean {
        val device = event.device ?: return false
        val code = physicalKeyCode(event.keyCode, event.scanCode)
        if (code == KeyEvent.KEYCODE_UNKNOWN || isReservedSystemKey(code)) return false
        if (code > 0 && !KeyEvent.isGamepadButton(code)) return false
        return !device.isVirtual && !isFingerprintUinputDevice(device) && !isGameController(device) &&
            resolveSiblingPadIndex(device) != null
    }

    /**
     * The button that does [actionId], or null if none does. A binding holds the code the pad sends;
     * it is shown as what is printed on the button of the pad that is connected now.
     */
    fun bindingLabel(padIndex: Int, actionId: String, customBindings: Map<String, Int>): String? {
        val sent = customBindings[actionId]
            ?: return actionsById[actionId]?.defaultKeyCodes?.firstOrNull()?.let(::keyCodeLabel)
        val deviceId = connectedGamepads().firstOrNull { it.padIndex == normalizePadIndex(padIndex) }?.deviceId
        return keyCodeLabel(if (deviceId == null) sent else standardKeyCode(deviceId, sent))
    }

    internal fun keyCodeLabel(keyCode: Int): String {
        return when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_1 -> "A"
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_2 -> "B"
            KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_3 -> "X"
            KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_4 -> "Y"
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_5 -> "L1"
            KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_6 -> "R1"
            KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_7 -> "L2"
            KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_8 -> "R2"
            KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_11 -> "L3"
            KeyEvent.KEYCODE_BUTTON_THUMBR, KeyEvent.KEYCODE_BUTTON_12 -> "R3"
            KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BUTTON_9 -> "Select"
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_10 -> "Start"
            KeyEvent.KEYCODE_DPAD_UP -> "D-Pad Up"
            KeyEvent.KEYCODE_DPAD_DOWN -> "D-Pad Down"
            KeyEvent.KEYCODE_DPAD_LEFT -> "D-Pad Left"
            KeyEvent.KEYCODE_DPAD_RIGHT -> "D-Pad Right"
            KeyEvent.KEYCODE_BUTTON_13 -> "Button 13"
            KeyEvent.KEYCODE_BUTTON_14 -> "Button 14"
            KeyEvent.KEYCODE_BUTTON_15 -> "Button 15"
            KeyEvent.KEYCODE_BUTTON_16 -> "Button 16"
            KeyEvent.KEYCODE_BUTTON_C -> "C"
            KeyEvent.KEYCODE_BUTTON_Z -> "Z"
            KeyEvent.KEYCODE_BUTTON_MODE -> "Mode"
            in Int.MIN_VALUE..-SCAN_CODE_BASE -> "Key #${(-keyCode) and 0xFFFF}"
            in AXIS_CODE_BASE until AXIS_CODE_BASE + 0x10000 ->
                "Axis " + MotionEvent.axisToString(keyCode - AXIS_CODE_BASE).removePrefix("AXIS_").replace('_', ' ')
            else -> KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_").replace('_', ' ')
        }
    }

    fun connectedGamepads(): List<ConnectedGamepad> = synchronized(connectionLock) {
        connectedGamepadSnapshot
    }

    fun connectedControllerName(padIndex: Int): String? {
        val normalizedPadIndex = normalizePadIndex(padIndex)
        return connectedGamepads().firstOrNull { it.padIndex == normalizedPadIndex }?.name
    }

    fun startBindingCapture(onCaptured: (Int) -> Unit) {
        startBindingCapture(0, onCaptured)
    }

    fun startBindingCapture(padIndex: Int, onCaptured: (Int) -> Unit) {
        axisCaptureBaselines.clear()
        bindingCaptureState = BindingCaptureState(normalizePadIndex(padIndex), onCaptured)
    }

    fun cancelBindingCapture() {
        bindingCaptureState = null
    }

    fun handleBindingCapture(event: KeyEvent): Boolean {
        val captureState = bindingCaptureState ?: return false
        val code = physicalKeyCode(event.keyCode, event.scanCode)
        // System keys are never captured; Back falls through, so the dialog closes.
        if (code == KeyEvent.KEYCODE_UNKNOWN || isReservedSystemKey(code)) return false
        if (!isGameController(event.device) && !isExtraControllerKey(event)) return false
        val eventPadIndex = resolvePadIndexForDevice(event.deviceId)
        if (eventPadIndex != captureState.padIndex) {
            // Keep another player's input from leaking into the binding dialog or
            // overwriting the selected player's mapping.
            return true
        }
        if (event.action == KeyEvent.ACTION_UP && code == captureState.unnamedKey) {
            bindingCaptureState = null
            captureState.onCaptured(code)
            return true
        }
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0) return true
        if (isScanButtonCode(code) && hasTriggerAxes(event.device)) {
            // Xbox pads over Bluetooth send such a key with every pull, just before the axis moves.
            captureState.unnamedKey = code
            return true
        }
        captureState.onCaptured(code)
        bindingCaptureState = null
        return true
    }

    fun handleMotionBindingCapture(event: MotionEvent): Boolean {
        val captureState = bindingCaptureState ?: return false
        if (!isGameController(event.device) || event.action != MotionEvent.ACTION_MOVE) {
            return false
        }
        if (resolvePadIndexForDevice(event.deviceId) != captureState.padIndex) return true
        val layout = profileOf(event.device).layout ?: return true
        layout.read(event)
        val pulledLeft = capturedTrigger(layout.leftTrigger, layout.rightTrigger, captureState.unnamedKey != null)
        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val capturedKey = when {
            pulledLeft != null -> layout.triggerKeyCode(pulledLeft)
            hatY < -0.5f -> KeyEvent.KEYCODE_DPAD_UP
            hatY > 0.5f -> KeyEvent.KEYCODE_DPAD_DOWN
            hatX < -0.5f -> KeyEvent.KEYCODE_DPAD_LEFT
            hatX > 0.5f -> KeyEvent.KEYCODE_DPAD_RIGHT
            else -> captureAxisButton(event)
        }
        if (capturedKey != null) {
            bindingCaptureState = null
            captureState.onCaptured(capturedKey)
        }
        return true
    }

    /** True for the left trigger, false for the right one, null if neither is pulled enough to be meant. */
    internal fun capturedTrigger(left: Float, right: Float, unnamedKeyPressed: Boolean): Boolean? {
        val enough = if (unnamedKeyPressed) 0f else 0.65f
        return if (left > enough && left >= right) true else if (right > enough) false else null
    }

    private val axisCaptureBaselines = mutableMapOf<Int, FloatArray>()

    /** Resting values are recorded on the first event per device, so only a real push counts. */
    private fun captureAxisButton(event: MotionEvent): Int? {
        val baseline = axisCaptureBaselines.getOrPut(event.deviceId) {
            FloatArray(BINDABLE_BUTTON_AXES.size) { event.getAxisValue(BINDABLE_BUTTON_AXES[it]) }
        }
        BINDABLE_BUTTON_AXES.forEachIndexed { index, axis ->
            if (axisButtonPressed(baseline[index], event.getAxisValue(axis))) return axisButtonCode(axis)
        }
        return null
    }

    internal fun axisButtonPressed(baseline: Float, value: Float): Boolean =
        baseline <= AXIS_REST_MAX && value > AXIS_BUTTON_PRESS && value - baseline > AXIS_BUTTON_MIN_DELTA

    fun isGameController(device: InputDevice?): Boolean {
        return device != null && profileOf(device).isController
    }

    private fun profileOf(device: InputDevice): DeviceProfile = deviceProfiles[device.id] ?: run {
        val isController = readsAsController(device)
        DeviceProfile(isController, if (isController) GamepadLayout.of(device) else null)
            .also { deviceProfiles[device.id] = it }
    }

    private fun readsAsController(device: InputDevice): Boolean {
        if (device.isVirtual) return false
        if (isFingerprintUinputDevice(device)) return false
        val sources = device.sources
        val hasControllerSource =
            (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        return hasControllerSource && (hasRecognizedGamepadButton(device) || hasRecognizedJoystickAxis(device))
    }

    /** The usual key code for what is printed on the pressed button; see [GamepadLayout.standardKeyCode]. */
    internal fun standardKeyCode(event: KeyEvent): Int = standardKeyCode(event.deviceId, event.keyCode)

    private fun standardKeyCode(deviceId: Int, keyCode: Int): Int =
        deviceProfiles[deviceId]?.layout?.standardKeyCode(keyCode) ?: keyCode

    private val deviceListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = onDeviceChanged(deviceId)
        override fun onInputDeviceRemoved(deviceId: Int) = onDeviceChanged(deviceId)
        override fun onInputDeviceChanged(deviceId: Int) = onDeviceChanged(deviceId)
    }

    private fun onDeviceChanged(deviceId: Int) {
        deviceProfiles.remove(deviceId)
        val _ = refreshConnectedGamepads()
    }

    fun isGamepadConnected(): Boolean = connectedGamepads().isNotEmpty()

    fun resolveTouchPadIndex(): Int? {
        val connectedCount = synchronized(connectionLock) { deviceToPadIndex.size }
        return when {
            connectedCount <= 0 -> 0
            connectedCount == 1 && !singleGamepadReplacesTouch -> 0
            else -> null
        }
    }

    fun setEmulationInputEnabled(enabled: Boolean) {
        emulationInputEnabled = enabled
        if (!enabled) {
            resetAnalogState()
            stopAllGamepadVibrations()
            EmulatorBridge.resetKeyStatus()
        }
        KeyboardMouseManager.setEmulationInputEnabled(enabled)
    }

    /** Allows keyboard/mouse mappings to reuse the existing quick save/load flow. */
    fun triggerShortcutAction(padIndex: Int, actionId: String) {
        if (!emulationInputEnabled) return
        if (actionId != ACTION_QUICK_SAVE && actionId != ACTION_QUICK_LOAD) return
        _gamepadShortcutActions.tryEmit(
            GamepadShortcutAction(normalizePadIndex(padIndex), actionId)
        )
    }

    fun setRightStickTriggerMapping(upToR2: Boolean, downToL2: Boolean) {
        val changed = rightStickUpToR2 != upToR2 || rightStickDownToL2 != downToL2
        rightStickUpToR2 = upToR2
        rightStickDownToL2 = downToL2
        if (changed) {
            resetRightStickTriggerState()
        }
    }

    fun setButtonHapticsEnabled(
        enabled: Boolean,
        strengthPercent: Int = buttonHapticsStrength,
        preset: Int = buttonHapticsPreset
    ) {
        buttonHapticsEnabled = enabled
        buttonHapticsStrength = strengthPercent.coerceIn(10, 100)
        buttonHapticsPreset = preset.coerceIn(
            AppPreferences.TOUCH_HAPTICS_PRESET_SOFT,
            AppPreferences.TOUCH_HAPTICS_PRESET_STRONG
        )
    }

    fun applyPerGameOverrides(
        bindingsByPad: Map<Int, Map<String, Int>>?,
        deadzone: Int?,
        leftSensitivity: Int?,
        rightSensitivity: Int?,
        leftNegativeDeadzone: Int? = null,
        rightNegativeDeadzone: Int? = null,
        leftAntiDeadzone: Int? = null,
        rightAntiDeadzone: Int? = null,
        leftStickCurve: Int? = null,
        rightStickCurve: Int? = null
    ) {
        if (!perGameBindingsActive) {
            savedGlobalAnalogDeadzone = analogDeadzone
            savedGlobalLeftStickSensitivity = leftStickSensitivity
            savedGlobalRightStickSensitivity = rightStickSensitivity
            savedGlobalLeftNegativeDeadzone = this.leftNegativeDeadzone
            savedGlobalRightNegativeDeadzone = this.rightNegativeDeadzone
            savedGlobalLeftAntiDeadzone = this.leftAntiDeadzone
            savedGlobalRightAntiDeadzone = this.rightAntiDeadzone
            savedGlobalLeftStickCurve = this.leftStickCurve
            savedGlobalRightStickCurve = this.rightStickCurve
            perGameBindingsActive = true
        }
        // Only the game's own buttons; the rest stay as set for the console.
        if (bindingsByPad != null) perGameBindingsOverride = bindingsByPad
        refreshActiveBindings()
        if (deadzone != null) {
            analogDeadzone = deadzone.coerceIn(0, 35) / 100f
        }
        if (leftSensitivity != null) {
            leftStickSensitivity = leftSensitivity.coerceIn(50, 200) / 100f
        }
        if (rightSensitivity != null) {
            rightStickSensitivity = rightSensitivity.coerceIn(50, 200) / 100f
        }
        if (leftNegativeDeadzone != null) this.leftNegativeDeadzone = leftNegativeDeadzone.coerceIn(0, 30) / 100f
        if (rightNegativeDeadzone != null) this.rightNegativeDeadzone = rightNegativeDeadzone.coerceIn(0, 30) / 100f
        if (leftAntiDeadzone != null) this.leftAntiDeadzone = leftAntiDeadzone.coerceIn(0, 50) / 100f
        if (rightAntiDeadzone != null) this.rightAntiDeadzone = rightAntiDeadzone.coerceIn(0, 50) / 100f
        if (leftStickCurve != null) this.leftStickCurve = leftStickCurve.coerceIn(50, 200) / 100f
        if (rightStickCurve != null) this.rightStickCurve = rightStickCurve.coerceIn(50, 200) / 100f
    }

    fun clearPerGameOverrides() {
        if (!perGameBindingsActive) return
        perGameBindingsActive = false
        perGameBindingsOverride = null
        refreshActiveBindings()
        analogDeadzone = savedGlobalAnalogDeadzone
        leftStickSensitivity = savedGlobalLeftStickSensitivity
        rightStickSensitivity = savedGlobalRightStickSensitivity
        leftNegativeDeadzone = savedGlobalLeftNegativeDeadzone
        rightNegativeDeadzone = savedGlobalRightNegativeDeadzone
        leftAntiDeadzone = savedGlobalLeftAntiDeadzone
        rightAntiDeadzone = savedGlobalRightAntiDeadzone
        leftStickCurve = savedGlobalLeftStickCurve
        rightStickCurve = savedGlobalRightStickCurve
    }

    fun isEmulationInputEnabled(): Boolean = emulationInputEnabled

    fun handleKeyEvent(event: KeyEvent): Boolean {
        if (!emulationInputEnabled) return false
        val isController = isGameController(event.device)
        if (!isController && !isExtraControllerKey(event)) return false

        val code = physicalKeyCode(event.keyCode, event.scanCode)
        val padIndex = resolvePadIndexForDevice(event.deviceId) ?: return false
        if (!isController && customBindingsByPad[padIndex]?.containsValue(code) != true) return false
        val physicalKey = event.deviceId to code
        if (event.action == KeyEvent.ACTION_UP) {
            // The partner of a fired Select hotkey never reached the game; swallow its release too.
            val firedAction = synchronized(connectionLock) { hotkeyHeldKeys.remove(physicalKey) }
            if (firedAction != null) {
                if (firedAction == ACTION_FAST_FORWARD) EmulatorBridge.setPadButton(padIndex, PadKey.FastForward, 0, false)
                return true
            }
        }
        val standardCode = standardKeyCode(event.deviceId, code)
        if (hotkeysEnabled) {
            val hotkeyPadKey = hotkeyPadKeyFor(padIndex, code, standardCode)
            if (hotkeyPadKey == PadKey.Select) {
                synchronized(connectionLock) {
                    if (event.action == KeyEvent.ACTION_DOWN) selectHeldKeys.add(physicalKey) else selectHeldKeys.remove(physicalKey)
                }
            } else if (event.action == KeyEvent.ACTION_DOWN && hotkeyPadKey != null &&
                tryFireHotkey(padIndex, hotkeyPadKey, physicalKey, event)
            ) {
                return true
            }
        }
        val selectedActionId = resolveMappedActionIdForKeyCode(
            code, customBindingsByPad[padIndex].orEmpty(), padIndex, standardCode
        )
        mapKeyCodeToShortcutActionId(padIndex, code)
            ?.takeUnless { selectedActionId != null && GamepadBindingRules.isArcadeAction(selectedActionId) }
            ?.let { actionId ->
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                playGamepadButtonHaptic()
                _gamepadShortcutActions.tryEmit(GamepadShortcutAction(padIndex, actionId))
            }
            return true
        }
        val rawPadKey = selectedActionId?.let { actionsById[it]?.padKey } ?: return false
        if (isPressedByAxis(event.deviceId, code, standardCode, padIndex, selectedActionId)) return true
        if (shouldUseAnalogTriggerAxisForRightStickMapping(event.device, rawPadKey)) {
            return true
        }
        val padKey = remapTriggerPadKeyForRightStick(rawPadKey)
        val pressed = event.action == KeyEvent.ACTION_DOWN
        val range = if (pressed && padKey in ANALOG_STICK_DIRECTION_KEYS) 255 else 0

        if (pressed && event.repeatCount == 0) {
            playGamepadButtonHaptic()
        }
        if (!updateDpadLightGunDirection(padIndex, padKey, pressed)) {
            EmulatorBridge.setPadButton(padIndex, padKey, range, pressed)
        }
        return true
    }

    /** True for the left trigger, false for the right one, null if [standardCode] is neither. */
    private fun triggerOf(standardCode: Int): Boolean? = when (standardCode) {
        KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_7 -> true
        KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_8 -> false
        else -> null
    }

    /** True if [keyCode] only repeats a trigger whose axis is known to work, so the axis presses and releases the button. */
    private fun isPressedByAxis(deviceId: Int, keyCode: Int, standardCode: Int, padIndex: Int, actionId: String): Boolean {
        val left = triggerOf(standardCode) ?: return false
        if (deviceProfiles[deviceId]?.layout?.hasMoved(left) != true) return false
        val pull = synchronized(connectionLock) { analogStatesByDeviceId[deviceId] }?.let { if (left) it.leftPull else it.rightPull }
        return !(if (pull?.isPulled == true) pull.actsAsKey else actsAsKey(padIndex, actionId, keyCode, standardCode))
    }

    /** True if the button takes one press, not a position: an axis that stands for it has to act as a key. */
    private fun actsAsKey(padIndex: Int, actionId: String?, keyCode: Int, standardCode: Int): Boolean {
        if (hotkeysEnabled) {
            val hotkeyPadKey = hotkeyPadKeyFor(padIndex, keyCode, standardCode)
            if (hotkeyPadKey == PadKey.Select || firesHotkey(padIndex, hotkeyPadKey)) return true
        }
        if (actionId == null) return false
        return actionsById[actionId]?.padKey.let { it == null || it in PRESS_ONLY_KEYS }
    }

    @Volatile
    private var hotkeysEnabled = false
    @Volatile
    private var hotkeyActionsByPartner: Map<Int, String> = emptyMap()
    /** physical key (device, key code) -> hotkey action it fired, until that key is released. */
    private val hotkeyHeldKeys = mutableMapOf<Pair<Int, Int>, String>()
    /** Physical keys currently holding Select, keyed by (device, key code); the pad index is resolved per device. */
    private val selectHeldKeys = mutableSetOf<Pair<Int, Int>>()

    /** Select + partner hotkeys; [hotkeys] maps action id -> partner pad key. */
    fun setHotkeys(enabled: Boolean, hotkeys: Map<String, Int>) {
        hotkeysEnabled = enabled
        hotkeyActionsByPartner = hotkeys.entries.associate { it.value to it.key }
        if (!enabled) synchronized(connectionLock) { selectHeldKeys.clear() }
    }

    /**
     * The controller button behind [keyCode] for hotkeys. Hotkeys name physical buttons, so a
     * console without that button (Select on the Saturn or the 8-bit pads, R1 on a 3-button pad)
     * still has them: the binding is used when the console has the action, the default otherwise.
     */
    private fun hotkeyPadKeyFor(padIndex: Int, keyCode: Int, standardCode: Int): Int? =
        mapKeyCodeToRawPadKey(padIndex, keyCode, standardCode)?.takeIf { it in PadKeys.BUTTONS }
            ?: mappableActions.firstOrNull { standardCode in it.defaultKeyCodes && it.padKey in PadKeys.BUTTONS }?.padKey

    /** True if [padKey] pressed now, with Select held, is a hotkey. */
    private fun firesHotkey(padIndex: Int, padKey: Int?): Boolean {
        if (!hotkeysEnabled || padKey == null || padKey == PadKey.Select || padKey !in hotkeyActionsByPartner) return false
        return synchronized(connectionLock) { selectHeldKeys.any { (deviceId, _) -> deviceToPadIndex[deviceId] == padIndex } }
    }

    private fun tryFireHotkey(padIndex: Int, padKey: Int, physicalKey: Pair<Int, Int>, event: KeyEvent): Boolean {
        if (!firesHotkey(padIndex, padKey)) return false
        val action = hotkeyActionsByPartner[padKey] ?: return false
        if (event.repeatCount > 0) return true
        // The game saw Select go down; let it go up now so the combo does not also act as Select.
        EmulatorBridge.setPadButton(padIndex, PadKey.Select, 0, false)
        synchronized(connectionLock) { hotkeyHeldKeys[physicalKey] = action }
        playGamepadButtonHaptic()
        if (action == ACTION_FAST_FORWARD) {
            EmulatorBridge.setPadButton(padIndex, PadKey.FastForward, 0, true)
        } else {
            _gamepadShortcutActions.tryEmit(GamepadShortcutAction(padIndex, action))
        }
        return true
    }

    fun handleMotionEvent(event: MotionEvent): Boolean {
        if (!emulationInputEnabled) return false
        if (!isGameController(event.device)) return false
        if (event.action != MotionEvent.ACTION_MOVE) return false

        val layout = profileOf(event.device).layout ?: return false
        val padIndex = resolvePadIndexForDevice(event.deviceId) ?: return false
        layout.read(event)
        val state = synchronized(connectionLock) {
            analogStatesByDeviceId.getOrPut(event.deviceId) { AnalogState() }
        }

        val leftX = processStickAxis(event.getAxisValue(MotionEvent.AXIS_X), leftStickSensitivity,
            leftNegativeDeadzone, leftAntiDeadzone, leftStickCurve)
            .let { if (invertLeftStickHorizontal) -it else it }
        val leftY = processStickAxis(event.getAxisValue(MotionEvent.AXIS_Y), leftStickSensitivity,
            leftNegativeDeadzone, leftAntiDeadzone, leftStickCurve)
            .let { if (invertLeftStick) -it else it }
        val useLeftStickForGun = padIndex in lightGunPorts && lightGunAimSource == 1
        if (!(activePlatform.isSega || activePlatform.isSaturn) && !useLeftStickForGun && (leftX != state.prevLeftX || leftY != state.prevLeftY)) {
            dispatchAnalogStick(
                padIndex = padIndex,
                x = leftX,
                y = leftY,
                upKey = PadKey.LeftStickUp,
                rightKey = PadKey.LeftStickRight,
                downKey = PadKey.LeftStickDown,
                leftKey = PadKey.LeftStickLeft
            )
            state.prevLeftX = leftX
            state.prevLeftY = leftY
        }

        val rightX = processStickAxis(
            layout.rightX,
            rightStickSensitivity, rightNegativeDeadzone, rightAntiDeadzone, rightStickCurve
        ).let { if (invertRightStickHorizontal) -it else it }
        val physicalRightY = processStickAxis(
            layout.rightY,
            rightStickSensitivity, rightNegativeDeadzone, rightAntiDeadzone, rightStickCurve
        )
        val rightY = physicalRightY.let { if (invertRightStick) -it else it }
        val physicalLT = layout.leftTrigger
        val physicalRT = layout.rightTrigger
        // A trigger at rest needs no mapping, and most events only move a stick.
        val mappedLTPadKey = if (physicalLT == 0f && !state.leftPull.isPulled) state.prevLTPadKey else
            mapTriggerAxis(event.deviceId, padIndex, layout, left = true, physicalLT, state)?.let(::remapTriggerPadKeyForRightStick)
        val mappedRTPadKey = if (physicalRT == 0f && !state.rightPull.isPulled) state.prevRTPadKey else
            mapTriggerAxis(event.deviceId, padIndex, layout, left = false, physicalRT, state)?.let(::remapTriggerPadKeyForRightStick)
        val ltControlsRightStick = mappedLTPadKey == PadKey.RightStickDown
        val rtControlsRightStick = mappedRTPadKey == PadKey.RightStickUp
        val rightStickYFromTriggers = (
            (if (ltControlsRightStick) physicalLT else 0f) -
                (if (rtControlsRightStick) physicalRT else 0f)
            ).coerceIn(-1f, 1f)
        val rightStickY = (rightY + rightStickYFromTriggers).coerceIn(-1f, 1f)
        val useRightStickForGun = padIndex in lightGunPorts && lightGunAimSource == 2
        selectLightGunStick(lightGunPorts, padIndex, lightGunAimSource, leftX to leftY, rightX to rightY)?.let { vector ->
            lightGunStickByPad = lightGunStickByPad + (padIndex to vector)
        }
        if (!(activePlatform.isSega || activePlatform.isSaturn) && !useRightStickForGun && (rightX != state.prevRightX || rightStickY != state.prevRightY)) {
            dispatchAnalogStick(
                padIndex = padIndex,
                x = rightX,
                y = rightStickY,
                upKey = PadKey.RightStickUp,
                rightKey = PadKey.RightStickRight,
                downKey = PadKey.RightStickDown,
                leftKey = PadKey.RightStickLeft
            )
            state.prevRightX = rightX
            state.prevRightY = rightStickY
        }

        val lt = if (ltControlsRightStick) 0f else physicalLT
        val rt = if (rtControlsRightStick) 0f else physicalRT
        if (mappedLTPadKey != state.prevLTPadKey) {
            if (state.prevLT != 0f) state.prevLTPadKey?.let { dispatchAnalogButton(padIndex, it, 0f) }
            state.prevLTPadKey = mappedLTPadKey
            state.prevLT = 0f
        }
        if (mappedRTPadKey != state.prevRTPadKey) {
            if (state.prevRT != 0f) state.prevRTPadKey?.let { dispatchAnalogButton(padIndex, it, 0f) }
            state.prevRTPadKey = mappedRTPadKey
            state.prevRT = 0f
        }
        if (lt != state.prevLT) {
            mappedLTPadKey?.let { dispatchAnalogButton(padIndex, it, lt) }
            state.prevLT = lt
        }
        if (rt != state.prevRT) {
            mappedRTPadKey?.let { dispatchAnalogButton(padIndex, it, rt) }
            state.prevRT = rt
        }
        state.prevRightStickYFromTriggers = rightStickYFromTriggers

        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        if (activePlatform.isSega || activePlatform.isSaturn) {
            if (leftX != state.prevLeftX || leftY != state.prevLeftY || hatX != state.prevHatX || hatY != state.prevHatY) {
                dispatchDpadAxes(event.deviceId, padIndex, state, leftX, leftY, hatX, hatY)
            }
            state.prevLeftX = leftX
            state.prevLeftY = leftY
        } else if (hatX != state.prevHatX || hatY != state.prevHatY) {
            dispatchDpadAxes(event.deviceId, padIndex, state, 0f, 0f, hatX, hatY)
        }
        state.prevHatX = hatX
        state.prevHatY = hatY
        dispatchBoundAxisButtons(event, padIndex, state)

        return true
    }

    /**
     * The d-pad of most pads is a pair of axes; a direction bound to something else acts as the key it
     * stands for. Consoles without a stick also take the left one ([stickX], [stickY]) as a d-pad.
     */
    private fun dispatchDpadAxes(
        deviceId: Int, padIndex: Int, state: AnalogState, stickX: Float, stickY: Float, hatX: Float, hatY: Float
    ) {
        for (key in DPAD_KEYS) {
            val hat = pointsTo(key, hatX, hatY)
            if (hat && !pointsTo(key, state.prevHatX, state.prevHatY) && directionActsAsKey(padIndex, key)) {
                dispatchAxisKey(deviceId, key, true, state)
            } else if (!hat) {
                dispatchAxisKey(deviceId, key, false, state)
            }
            val held = (hat && key !in state.pressedKeys) || pointsTo(key, stickX, stickY)
            if (held == key in state.heldDirections) continue
            if (held) state.heldDirections += key else state.heldDirections -= key
            dispatchDpadDirection(padIndex, key, held)
        }
    }

    /** Generic axes bound as buttons work through the key path, see [axisButtonCode]. */
    private fun dispatchBoundAxisButtons(event: MotionEvent, padIndex: Int, state: AnalogState) {
        for (code in boundAxisCodesByPad[padIndex] ?: return) {
            val value = event.getAxisValue(code - AXIS_CODE_BASE)
            val baseline = minOf(value, state.axisBaselines[code] ?: value)
            state.axisBaselines[code] = baseline
            if (code !in state.pressedKeys) {
                if (axisButtonPressed(baseline, value)) dispatchAxisKey(event.deviceId, code, true, state)
            } else if (value < AXIS_BUTTON_RELEASE) {
                dispatchAxisKey(event.deviceId, code, false, state)
            }
        }
    }

    private fun directionActsAsKey(padIndex: Int, key: Int): Boolean {
        if (firesHotkey(padIndex, key)) return true
        val actionId = resolveMappedActionIdForKeyCode(key, customBindingsByPad[padIndex].orEmpty(), padIndex) ?: return false
        return actionsById[actionId]?.padKey != key
    }

    private fun dispatchDpadDirection(padIndex: Int, padKey: Int, pressed: Boolean) {
        if (!updateDpadLightGunDirection(padIndex, padKey, pressed)) {
            EmulatorBridge.setPadButton(padIndex, padKey, 0, pressed)
        }
    }

    /**
     * Tracks a D-pad direction. When the D-pad is the selected light gun aim
     * source for this pad, the direction feeds the aim vector instead of the
     * emulated pad and true is returned so the caller suppresses the dispatch.
     */
    private fun updateDpadLightGunDirection(padIndex: Int, padKey: Int, pressed: Boolean): Boolean {
        if (activePlatform.isSega || activePlatform.isSaturn) return false
        val bit = when (padKey) {
            PadKey.Up -> DPAD_DIRECTION_UP
            PadKey.Down -> DPAD_DIRECTION_DOWN
            PadKey.Left -> DPAD_DIRECTION_LEFT
            PadKey.Right -> DPAD_DIRECTION_RIGHT
            else -> return false
        }
        val previous = dpadDirectionsByPad[padIndex] ?: 0
        val updated = if (pressed) previous or bit else previous and bit.inv()
        if (updated == 0) dpadDirectionsByPad.remove(padIndex) else dpadDirectionsByPad[padIndex] = updated
        val aiming = padIndex in lightGunPorts && lightGunAimSource == AppPreferences.LIGHT_GUN_AIM_DPAD
        if (aiming) {
            val vector = dpadAimVector(
                up = updated and DPAD_DIRECTION_UP != 0,
                down = updated and DPAD_DIRECTION_DOWN != 0,
                left = updated and DPAD_DIRECTION_LEFT != 0,
                right = updated and DPAD_DIRECTION_RIGHT != 0
            )
            lightGunStickByPad = if (vector == null) {
                lightGunStickByPad - padIndex
            } else {
                lightGunStickByPad + (padIndex to vector)
            }
        }
        return aiming
    }

    fun onPadVibration(padIndex: Int, largeMotor: Float, smallMotor: Float) {
        if (!emulationInputEnabled) {
            stopPadVibration(padIndex)
            return
        }
        playPadVibration(
            padIndex = padIndex,
            largeMotor = largeMotor,
            smallMotor = smallMotor,
            strengthOverride = null,
            durationMs = RUMBLE_PULSE_DURATION_MS,
            respectEnabledSetting = true
        )
    }

    fun testPadVibration(
        padIndex: Int = 0,
        strengthPercent: Int? = null,
        durationMs: Long = TEST_RUMBLE_DURATION_MS
    ) {
        playPadVibration(
            padIndex = padIndex,
            largeMotor = 1f,
            smallMotor = 1f,
            strengthOverride = strengthPercent?.coerceIn(0, 150)?.div(100f),
            durationMs = durationMs.coerceIn(40L, 600L),
            respectEnabledSetting = false
        )
    }

    private fun playGamepadButtonHaptic() {
        if (!buttonHapticsEnabled) return
        val now = SystemClock.elapsedRealtime()
        val systemFallbackRumbleActive = synchronized(connectionLock) {
            fallbackRumbleStatesByPad.values.any { it.expiresAtElapsedMs > now }
        }
        if (systemFallbackRumbleActive) return
        val context = appContext ?: return
        AndroidTouchHaptics.playButton(
            context = context,
            strengthPercent = buttonHapticsStrength,
            preset = buttonHapticsPreset,
            phase = AndroidTouchHaptics.ButtonPhase.PRESS
        )
    }

    private fun playPadVibration(
        padIndex: Int,
        largeMotor: Float,
        smallMotor: Float,
        strengthOverride: Float?,
        durationMs: Long,
        respectEnabledSetting: Boolean
    ) {
        val normalizedPadIndex = normalizePadIndex(padIndex)
        if (respectEnabledSetting && !vibrationEnabled) {
            stopPadVibration(normalizedPadIndex)
            return
        }

        val largeIntensity = largeMotor.coerceIn(0f, 1f)
        val smallIntensity = smallMotor.coerceIn(0f, 1f)
        if (largeIntensity <= 0f && smallIntensity <= 0f) {
            stopPadVibration(normalizedPadIndex)
            return
        }

        val connectedGamepad = connectedGamepads().firstOrNull { it.padIndex == normalizedPadIndex }
        val resolvedTarget = resolveVibrationTarget(connectedGamepad, normalizedPadIndex)
        if (resolvedTarget == null) {
            stopPadVibration(normalizedPadIndex)
            logMissingVibrationTarget(normalizedPadIndex)
            return
        }

        val intensity = resolveRumbleIntensity(
            largeMotor = largeIntensity,
            smallMotor = smallIntensity,
            strength = (strengthOverride ?: vibrationStrength).coerceIn(0f, 1.5f),
            systemFallback = resolvedTarget.isSystemFallback
        )
        val amplitude = (intensity * 255f).roundToInt().coerceIn(0, 255)
        if (amplitude <= 0) {
            stopPadVibration(normalizedPadIndex)
            return
        }

        val now = SystemClock.elapsedRealtime()
        val shouldUpdate = synchronized(connectionLock) {
            val state = rumbleStatesByPad.getOrPut(normalizedPadIndex) { RumbleState() }
            if (state.lastAmplitude == amplitude && (now - state.lastUpdateElapsedMs) < RUMBLE_UPDATE_INTERVAL_MS) {
                false
            } else {
                state.lastAmplitude = amplitude
                state.lastUpdateElapsedMs = now
                true
            }
        }
        if (!shouldUpdate) return

        if (resolvedTarget.isSystemFallback) {
            updateFallbackPadVibration(normalizedPadIndex, amplitude, durationMs)
        } else {
            clearFallbackPadVibration(normalizedPadIndex)
            vibrate(resolvedTarget.target, amplitude, durationMs)
        }
    }

    private fun dispatchAnalogStick(
        padIndex: Int,
        x: Float,
        y: Float,
        upKey: Int,
        rightKey: Int,
        downKey: Int,
        leftKey: Int
    ) {
        dispatchAnalogButton(padIndex, upKey, (-y).coerceAtLeast(0f))
        dispatchAnalogButton(padIndex, rightKey, x.coerceAtLeast(0f))
        dispatchAnalogButton(padIndex, downKey, y.coerceAtLeast(0f))
        dispatchAnalogButton(padIndex, leftKey, (-x).coerceAtLeast(0f))
    }

    private fun dispatchAnalogButton(padIndex: Int, key: Int, value: Float) {
        val range = (value.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        EmulatorBridge.setPadButton(padIndex, key, range, range > 0)
    }

    private fun resetChangedBindingStates(
        previousBindingsByPad: Map<Int, Map<String, Int>>,
        bindingsByPad: Map<Int, Map<String, Int>>
    ) {
        if (previousBindingsByPad == bindingsByPad) return
        val changedPadIndices = (previousBindingsByPad.keys + bindingsByPad.keys)
            .filterTo(mutableSetOf()) { padIndex ->
                previousBindingsByPad[padIndex] != bindingsByPad[padIndex]
            }
        if (changedPadIndices.isEmpty()) return
        lightGunStickByPad = lightGunStickByPad.filterKeys { it !in changedPadIndices }

        forgetAxisState(changedPadIndices)
        if (emulationInputEnabled) {
            changedPadIndices.forEach(EmulatorBridge::resetPadState)
        }
    }

    /** Forgets what the axes of these pads hold, releasing the keys they have pressed. */
    private fun forgetAxisState(padIndices: Set<Int>) {
        val pressedKeys = synchronized(connectionLock) {
            deviceToPadIndex.filterValues { it in padIndices }.keys.flatMap { deviceId ->
                analogStatesByDeviceId.remove(deviceId)?.pressedKeys.orEmpty().map { deviceId to it }
            }
        }
        pressedKeys.forEach { (deviceId, keyCode) -> dispatchSyntheticKey(deviceId, keyCode, false) }
    }

    private fun resetRightStickTriggerState() {
        val resets = synchronized(connectionLock) {
            analogStatesByDeviceId.mapNotNull { (deviceId, state) ->
                val padIndex = deviceToPadIndex[deviceId] ?: return@mapNotNull null
                val reset = RightStickTriggerReset(
                    padIndex = padIndex,
                    releaseRightStickY = state.prevRightStickYFromTriggers != 0f,
                    releaseL2PadKey = state.prevLTPadKey.takeIf { state.prevLT != 0f },
                    releaseR2PadKey = state.prevRTPadKey.takeIf { state.prevRT != 0f }
                )
                state.prevRightY = 0f
                state.prevLT = 0f
                state.prevRT = 0f
                state.prevRightStickYFromTriggers = 0f
                reset
            }
        }
        if (!emulationInputEnabled) return

        resets.forEach { reset ->
            if (reset.releaseRightStickY) {
                EmulatorBridge.setPadButton(reset.padIndex, PadKey.RightStickUp, 0, false)
                EmulatorBridge.setPadButton(reset.padIndex, PadKey.RightStickDown, 0, false)
            }
            reset.releaseL2PadKey?.let { padKey ->
                EmulatorBridge.setPadButton(reset.padIndex, padKey, 0, false)
            }
            reset.releaseR2PadKey?.let { padKey ->
                EmulatorBridge.setPadButton(reset.padIndex, padKey, 0, false)
            }
        }
    }

    private fun mapKeyCodeToShortcutActionId(padIndex: Int, keyCode: Int): String? {
        return customShortcutBindingsByPadAndKeyCode[normalizePadIndex(padIndex)]?.get(keyCode)
    }

    private fun shouldUseAnalogTriggerAxisForRightStickMapping(device: InputDevice?, padKey: Int): Boolean {
        if (activePlatform.isModel3) return false
        return when (padKey) {
            PadKey.L2 -> rightStickDownToL2 && hasTriggerAxes(device)
            PadKey.R2 -> rightStickUpToR2 && hasTriggerAxes(device)
            else -> false
        }
    }

    private fun mapKeyCodeToRawPadKey(padIndex: Int, keyCode: Int, standardCode: Int): Int? {
        val normalizedPadIndex = normalizePadIndex(padIndex)
        val actionId = resolveMappedActionIdForKeyCode(
            keyCode = keyCode,
            customBindings = customBindingsByPad[normalizedPadIndex].orEmpty(),
            padIndex = normalizedPadIndex,
            standardKeyCode = standardCode
        ) ?: return null
        return actionsById[actionId]?.padKey
    }

    /** The pad button a trigger pulled to [value] presses that far, or null if it presses none or acts as a key. */
    private fun mapTriggerAxis(
        deviceId: Int, padIndex: Int, layout: GamepadLayout, left: Boolean, value: Float, state: AnalogState
    ): Int? {
        val normalizedPadIndex = normalizePadIndex(padIndex)
        val actionId = resolveMappedActionIdForTriggerAxis(
            triggerActionId = if (left) "l2" else "r2",
            customBindings = customBindingsByPad[normalizedPadIndex].orEmpty(),
            padIndex = normalizedPadIndex,
            standardKeyCode = layout::standardKeyCode
        )
        val keyCode = layout.triggerKeyCode(left)
        val pull = if (left) state.leftPull else state.rightPull
        val changed = pull.update(value) { actsAsKey(normalizedPadIndex, actionId, keyCode, layout.standardKeyCode(keyCode)) }
        // Most pads send a key with the axis; for the others the axis has to press it.
        if (changed && !layout.triggersHaveKeys) dispatchAxisKey(deviceId, keyCode, pull.isDown, state)
        return if (pull.actsAsKey) null else actionId?.let { actionsById[it]?.padKey }
    }

    private fun dispatchAxisKey(deviceId: Int, keyCode: Int, pressed: Boolean, state: AnalogState) {
        if (pressed) state.pressedKeys.add(keyCode) else if (!state.pressedKeys.remove(keyCode)) return
        dispatchSyntheticKey(deviceId, keyCode, pressed)
    }

    private fun dispatchSyntheticKey(deviceId: Int, keyCode: Int, pressed: Boolean) {
        val now = SystemClock.uptimeMillis()
        val action = if (pressed) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP
        val _ = handleKeyEvent(KeyEvent(now, now, action, keyCode, 0, 0, deviceId, 0))
    }

    /** A binding is kept as the [keyCode] the pad sends; the defaults go by [standardKeyCode]. */
    internal fun resolveMappedActionIdForKeyCode(
        keyCode: Int,
        customBindings: Map<String, Int>,
        padIndex: Int = 0,
        standardKeyCode: Int = keyCode
    ): String? {
        customBindings.entries
            .filter { (actionId, mappedKeyCode) -> mappedKeyCode == keyCode && isActionActive(actionId, padIndex) }
            .maxByOrNull { (actionId, _) -> if (GamepadBindingRules.isArcadeAction(actionId)) 1 else 0 }
            ?.let { return it.key }
        val defaults = mappableActions.filter { standardKeyCode in it.defaultKeyCodes && isActionActive(it.id, padIndex) }
        val defaultAction = defaults.firstOrNull { GamepadBindingRules.isArcadeAction(it.id) && it.id !in customBindings }
            ?: defaults.firstOrNull() ?: return null
        return defaultAction.id.takeUnless { it in customBindings }
    }

    internal fun resolveMappedActionIdForTriggerAxis(
        triggerActionId: String,
        customBindings: Map<String, Int>,
        padIndex: Int = 0,
        standardKeyCode: (Int) -> Int = { it }
    ): String? {
        val triggerAction = actionsById[triggerActionId] ?: return null
        customBindings.entries
            .filter { (actionId, keyCode) -> standardKeyCode(keyCode) in triggerAction.defaultKeyCodes && isActionActive(actionId, padIndex) }
            .maxByOrNull { (actionId, _) -> if (GamepadBindingRules.isArcadeAction(actionId)) 1 else 0 }
            ?.let { return it.key }
        return triggerActionId.takeUnless {
            it in customBindings || (activePlatform.usesPlatformTouchLayouts && !isActionActive(it, padIndex))
        }
    }

    private fun isActionActive(actionId: String, padIndex: Int): Boolean = when {
        activePlatform.usesPlatformTouchLayouts -> SegaControlProfiles.supports(activePlatform, actionId)
        actionId in gunActionIds -> padIndex in lightGunPorts
        GamepadBindingRules.isArcadeAction(actionId) -> arcadeModeActive || padIndex in lightGunPorts
        else -> actionId in actionsById
    }

    private fun remapTriggerPadKeyForRightStick(padKey: Int): Int {
        if (activePlatform.isModel3 || activePlatform.isSaturn) return padKey
        return when (padKey) {
            PadKey.L2 -> if (rightStickDownToL2) PadKey.RightStickDown else PadKey.L2
            PadKey.R2 -> if (rightStickUpToR2) PadKey.RightStickUp else PadKey.R2
            else -> padKey
        }
    }

    private fun processStickAxis(
        value: Float,
        sensitivity: Float,
        negativeDeadzone: Float = 0f,
        antiDeadzone: Float = 0f,
        curve: Float = 1f
    ): Float = shapeGamepadStickAxis(value, analogDeadzone, sensitivity, negativeDeadzone, antiDeadzone, curve)

    private fun normalizePadIndex(padIndex: Int): Int = padIndex.coerceIn(0, MAX_PAD_SLOTS - 1)

    private fun isFingerprintUinputDevice(device: InputDevice): Boolean {
        val name = device.name.lowercase(Locale.ROOT)
        return FINGERPRINT_UINPUT_DEVICE_TOKENS.any { token ->
            name == token || name.startsWith("$token ") || name.startsWith("$token-") || name.startsWith("${token}_")
        }
    }

    private fun hasRecognizedGamepadButton(device: InputDevice): Boolean {
        return try {
            device.hasKeys(*GAMEPAD_BUTTON_KEY_CODES).any { it }
        } catch (_: Exception) {
            false
        }
    }

    private fun gamepadDeviceKey(device: InputDevice): String {
        val descriptor = runCatching { device.descriptor }.getOrNull()
        if (!descriptor.isNullOrBlank()) return descriptor
        return "${device.vendorId}:${device.productId}:${device.name}"
    }

    @SuppressLint("NewApi")
    private fun isExternalDevice(device: InputDevice): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && device.isExternal

    private fun hasRecognizedJoystickAxis(device: InputDevice): Boolean {
        return device.motionRanges.any { range ->
            (range.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK &&
                range.axis in JOYSTICK_AXIS_CODES
        }
    }

    private fun hasTriggerAxes(device: InputDevice?): Boolean =
        device != null && profileOf(device).layout?.hasTriggerAxes == true

    private fun resolvePadIndexForDevice(deviceId: Int): Int? {
        // The listener keeps the slots current; an event can only be quicker than its first call.
        if (deviceId !in knownDeviceIds) {
            val _ = refreshConnectedGamepads()
        }
        synchronized(connectionLock) { deviceToPadIndex[deviceId] }?.let { return it }
        return InputDevice.getDevice(deviceId)?.takeUnless(::isGameController)?.let(::resolveSiblingPadIndex)
    }

    /** The slot of the controller that [device], not one itself, belongs to; null if none or more than one fits. */
    private fun resolveSiblingPadIndex(device: InputDevice): Int? {
        val key = gamepadDeviceKey(device)
        val sameKey = mutableSetOf<Int>()
        val sameModel = mutableSetOf<Int>()
        synchronized(connectionLock) { deviceToPadIndex.toMap() }.forEach { (otherId, padIndex) ->
            val other = InputDevice.getDevice(otherId) ?: return@forEach
            if (gamepadDeviceKey(other) == key) sameKey += padIndex
            else if (device.vendorId != 0 && device.vendorId == other.vendorId && device.productId == other.productId) sameModel += padIndex
        }
        return sameKey.ifEmpty { sameModel }.singleOrNull()
    }

    private fun refreshConnectedGamepads(): List<ConnectedGamepad> {
        val releasedAssignments = mutableListOf<Pair<Int, Int>>()
        // Asked before taking the lock: a new device costs calls to another process.
        val liveDeviceIds = InputDevice.getDeviceIds().toSet()
        deviceProfiles.keys.retainAll(liveDeviceIds)
        val connectedDevices = liveDeviceIds.mapNotNull(InputDevice::getDevice).filter(::isGameController)
        val deviceKeysByDeviceId = connectedDevices.associate { it.id to gamepadDeviceKey(it) }
        val externalDeviceIds = connectedDevices
            .filter { isExternalDevice(it) }
            .mapTo(mutableSetOf()) { it.id }
        val connectedSnapshot = synchronized(connectionLock) {
            hotkeyHeldKeys.keys.removeAll { it.first !in liveDeviceIds }
            selectHeldKeys.removeAll { it.first !in liveDeviceIds }
            val previousAssignments = deviceToPadIndex.toMap()
            val updatedAssignments = assignConnectedGamepadSlots(
                previousAssignments = previousAssignments,
                connectedDeviceIds = connectedDevices.map { it.id },
                singleGamepadReplacesTouch = singleGamepadReplacesTouch,
                preferExternalGamepadAsPlayerOne = preferExternalGamepadAsPlayerOne,
                externalDeviceIds = externalDeviceIds,
                deviceKeysByDeviceId = deviceKeysByDeviceId,
                padDeviceKeys = deviceAssignmentKeysByPad,
                ignoredDeviceKeys = ignoredDeviceKeys
            )

            previousAssignments.forEach { (deviceId, padIndex) ->
                if (updatedAssignments[deviceId] != padIndex) {
                    analogStatesByDeviceId.remove(deviceId)
                    rumbleStatesByPad.remove(padIndex)
                    releasedAssignments += (padIndex to deviceId)
                }
            }

            deviceToPadIndex.clear()
            deviceToPadIndex.putAll(updatedAssignments)
            knownDeviceIds = liveDeviceIds

            val snapshot = connectedDevices.mapNotNull { device ->
                val padIndex = deviceToPadIndex[device.id] ?: return@mapNotNull null
                ConnectedGamepad(
                    padIndex = padIndex,
                    deviceId = device.id,
                    name = device.name.ifBlank { "Controller ${padIndex + 1}" }
                )
            }.sortedBy { it.padIndex }
            connectedGamepadSnapshot = snapshot
            _availableGamepadsState.value = connectedDevices.map { device ->
                AvailableGamepad(
                    key = deviceKeysByDeviceId.getValue(device.id),
                    deviceId = device.id,
                    name = device.name.ifBlank { "Controller" },
                    isExternal = isExternalDevice(device),
                    padIndex = deviceToPadIndex[device.id]
                )
            }
            snapshot
        }

        releasedAssignments.forEach { (padIndex, deviceId) ->
            lightGunStickByPad = lightGunStickByPad - padIndex
            stopPhysicalGamepadVibrationForDevice(deviceId)
            clearFallbackPadVibration(padIndex)
            if (emulationInputEnabled) {
                EmulatorBridge.resetPadState(padIndex)
            }
        }

        _connectedGamepadCountState.value = connectedSnapshot.size
        return connectedSnapshot
    }

    private fun resetAnalogState() {
        lightGunStickByPad = emptyMap()
        synchronized(connectionLock) {
            analogStatesByDeviceId.clear()
            rumbleStatesByPad.clear()
            // Whatever is held now goes up unseen, so it must not count as held when the game takes over again.
            hotkeyHeldKeys.clear()
            selectHeldKeys.clear()
        }
    }

    private fun stopAllGamepadVibrations() {
        val deviceIds = connectedGamepads().map { it.deviceId }
        deviceIds.forEach(::stopPhysicalGamepadVibrationForDevice)
        getSystemVibrationTarget()?.cancel()
        synchronized(connectionLock) {
            rumbleStatesByPad.clear()
            fallbackRumbleStatesByPad.clear()
        }
    }

    private fun stopPadVibration(padIndex: Int) {
        val normalizedPadIndex = normalizePadIndex(padIndex)
        val deviceId = synchronized(connectionLock) {
            rumbleStatesByPad.remove(normalizedPadIndex)
            deviceToPadIndex.entries.firstOrNull { it.value == normalizedPadIndex }?.key
        }
        if (deviceId != null) {
            stopPhysicalGamepadVibrationForDevice(deviceId)
        }
        clearFallbackPadVibration(normalizedPadIndex)
    }

    @Suppress("DEPRECATION")
    private fun getGamepadVibrationTarget(deviceId: Int): VibrationTarget? {
        val device = InputDevice.getDevice(deviceId) ?: return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            VibrationTarget.Managed(device.vibratorManager)
        } else {
            VibrationTarget.Single(device.vibrator)
        }
    }

    private fun resolveVibrationTarget(
        connectedGamepad: ConnectedGamepad?,
        padIndex: Int
    ): ResolvedVibrationTarget? {
        val gamepadTarget = connectedGamepad?.let { getGamepadVibrationTarget(it.deviceId) }
        if (gamepadTarget?.hasVibrator() == true) {
            return ResolvedVibrationTarget(gamepadTarget, isSystemFallback = false)
        }
        // Without a physical controller only the touch player's pad may use the phone.
        // Controllers without their own motors share the phone through the mixer below.
        if (!vibrationFallbackEnabled || (connectedGamepad == null && padIndex != 0)) {
            return null
        }
        val systemTarget = getSystemVibrationTarget()?.takeIf { it.hasVibrator() } ?: return null
        return ResolvedVibrationTarget(systemTarget, isSystemFallback = true)
    }

    @Suppress("DEPRECATION")
    private fun getSystemVibrationTarget(): VibrationTarget? {
        val context = appContext ?: return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.let(VibrationTarget::Managed)
        } else {
            (context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.let(VibrationTarget::Single)
        }
    }

    @SuppressLint("NewApi")
    private fun VibrationTarget.hasVibrator(): Boolean {
        return when (this) {
            is VibrationTarget.Single -> vibrator.hasVibrator()
            is VibrationTarget.Managed -> {
                manager.defaultVibrator.hasVibrator() || manager.vibratorIds.isNotEmpty()
            }
        }
    }

    private fun VibrationTarget.cancel() {
        when (this) {
            is VibrationTarget.Single -> vibrator.cancel()
            is VibrationTarget.Managed -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    manager.cancel()
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrate(target: VibrationTarget, amplitude: Int, durationMs: Long) {
        when (target) {
            is VibrationTarget.Single -> {
                val resolvedAmplitude = if (target.vibrator.hasAmplitudeControl()) {
                    amplitude
                } else {
                    VibrationEffect.DEFAULT_AMPLITUDE
                }
                target.vibrator.vibrate(VibrationEffect.createOneShot(durationMs, resolvedAmplitude))
            }
            is VibrationTarget.Managed -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val effect = VibrationEffect.createOneShot(durationMs, amplitude)
                    target.manager.vibrate(CombinedVibration.createParallel(effect))
                }
            }
        }
    }

    private fun updateFallbackPadVibration(padIndex: Int, amplitude: Int, durationMs: Long) {
        val now = SystemClock.elapsedRealtime()
        val mixedState = synchronized(connectionLock) {
            fallbackRumbleStatesByPad.entries.removeAll { it.value.expiresAtElapsedMs <= now }
            fallbackRumbleStatesByPad[padIndex] = FallbackRumbleState(
                amplitude = amplitude,
                durationMs = durationMs,
                expiresAtElapsedMs = now + durationMs
            )
            fallbackRumbleStatesByPad.values.maxByOrNull { it.amplitude }
        } ?: return
        val target = getSystemVibrationTarget()?.takeIf { it.hasVibrator() } ?: return
        vibrate(target, mixedState.amplitude, mixedState.durationMs)
    }

    private fun clearFallbackPadVibration(padIndex: Int) {
        val now = SystemClock.elapsedRealtime()
        val (removed, mixedState) = synchronized(connectionLock) {
            val removed = fallbackRumbleStatesByPad.remove(padIndex) != null
            fallbackRumbleStatesByPad.entries.removeAll { it.value.expiresAtElapsedMs <= now }
            removed to fallbackRumbleStatesByPad.values.maxByOrNull { it.amplitude }
        }
        if (!removed) return
        val target = getSystemVibrationTarget()?.takeIf { it.hasVibrator() } ?: return
        if (mixedState == null) {
            target.cancel()
        } else {
            vibrate(target, mixedState.amplitude, mixedState.durationMs)
        }
    }

    private fun stopPhysicalGamepadVibrationForDevice(deviceId: Int) {
        val target = getGamepadVibrationTarget(deviceId)?.takeIf { it.hasVibrator() } ?: return
        target.cancel()
    }

    private fun logMissingVibrationTarget(padIndex: Int) {
        val now = SystemClock.elapsedRealtime()
        if ((now - lastMissingVibratorLogElapsedMs) < MISSING_VIBRATOR_LOG_INTERVAL_MS) {
            return
        }
        lastMissingVibratorLogElapsedMs = now
        if (com.sbro.emucoreh.BuildConfig.DEBUG) Log.w(TAG, "No vibration target available for pad $padIndex")
    }

    /**
     * A phone has one low-frequency actuator, while a Dreamcast controller has separate large
     * and small motors. Mapping the binary small motor at full strength turns sustained
     * road/engine effects into an unnecessarily harsh continuous buzz. Physical controllers
     * retain the original two-motor intensity; only the phone fallback attenuates the small
     * motor.
     */
    internal fun resolveRumbleIntensity(
        largeMotor: Float,
        smallMotor: Float,
        strength: Float,
        systemFallback: Boolean
    ): Float {
        val large = largeMotor.coerceIn(0f, 1f)
        val small = smallMotor.coerceIn(0f, 1f)
        val mixed = if (systemFallback) {
            maxOf(large, small * PHONE_SMALL_MOTOR_WEIGHT)
        } else {
            maxOf(large, small)
        }
        return (mixed * strength.coerceIn(0f, 1.5f)).coerceIn(0f, 1.5f)
    }

    internal fun assignConnectedGamepadSlots(
        previousAssignments: Map<Int, Int>,
        connectedDeviceIds: List<Int>,
        singleGamepadReplacesTouch: Boolean,
        preferExternalGamepadAsPlayerOne: Boolean = false,
        externalDeviceIds: Set<Int> = emptySet(),
        deviceKeysByDeviceId: Map<Int, String> = emptyMap(),
        padDeviceKeys: Map<Int, String> = emptyMap(),
        ignoredDeviceKeys: Set<String> = emptySet()
    ): LinkedHashMap<Int, Int> {
        val connectedIds = connectedDeviceIds.distinct().filterNot { deviceId ->
            deviceKeysByDeviceId[deviceId]?.let { it in ignoredDeviceKeys } == true
        }
        val connectedIdSet = connectedIds.toSet()
        val stableDeviceIds = buildList {
            addAll(
                previousAssignments.entries
                    .sortedBy { it.value }
                    .map { it.key }
                    .filter { it in connectedIdSet }
            )
            connectedIds.forEach { deviceId ->
                if (deviceId !in previousAssignments) {
                    add(deviceId)
                }
            }
        }
        val orderedDeviceIds = if (preferExternalGamepadAsPlayerOne) {
            stableDeviceIds.filter { it in externalDeviceIds } +
                stableDeviceIds.filterNot { it in externalDeviceIds }
        } else {
            stableDeviceIds
        }
        val assignments = linkedMapOf<Int, Int>()
        val assignedDeviceIds = mutableSetOf<Int>()
        padDeviceKeys.toSortedMap().forEach { (padIndex, deviceKey) ->
            if (padIndex !in 0 until MAX_PAD_SLOTS || deviceKey.isBlank()) return@forEach
            val deviceId = orderedDeviceIds.firstOrNull { candidate ->
                candidate !in assignedDeviceIds && deviceKeysByDeviceId[candidate] == deviceKey
            } ?: return@forEach
            assignments[deviceId] = padIndex
            assignedDeviceIds += deviceId
        }
        val claimedPadIndices = assignments.values.toSet()
        val remainingPadIndices = desiredPadIndices(
            connectedGamepadCount = orderedDeviceIds.size,
            singleGamepadReplacesTouch = singleGamepadReplacesTouch
        ).filterNot { it in claimedPadIndices }
        orderedDeviceIds.asSequence()
            .filterNot { it in assignedDeviceIds }
            .zip(remainingPadIndices.asSequence())
            .forEach { (deviceId, padIndex) -> assignments[deviceId] = padIndex }
        return assignments
    }

    private fun desiredPadIndices(
        connectedGamepadCount: Int,
        singleGamepadReplacesTouch: Boolean = this.singleGamepadReplacesTouch
    ): List<Int> {
        val visibleGamepadCount = connectedGamepadCount.coerceIn(0, MAX_PAD_SLOTS)
        return when {
            visibleGamepadCount <= 0 -> emptyList()
            visibleGamepadCount == 1 && !singleGamepadReplacesTouch -> listOf(1)
            else -> List(visibleGamepadCount) { it }
        }
    }
}
