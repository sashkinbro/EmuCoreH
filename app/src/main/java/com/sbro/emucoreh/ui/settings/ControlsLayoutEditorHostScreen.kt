package com.sbro.emucoreh.ui.settings

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import com.sbro.emucoreh.R
import com.sbro.emucoreh.core.EmulationPlatform
import com.sbro.emucoreh.core.SegaPlatformDetector
import com.sbro.emucoreh.data.SegaTouchLayoutPreferences
import com.sbro.emucoreh.data.SegaTouchLayouts
import com.sbro.emucoreh.core.DocumentPathResolver
import com.sbro.emucoreh.data.AppPreferences
import com.sbro.emucoreh.data.CustomTouchControlLibrary
import com.sbro.emucoreh.data.OverlayControlLayout
import com.sbro.emucoreh.data.PerGameSettingsRepository
import com.sbro.emucoreh.data.SettingsSnapshot
import com.sbro.emucoreh.data.TouchControlsLayoutProfile
import com.sbro.emucoreh.data.saveTouchControlsLayout
import com.sbro.emucoreh.data.toTouchControlsLayoutProfile
import com.sbro.emucoreh.data.withCustomTouchControls
import com.sbro.emucoreh.data.withTouchControlsLayout
import com.sbro.emucoreh.ui.common.LocalControlSkin
import com.sbro.emucoreh.ui.common.rememberAppliedControlSkin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class OverlaySafeInsets(
    val left: Dp,
    val right: Dp,
    val top: Dp,
    val bottom: Dp
)

// Touch controls always avoid the camera cutout; the "Respect camera cutout"
// option only insets the emulated picture, never the controls.
internal fun resolveOverlaySafeInsets(
    cutoutLeft: Dp,
    cutoutRight: Dp,
    cutoutTop: Dp,
    cutoutBottom: Dp,
    navigationLeft: Dp,
    navigationRight: Dp,
    navigationTop: Dp,
    navigationBottom: Dp
): OverlaySafeInsets = OverlaySafeInsets(
    left = maxOf(cutoutLeft, navigationLeft),
    right = maxOf(cutoutRight, navigationRight),
    top = maxOf(cutoutTop, navigationTop),
    bottom = maxOf(cutoutBottom, navigationBottom)
)

