package com.sbro.emucoreh.data

import com.sbro.emucoreh.core.EmulationPlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Remap profiles and saved touch layouts must respect what each Sega console's controller has. */
class PerConsoleControlsTest {
    private val analogOnly = InputRemapProfile(
        swapConfirm = true,
        swapShoulders = true,
        swapSticks = true,
        dpadAsLeftStick = true,
        leftStickAsDpad = true,
        buttonRemap = mapOf(PadKeys.CROSS to PadKeys.LEFT_STICK_UP, PadKeys.CIRCLE to PadKeys.SQUARE),
        turboKeys = setOf(PadKeys.CROSS),
    )

    @Test fun analogConsolesAreDreamcastAndModel3() {
        assertTrue(PadKeys.hasAnalog(EmulationPlatform.DREAMCAST))
        assertTrue(PadKeys.hasAnalog(EmulationPlatform.MODEL_3))
        listOf(EmulationPlatform.GENESIS, EmulationPlatform.MASTER_SYSTEM, EmulationPlatform.GAME_GEAR,
            EmulationPlatform.SG_1000, EmulationPlatform.SEGA_CD, EmulationPlatform.SEGA_32X, EmulationPlatform.SATURN)
            .forEach { assertFalse(it.name, PadKeys.hasAnalog(it)) }
    }

    @Test fun digitalConsolesDropStickOptionsAndStickTargets() {
        val sanitized = analogOnly.sanitizedFor(EmulationPlatform.GENESIS)
        assertTrue("the confirm swap works on every pad", sanitized.swapConfirm)
        assertFalse(sanitized.swapShoulders)
        assertFalse(sanitized.swapSticks)
        assertFalse(sanitized.dpadAsLeftStick)
        assertFalse(sanitized.leftStickAsDpad)
        assertNull("a Mega Drive pad has no stick to remap to", sanitized.buttonRemap[PadKeys.CROSS])
        assertEquals(PadKeys.SQUARE, sanitized.buttonRemap[PadKeys.CIRCLE])
        assertEquals(setOf(PadKeys.CROSS), sanitized.turboKeys)
    }

    @Test fun dreamcastKeepsEverything() {
        val sanitized = analogOnly.sanitizedFor(EmulationPlatform.DREAMCAST)
        assertTrue(sanitized.swapSticks)
        assertEquals(PadKeys.LEFT_STICK_UP, sanitized.buttonRemap[PadKeys.CROSS])
    }

    @Test fun eightBitConsolesOnlyOfferTheirButtons() {
        val sms = PadKeys.buttons(EmulationPlatform.MASTER_SYSTEM)
        assertTrue(PadKeys.CROSS in sms)
        assertTrue(PadKeys.CIRCLE in sms)
        assertFalse(PadKeys.L2 in sms)
        assertFalse(PadKeys.R3 in sms)
        assertTrue(PadKeys.supportedKeys(EmulationPlatform.MASTER_SYSTEM).none { it in PadKeys.STICK_DIRECTIONS })
        assertTrue(PadKeys.supportedKeys(EmulationPlatform.DREAMCAST).containsAll(PadKeys.LEFT_STICK))
    }

    @Test fun actionIdsMatchTheControllerLabels() {
        assertEquals("cross", PadKeys.actionId(PadKeys.CROSS))
        assertEquals("start", PadKeys.actionId(PadKeys.START))
        assertNull(PadKeys.actionId(PadKeys.NONE))
    }

    @Test fun savedLayoutsBelongToOneConsole() {
        val genesisIds = com.sbro.emucoreh.data.SegaTouchLayouts.defaultProfile(EmulationPlatform.GENESIS).controlLayouts.keys
        val document = TouchLayoutDocument(
            name = "Mine",
            controlLayouts = (genesisIds.associateWith { OverlayControlLayout(scale = 120) }) +
                mapOf("left_stick" to OverlayControlLayout(scale = 80)),
            customControls = CustomTouchControlLibrary.Empty
        )
        val genesis = document.forPlatform(EmulationPlatform.GENESIS)
        assertTrue(genesis.matches(EmulationPlatform.GENESIS))
        assertFalse(genesis.matches(EmulationPlatform.SATURN))
        assertFalse(genesis.matches(EmulationPlatform.DREAMCAST))
        assertFalse("a Mega Drive layout has no analog stick", "left_stick" in genesis.controlLayouts)
        assertEquals(genesisIds, genesis.controlLayouts.keys)

        val decoded = TouchLayoutDocument.decodeOrNull(genesis.encode())
        assertNotNull(decoded)
        assertEquals(EmulationPlatform.GENESIS.name, decoded!!.platform)
        assertTrue(decoded.matches(EmulationPlatform.GENESIS))

        val dreamcast = document.forPlatform(EmulationPlatform.DREAMCAST)
        assertNull("the Dreamcast/arcade overlay is untagged", dreamcast.platform)
        assertTrue(dreamcast.matches(EmulationPlatform.DREAMCAST))
        assertTrue("left_stick" in dreamcast.controlLayouts)
    }
}
