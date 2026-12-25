package com.sbro.emucoreh.ui.settings

import com.sbro.emucoreh.R
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The TV interface leaves out only what a TV cannot do, and a phone with it turned on keeps everything. */
class TvAbsentSettingsTest {
    @Test
    fun aPhoneWithTheTvInterfaceKeepsAllSettings() {
        assertEquals(emptySet<Int>(), tvAbsentTitles(television = false, touchscreen = true, gyroscope = true))
    }

    /** A title that the settings no longer show would hide nothing, or another setting. */
    @Test
    fun everyAbsentTitleIsATitleOfTheSettings() {
        val absent = tvAbsentTitles(television = true, touchscreen = false, gyroscope = false)
        val names = R.string::class.java.fields.filter { it.getInt(null) in absent }.map { it.name }
        assertFalse(names.isEmpty())
        val settings = File("src/main/java/com/sbro/emucoreh/ui/settings").listFiles().orEmpty()
            .filter { it.isFile && it.name != "TvAbsentSettings.kt" }.joinToString("") { it.readText() }
        assertEquals(emptyList<String>(), names.filter { "R.string.$it" !in settings })
    }
}
