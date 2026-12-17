package com.sbro.emucoreh.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GpuModelParserXclipseTest {
    @Test
    fun xclipseRendererNamesParseToTheirModel() {
        assertEquals("Xclipse 940", GpuModelParser.parse("Samsung Xclipse 940")?.displayName)
        assertEquals("Xclipse 920", GpuModelParser.parse("XCLIPSE-920")?.displayName)
        assertEquals(GpuVendor.XCLIPSE, GpuModelParser.parse("Xclipse 950")?.vendor)
    }

    @Test
    fun xclipseInsideAnotherWordOrLongerNumberIsNotAModel() {
        assertNull(GpuModelParser.parse("fooxclipse 940"))
        assertNull(GpuModelParser.parse("Xclipse 9400"))
        assertNull(GpuModelParser.parse("Xclipse 940x"))
    }
}