@Composable
fun ControlsLayoutEditorHostScreen(
    gamePath: String? = null,
    gameTitle: String? = null,
    gameSerial: String? = null,
    platform: EmulationPlatform = EmulationPlatform.DREAMCAST,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current
    val preferences = remember(context) { AppPreferences(context) }
    val segaPreferences = remember(context) { SegaTouchLayoutPreferences(context) }
    var resolvedPlatform by remember(gamePath, platform) { mutableStateOf(platform) }
    val repository = remember(context) { PerGameSettingsRepository(context) }
    val cutoutPadding = WindowInsets.displayCutout.asPaddingValues()
    val navigationPadding = WindowInsets.navigationBars.asPaddingValues()
    val safeInsets = resolveOverlaySafeInsets(
        cutoutLeft = cutoutPadding.calculateLeftPadding(LayoutDirection.Ltr),
        cutoutRight = cutoutPadding.calculateRightPadding(LayoutDirection.Ltr),
        cutoutTop = cutoutPadding.calculateTopPadding(),
        cutoutBottom = cutoutPadding.calculateBottomPadding(),
        navigationLeft = navigationPadding.calculateLeftPadding(LayoutDirection.Ltr),
        navigationRight = navigationPadding.calculateRightPadding(LayoutDirection.Ltr),
        navigationTop = navigationPadding.calculateTopPadding(),
        navigationBottom = navigationPadding.calculateBottomPadding()
    )
    val scope = rememberCoroutineScope()
    val saveMutex = remember { Mutex() }
    val normalizedGamePath = gamePath?.takeIf { it.isNotBlank() }
    val unknownGameTitle = stringResource(R.string.save_manager_unknown_game)
    val resolvedGameTitle = remember(normalizedGamePath, gameTitle, unknownGameTitle) {
        gameTitle?.takeIf { it.isNotBlank() }
            ?: normalizedGamePath?.let {
                DocumentPathResolver.getDisplayName(context, it).substringBeforeLast('.')
            }
            ?: unknownGameTitle
    }
    var editorState by remember(normalizedGamePath) { mutableStateOf<ControlsEditorState?>(null) }
    var hasGameOverride by remember(normalizedGamePath) { mutableStateOf(false) }
    var persistedCustomControls by remember(normalizedGamePath) {
        mutableStateOf<CustomTouchControlLibrary?>(null)
    }
    var isFinishing by remember { mutableStateOf(false) }
    var isResetting by remember { mutableStateOf(false) }
    val saveFailureMessage = stringResource(R.string.controls_editor_save_failed)

    suspend fun loadState(): Pair<ControlsEditorState, Boolean> {
        resolvedPlatform = if (platform.usesPlatformTouchLayouts || normalizedGamePath == null) platform else withContext(Dispatchers.IO) {
            SegaPlatformDetector.detect(context, normalizedGamePath)
        }
        preferences.migrateOverlayLayoutIfNeeded()
        val globalLayout = preferences.overlayLayoutSnapshot.first()
        val settings = preferences.settingsSnapshot.first()
        val perGame = normalizedGamePath?.let { path ->
            withContext(Dispatchers.IO) { repository.get(path) }
        }
        val segaGlobal = if (resolvedPlatform.usesPlatformTouchLayouts) withContext(Dispatchers.IO) { segaPreferences.load(resolvedPlatform) } else null
        val layout = perGame?.touchControlsLayout ?: segaGlobal?.layout ?: globalLayout.toTouchControlsLayoutProfile()
        val customControls = perGame?.customTouchControls
            ?: segaGlobal?.customControls ?: preferences.customTouchControls.first()
        return layout.toControlsEditorState(
            visualStyle = perGame?.touchControlVisualStyle ?: settings.touchControlVisualStyle,
            pressEffect = perGame?.touchControlPressEffect ?: settings.touchControlPressEffect,
            overlayScale = globalLayout.overlayScale,
            customControls = if (resolvedPlatform.usesPlatformTouchLayouts) SegaTouchLayouts.sanitizeCustomControls(resolvedPlatform, customControls) else customControls
        ).copy(platform = resolvedPlatform) to (perGame?.touchControlsLayout != null || perGame?.customTouchControls != null)
    }

    suspend fun persistState(state: ControlsEditorState) {
        val layout = state.toTouchControlsLayoutProfile()
        val customControls = state.customControls.sanitized()
        if (normalizedGamePath == null && resolvedPlatform.usesPlatformTouchLayouts) {
            withContext(Dispatchers.IO) { segaPreferences.save(resolvedPlatform, layout, customControls) }
            persistedCustomControls = customControls
        } else if (normalizedGamePath == null) {
            preferences.saveTouchControlsLayout(layout)
            if (customControls != persistedCustomControls) {
                preferences.setCustomTouchControls(customControls)
                persistedCustomControls = customControls
            }
        } else {
            withContext(Dispatchers.IO) {
                val existing = repository.get(normalizedGamePath)
                repository.save(
                    existing
                        .withTouchControlsLayout(
                            gameKey = normalizedGamePath,
                            gameTitle = resolvedGameTitle,
                            gameSerial = gameSerial,
                            layout = layout
                        )
                        .withCustomTouchControls(
                            gameKey = normalizedGamePath,
                            gameTitle = resolvedGameTitle,
                            gameSerial = gameSerial,
                            library = customControls
                        )
                )
            }
            persistedCustomControls = customControls
        }
    }

    fun updateState(transform: (ControlsEditorState) -> ControlsEditorState) {
        if (isResetting || isFinishing) return
        val updated = editorState?.let(transform) ?: return
        editorState = updated
        if (normalizedGamePath != null) hasGameOverride = true
        scope.launch {
            val _ = runCatching {
                saveMutex.withLock { persistState(updated) }
            }
        }
    }

    fun currentLayout(
        state: ControlsEditorState,
        controlId: String
    ): OverlayControlLayout {
        val defaults = if (resolvedPlatform.usesPlatformTouchLayouts) SegaTouchLayouts.defaultProfile(resolvedPlatform).controlLayouts else AppPreferences.defaultOverlayControlLayouts(state.stickScale)
        return state.controlLayouts[controlId]
            ?: defaults[controlId]
            ?: OverlayControlLayout(scale = if (controlId.contains("stick")) state.stickScale else 100)
    }

    fun finishEditor() {
        if (isFinishing || isResetting) return
        if (normalizedGamePath != null && !hasGameOverride) {
            onBackClick()
            return
        }
        val current = editorState ?: return
        isFinishing = true
        scope.launch {
            val saved = runCatching {
                saveMutex.withLock { persistState(current) }
            }.isSuccess
            isFinishing = false
            if (saved) {
                onBackClick()
            } else {
                Toast.makeText(context, saveFailureMessage, Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(normalizedGamePath, platform) {
        val loaded = runCatching { loadState() }.getOrElse {
            val settings = runCatching { preferences.settingsSnapshot.first() }
                .getOrDefault(SettingsSnapshot())
            ControlsEditorState(
                platform = resolvedPlatform,
                controlLayouts = if (resolvedPlatform.usesPlatformTouchLayouts) SegaTouchLayouts.defaultProfile(resolvedPlatform).controlLayouts else AppPreferences.defaultOverlayControlLayouts(),
                touchControlVisualStyle = settings.touchControlVisualStyle,
                touchControlPressEffect = settings.touchControlPressEffect
            ) to false
        }
        editorState = loaded.first
        hasGameOverride = loaded.second
        persistedCustomControls = loaded.first.customControls
    }

    val controlSkin = rememberAppliedControlSkin()
    val state = editorState
    if (state == null || !controlSkin.loaded) {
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

    val subtitle = if (normalizedGamePath == null) {
        stringResource(R.string.controls_editor_global_scope)
    } else if (hasGameOverride) {
        stringResource(R.string.controls_editor_game_scope, resolvedGameTitle)
    } else {
        stringResource(R.string.controls_editor_game_inherited, resolvedGameTitle)
    }

    CompositionLocalProvider(LocalControlSkin provides controlSkin.bitmaps) {
    ControlsEditorScreen(
        state = state,
        platform = resolvedPlatform,
        subtitle = subtitle,
        onBackClick = ::finishEditor,
        overlayLeftSafeInset = safeInsets.left,
        overlayRightSafeInset = safeInsets.right,
        overlayTopSafeInset = safeInsets.top,
        overlayBottomSafeInset = safeInsets.bottom,
        onUpdateControlOffset = { controlId, offset ->
            updateState { current ->
                val layouts = current.controlLayouts.toMutableMap()
                layouts[controlId] = currentLayout(current, controlId).copy(offset = offset)
                current.copy(controlLayouts = layouts)
            }
        },
        onUpdateControlOffsets = { offsets ->
            updateState { current ->
                val layouts = current.controlLayouts.toMutableMap()
                offsets.forEach { (controlId, offset) ->
                    layouts[controlId] = currentLayout(current, controlId).copy(offset = offset)
                }
                current.copy(controlLayouts = layouts)
            }
        },
        onUpdateControlScale = { controlId, scale ->
            updateState { current ->
                val layouts = current.controlLayouts.toMutableMap()
                layouts[controlId] = currentLayout(current, controlId).copy(
                    scale = scale.coerceIn(
                        AppPreferences.OVERLAY_CONTROL_SCALE_MIN,
                        AppPreferences.OVERLAY_CONTROL_SCALE_MAX
                    )
                )
                current.copy(controlLayouts = layouts)
            }
        },
        onUpdateControlWidthScale = { controlId, widthScale ->
            updateState { current ->
                val layouts = current.controlLayouts.toMutableMap()
                layouts[controlId] = currentLayout(current, controlId).copy(widthScale = widthScale.coerceIn(100, 240))
                current.copy(controlLayouts = layouts)
            }
        },
        onUpdateControlOpacity = { controlId, opacity ->
            updateState { current ->
                val layouts = current.controlLayouts.toMutableMap()
                layouts[controlId] = currentLayout(current, controlId).copy(
                    opacity = opacity.coerceIn(
                        AppPreferences.OVERLAY_CONTROL_OPACITY_MIN,
                        AppPreferences.OVERLAY_CONTROL_OPACITY_MAX
                    )
                )
                current.copy(controlLayouts = layouts)
            }
        },
        onUpdateControlSecondaryAction = { controlId, secondaryActionId ->
            updateState { current ->
                val layouts = current.controlLayouts.toMutableMap()
                layouts[controlId] = currentLayout(current, controlId).copy(
                    secondaryActionId = secondaryActionId
                )
                current.copy(controlLayouts = layouts)
            }
        },
        onToggleLeftInputMode = {
            updateState { current ->
                val layouts = current.controlLayouts.toMutableMap()
                val leftStick = currentLayout(current, "left_stick")
                val showingStick = leftStick.visible
                layouts["left_stick"] = leftStick.copy(visible = !showingStick)
                listOf("dpad_up", "dpad_down", "dpad_left", "dpad_right").forEach { id ->
                    layouts[id] = currentLayout(current, id).copy(visible = showingStick)
                }
                current.copy(
                    dpadOffset = current.lstickOffset,
                    lstickOffset = current.dpadOffset,
                    controlLayouts = layouts
                )
            }
        },
        onSetControlVisible = { controlId, visible ->
            updateState { current ->
                val layouts = current.controlLayouts.toMutableMap()
                layouts[controlId] = currentLayout(current, controlId).copy(visible = visible)
                current.copy(controlLayouts = layouts)
            }
        },
        onSetStickSurfaceMode = { controlId, enabled ->
            if (controlId == "left_stick" || controlId == "right_stick") {
                updateState { current ->
                    val layouts = current.controlLayouts.toMutableMap()
                    layouts[controlId] = currentLayout(current, controlId).copy(surfaceOnly = enabled)
                    current.copy(controlLayouts = layouts)
                }
            }
        },
        onResetLayout = {
            if (isResetting || isFinishing) return@ControlsEditorScreen
            isResetting = true
            scope.launch {
                val reset = runCatching {
                    saveMutex.withLock {
                        if (normalizedGamePath == null) {
                            if (resolvedPlatform.usesPlatformTouchLayouts) withContext(Dispatchers.IO) { segaPreferences.reset(resolvedPlatform) }
                            else preferences.resetControlsLayout()
                        } else {
                            withContext(Dispatchers.IO) {
                                // Reset to the built-in defaults for this game; dropping the
                                // override would silently inherit the customized global layout.
                                repository.get(normalizedGamePath).withTouchControlsLayout(
                                    gameKey = normalizedGamePath,
                                    gameTitle = resolvedGameTitle,
                                    gameSerial = gameSerial,
                                    layout = SegaTouchLayouts.defaultProfile(resolvedPlatform)
                                ).let { reset ->
                                    if (resolvedPlatform.usesPlatformTouchLayouts) reset.withCustomTouchControls(
                                        normalizedGamePath, resolvedGameTitle, gameSerial, CustomTouchControlLibrary.Empty
                                    ) else reset
                                }.let(repository::save)
                            }
                        }
                        loadState()
                    }
                }.getOrNull()
                if (reset != null) {
                    editorState = reset.first
                    hasGameOverride = reset.second
                    persistedCustomControls = reset.first.customControls
                } else {
                    Toast.makeText(context, saveFailureMessage, Toast.LENGTH_SHORT).show()
                }
                isResetting = false
            }
        },
        onCustomControlsChange = { library ->
            updateState { current -> current.copy(customControls = library) }
        },
        onRestoreLayout = { layouts, library ->
            updateState { current -> current.copy(controlLayouts = layouts, customControls = library.sanitized()) }
        }
    )
    }
}
