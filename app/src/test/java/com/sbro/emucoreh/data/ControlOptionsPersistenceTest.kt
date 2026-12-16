package com.sbro.emucoreh.data

import com.sbro.emucoreh.core.EmulationPlatform
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlOptionsPersistenceTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    @Test fun hotkeysDefaultWhenUnsetAndRoundTrip() {
        assertEquals(AppPreferences.DEFAULT_HOTKEYS, AppPreferences.decodeHotkeys(null))
        val map = mapOf(AppPreferences.HOTKEY_QUICK_SAVE to PadKeys.TRIANGLE, AppPreferences.HOTKEY_PAUSE to PadKeys.START)
        assertEquals(map, AppPreferences.decodeHotkeys(AppPreferences.encodeHotkeys(map)))
        assertEquals("all actions turned off stays empty", emptyMap<String, Int>(), AppPreferences.decodeHotkeys(""))
    }

    @Test fun hotkeysRejectUnknownActionsSelectAndGarbage() {
        val decoded = AppPreferences.decodeHotkeys(
            "quick_save:103,bogus:96,quick_load:${PadKeys.SELECT},pause:abc,open_menu:${PadKeys.LEFT_STICK_UP},fast_forward:105"
        )
        assertEquals(mapOf(AppPreferences.HOTKEY_QUICK_SAVE to 103, AppPreferences.HOTKEY_FAST_FORWARD to 105), decoded)
    }

    @Test fun defaultHotkeysUseDistinctPartners() {
        val partners = AppPreferences.DEFAULT_HOTKEYS.values
        assertEquals(partners.size, partners.toSet().size)
        assertFalse(PadKeys.SELECT in partners)
        assertEquals(AppPreferences.HOTKEY_ACTIONS.toSet(), AppPreferences.DEFAULT_HOTKEYS.keys)
    }

    @Test fun overlayAutoDimIsOnByDefault() {
        assertTrue(AppPreferences.DEFAULT_OVERLAY_AUTO_DIM_SECONDS in 1..AppPreferences.MAX_OVERLAY_AUTO_DIM_SECONDS)
        assertEquals(AppPreferences.DEFAULT_OVERLAY_AUTO_DIM_SECONDS, ControlFeelOverride().autoDimSeconds)
        assertEquals("off stays off", 0, ControlFeelOverride(autoDimSeconds = 0).sanitized().autoDimSeconds)
    }

    @Test fun feelOverrideIsSanitized() {
        val f = ControlFeelOverride(deadzonePercent = 500, response = 9, autoDimSeconds = -3, dimOpacity = 1).sanitized()
        assertEquals(AppPreferences.MAX_TOUCH_STICK_DEADZONE, f.deadzonePercent)
        assertEquals(AppPreferences.TOUCH_STICK_RESPONSE_FAST, f.response)
        assertEquals(0, f.autoDimSeconds)
        assertEquals(AppPreferences.MIN_OVERLAY_DIM_OPACITY, f.dimOpacity)
    }

    @Test fun storeRoundTripsAndKeepsConsolesApart() {
        val store = InputRemapStore(
            platforms = mapOf(
                EmulationPlatform.DREAMCAST.name to InputRemapProfile(swapConfirm = true, turboKeys = setOf(PadKeys.CROSS)),
                EmulationPlatform.GENESIS.name to InputRemapProfile(buttonRemap = mapOf(PadKeys.CROSS to PadKeys.CIRCLE))
            ),
            games = mapOf("/roms/sonic.md" to InputRemapProfile(buttonRemap = mapOf(PadKeys.SQUARE to PadKeys.NONE))),
            feel = mapOf("/roms/crazy-taxi.gdi" to ControlFeelOverride(floatingLeft = true, autoDimSeconds = 5))
        )
        val decoded = json.decodeFromString(InputRemapStore.serializer(), json.encodeToString(InputRemapStore.serializer(), store))
        assertEquals(store, decoded)

        assertTrue(decoded.forPlatform(EmulationPlatform.DREAMCAST).swapConfirm)
        assertFalse("each console has its own profile", decoded.forPlatform(EmulationPlatform.SATURN).swapConfirm)
        assertEquals(mapOf(PadKeys.CROSS to PadKeys.CIRCLE), decoded.forPlatform(EmulationPlatform.GENESIS).buttonRemap)
        assertEquals(mapOf(PadKeys.SQUARE to PadKeys.NONE), decoded.forGame("/roms/sonic.md", EmulationPlatform.GENESIS).buttonRemap)
        assertEquals("a game without its own profile follows its console",
            decoded.forPlatform(EmulationPlatform.DREAMCAST), decoded.forGame("/roms/other.gdi", EmulationPlatform.DREAMCAST))
        assertEquals(decoded.forPlatform(EmulationPlatform.DREAMCAST), decoded.forGame(null, EmulationPlatform.DREAMCAST))
        assertNull(decoded.feel["unknown"])

        val empty = json.decodeFromString(InputRemapStore.serializer(), "{}")
        assertEquals(InputRemapProfile(), empty.forGame("x", EmulationPlatform.MODEL_3))
        assertTrue(empty.feel.isEmpty())
    }
}
