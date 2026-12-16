package com.sbro.emucoreh.core

import org.junit.Assert.assertEquals
import org.junit.Test

class HeaderTitleCasingTest {
    @Test
    fun capitalHeaderTakesTheFileNameCasing() {
        assertEquals("Streets of Rage", preferFileTitleCasing("STREETS OF RAGE", "Streets of Rage"))
        assertEquals("Sonic the Hedgehog 2", preferFileTitleCasing("SONIC THE HEDGEHOG 2", "Sonic the Hedgehog 2"))
        assertEquals("Alex Kidd in Miracle World", preferFileTitleCasing("ALEX KIDD IN MIRACLE WORLD", "Alex Kidd in Miracle World"))
    }

    @Test
    fun differentTitlesKeepTheHeader() {
        assertEquals("STREETS OF RAGE", preferFileTitleCasing("STREETS OF RAGE", "sor_usa"))
        assertEquals("STREETS OF RAGE", preferFileTitleCasing("STREETS OF RAGE", ""))
        assertEquals("Bare Knuckle", preferFileTitleCasing("Bare Knuckle", "Streets of Rage"))
    }
}
