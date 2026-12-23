package com.sbro.emucoreh.data

import com.sbro.emucoreh.core.EmulationPlatform
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputRemapBackupTest {
    private val feel = ControlFeelOverride(floatingLeft = true, deadzonePercent = 12, autoDimSeconds = 3)
    private val saturnProfile = InputRemapProfile(swapConfirm = true, turboKeys = setOf(PadKeys.CROSS))

    @Test fun exportImportRoundTripsAndSanitizes() {
        val store = InputRemapStore(
            platforms = mapOf(EmulationPlatform.SATURN.name to saturnProfile),
            feel = mapOf("/roms/daytona.gdi" to feel)
        )
        val exported = InputRemapRepository.encodeBackup(store)
        assertEquals(store, InputRemapRepository.decodeBackup(exported))

        // Out-of-range values and unknown consoles from a hand-edited or foreign backup are
        // clamped or dropped, never trusted.
        val hostile = JSONObject(exported.toString())
        hostile.getJSONObject("feel").getJSONObject("/roms/daytona.gdi").put("deadzonePercent", 9999)
        hostile.getJSONObject("platforms").put("PLAYSTATION", JSONObject().put("swapConfirm", true))
        val decoded = InputRemapRepository.decodeBackup(hostile)
        assertTrue(decoded.feel.getValue("/roms/daytona.gdi").deadzonePercent <= AppPreferences.MAX_TOUCH_STICK_DEADZONE)
        assertEquals(setOf(EmulationPlatform.SATURN.name), decoded.platforms.keys)
    }

    @Test fun backupDropsOptionsTheConsoleDoesNotHave() {
        val raw = InputRemapRepository.encodeBackup(
            InputRemapStore(platforms = mapOf(EmulationPlatform.GENESIS.name to InputRemapProfile(swapSticks = true)))
        )
        // A Mega Drive pad has no sticks: the profile sanitizes to the default and is not kept.
        assertFalse(EmulationPlatform.GENESIS.name in InputRemapRepository.decodeBackup(raw).platforms)
    }

    @Test fun oldBackupsWithoutRemapsDecodeEmpty() {
        assertEquals(InputRemapStore(), InputRemapRepository.decodeBackup(JSONObject()))
    }

    @Test fun newControlOptionsTravelWithCloudProfiles() {
        listOf(
            "touchStickDeadzone", "touchStickSmoothDeadzone", "overlayAutoDimSeconds", "gamepadHotkeys", "gameMenuEdgeHandle",
            "gameMenuHandleStyle", "gameMenuHandleGestures", "quickDockActions"
        ).forEach { assertTrue(it, it in AppPreferences.EMULATOR_CLOUD_KEYS) }
    }
}
