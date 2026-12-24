package com.sbro.emucoreh.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import com.sbro.emucoreh.data.RetroArchShaderPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import androidx.test.platform.app.InstrumentationRegistry
import com.sbro.emucoreh.R
import com.sbro.emucoreh.core.EmulationPlatform
import com.sbro.emucoreh.core.maxInternalResolutionMultiplier
import com.sbro.emucoreh.core.supportsInternalResolution
import com.sbro.emucoreh.data.PerGameSettings
import com.sbro.emucoreh.ui.theme.EmuCoreHTheme
import org.junit.Rule
import org.junit.Test

class SharedGraphicsSettingsInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    /** A row with an explanation has the mark of its help button in the title. */
    private fun row(title: Int) = compose.onNode(
        hasText(InstrumentationRegistry.getInstrumentation().targetContext.getString(title)) or
            hasText(InstrumentationRegistry.getInstrumentation().targetContext.getString(title) + "\u00A0(?)")
    )

    @Test fun model3HidesRendererAndCustomDriverChoicesForLegacyVulkanProfiles() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val platform = mutableStateOf(EmulationPlatform.MODEL_3)
        val legacy = PerGameSettings("qa-model3-renderer", "QA Model 3", renderer = 14)
        compose.setContent {
            EmuCoreHTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameSettingsTabContent(platform.value, legacy, legacy, GameSettingsManagerTab.Core,
                        4, emptyList(), { true }, {}, true, {})
                }
            }
        }
        row(R.string.settings_renderer).assertDoesNotExist()
        row(R.string.settings_gpu_driver_manage).assertDoesNotExist()
        row(R.string.settings_renderer_vulkan).assertDoesNotExist()
        compose.runOnIdle { platform.value = EmulationPlatform.DREAMCAST }
        row(R.string.settings_renderer).assertExists()
        row(R.string.settings_gpu_driver_manage).assertExists()
    }

    @Test fun everyCoreExposesShadersAndOnlySupportedCoresExposeInternalResolution() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val platform = mutableStateOf(EmulationPlatform.DREAMCAST)
        val draft = PerGameSettings("qa-graphics", "QA graphics")
        compose.setContent {
            EmuCoreHTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameSettingsTabContent(platform.value, draft, draft, GameSettingsManagerTab.Core,
                        platform.value.maxInternalResolutionMultiplier, emptyList(), { true }, {}, false, {})
                }
            }
        }
        for (value in EmulationPlatform.entries) {
            compose.runOnIdle { platform.value = value }
            row(R.string.settings_shader_preset)
                .performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(context.getString(R.string.settings_retroarch_shaders)).assertExists()
            val resolution = row(R.string.settings_upscale)
            if (value.supportsInternalResolution) resolution.assertExists() else resolution.assertDoesNotExist()
        }
    }

    @Test fun model3AndDreamcastGoUpToTenTimesTheResolution() {
        val platform = mutableStateOf(EmulationPlatform.MODEL_3)
        val initial = PerGameSettings("qa-resolution", "QA resolution")
        val draft = mutableStateOf(initial)
        compose.setContent {
            EmuCoreHTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameSettingsTabContent(platform.value, draft.value, initial, GameSettingsManagerTab.Core,
                        platform.value.maxInternalResolutionMultiplier, emptyList(), { true }, {}, false,
                        { draft.value = it })
                }
            }
        }
        for (value in listOf(EmulationPlatform.MODEL_3, EmulationPlatform.DREAMCAST)) {
            compose.runOnIdle { platform.value = value; draft.value = initial }
            row(R.string.settings_upscale).performScrollTo()
            // The list only has the choices on the screen, so go to its end first.
            compose.onNode(hasScrollToNodeAction() and hasAnyDescendant(hasText("5x"))).performScrollToNode(hasText("10x"))
            compose.onNodeWithText("11x").assertDoesNotExist()
            compose.onNodeWithText("10x").performClick()
            compose.runOnIdle { assertEquals(10f, draft.value.upscaleMultiplier) }
            android.os.SystemClock.sleep(600)
        }
    }

    @Test fun perGameShaderChoiceSupportsOwnPresetDisabledAndGlobalInheritance() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val initial = PerGameSettings("qa-saturn-shader", "QA Saturn")
        val draft = mutableStateOf(initial)
        val preset = RetroArchShaderPreset("QA/Nearest", "/qa/nearest.slangp")
        compose.setContent {
            EmuCoreHTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GameSettingsTabContent(EmulationPlatform.SATURN, draft.value, initial,
                        GameSettingsManagerTab.Core, 1, listOf(preset), { true }, {}, false,
                        { draft.value = it })
                }
            }
        }
        val global = context.getString(R.string.controls_editor_global_scope)
        compose.onNodeWithText(global, substring = true).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.onNodeWithText("QA").performClick()
        compose.onNodeWithText("Nearest").performClick()
        compose.runOnIdle {
            assertEquals(true, draft.value.shaderChainOverrideEnabled)
            assertEquals(preset.absolutePath, draft.value.shaderChainPreset)
        }
        android.os.SystemClock.sleep(600) // Match the settings card's physical-tap debounce.
        compose.onNodeWithText("Nearest").performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.onNodeWithText(context.getString(R.string.settings_general_tab)).performClick()
        val none = context.getString(R.string.settings_shader_preset_none)
        compose.onNodeWithText(none).performClick()
        compose.runOnIdle {
            assertEquals(false, draft.value.shaderChainOverrideEnabled)
            assertEquals("", draft.value.shaderChainPreset)
        }
        android.os.SystemClock.sleep(600)
        compose.onNodeWithText(none).performScrollTo().performSemanticsAction(SemanticsActions.OnClick) { it() }
        compose.onNodeWithText(context.getString(R.string.settings_general_tab)).performClick()
        compose.onNodeWithText(global, substring = true).performClick()
        compose.runOnIdle { assertNull(draft.value.shaderChainOverrideEnabled) }
    }

}
