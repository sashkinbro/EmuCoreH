package com.sbro.emucoreh.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class HubChoicesTest {
    private val choices = listOf("aqua", "retro").map { HubChoice(it, it.uppercase(), null, Unit) }

    @Test fun hubItemsStandNextToTheBuiltInChoices() {
        assertEquals(listOf(HUB_CHOICE_BASE to "AQUA", HUB_CHOICE_BASE + 1 to "RETRO"), choices.asOptions())
        assertEquals(HUB_CHOICE_BASE + 1, choices.selectedValue("retro", builtIn = 3))
        assertEquals(3, choices.selectedValue(null, builtIn = 3))
        assertEquals("applied, but no longer installed", 3, choices.selectedValue("gone", builtIn = 3))
    }

    @Test fun nothingIsMarkedUntilBothAreKnown() {
        assertEquals(-1, null.selectedValue("retro", builtIn = 3))
        assertEquals(-1, choices.selectedValue(HUB_ID_UNKNOWN, builtIn = 3))
    }
}
