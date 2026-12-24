package com.sbro.emucoreh.data

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class BundledCoreMetadataTest {
    private val root by lazy {
        listOf(File("."), File("..")).first {
            File(it, "core/megadrive/frontend/ech-md-libretro/src/lib.rs").isFile
        }
    }

    @Test fun profileDisplayNamesAllBundledLibrariesWithoutAdvertisingPlaceholderEchDcVersion() {
        val ech_dc = File(root, "core/dreamcast/shell/libretro/libretro.cpp").readText()
        val echDcName = Regex("info->library_name\\s*=\\s*\"([^\"]+)\"")
            .find(ech_dc)?.groupValues?.get(1) ?: error("Missing ECH-DC library name")
        val ech_md = File(root, "core/megadrive/frontend/ech-md-libretro/src/lib.rs").readText()
        val echMdName = Regex("LIBRARY_NAME:.*?b\"([^\"\\\\]+)")
            .find(ech_md)?.groupValues?.get(1) ?: error("Missing ECH-MD library name")
        val ech_m3 = File(root, "core/model3/libretro/libretro.cpp").readText()
        val echM3Name = Regex("\\*info=\\{\"([^\"]+)\",\"[^\"]+\"")
            .find(ech_m3)?.groupValues?.get(1) ?: error("Missing ECH-M3 library name")
        val saturn = File(root, "core/saturn/libretro.cpp").readText()
        val saturnName = Regex("#define ECH_SS_CORE_NAME\\s+\"([^\"]+)\"")
            .find(saturn)?.groupValues?.get(1) ?: error("Missing Saturn library name")
        assertEquals(listOf(echDcName, echMdName, echM3Name, saturnName).joinToString("/"),
            BundledCoreMetadata.DISPLAY_VERSION)
        assertTrue(BundledCoreMetadata.DISPLAY_VERSION.length <= 40)
        assertFalse(BundledCoreMetadata.DISPLAY_VERSION.contains("v0.0.0-0-g000000000"))
    }

    @Test fun displayChangesDoNotInvalidateExistingBackupCompatibilityToken() {
        assertEquals("1.0.0", BundledCoreMetadata.BACKUP_COMPATIBILITY_VERSION)
        assertNotEquals(BundledCoreMetadata.BACKUP_COMPATIBILITY_VERSION, BundledCoreMetadata.DISPLAY_VERSION)
    }

    @Test fun firestoreMetadataFieldsCanStoreTheBundledCoreDisplay() {
        val rules = File(root, "firestore.rules").readText()
        val limits = Regex("optionalString\\([^,]+,\\s*'coreVersion',\\s*(\\d+)\\)")
            .findAll(rules).map { it.groupValues[1].toInt() }.toList()
        assertEquals("Public device, private device and cloud settings must all validate core metadata", 3, limits.size)
        limits.forEach { limit ->
            assertTrue("Firestore coreVersion limit $limit rejects the bundled display",
                BundledCoreMetadata.DISPLAY_VERSION.length <= limit)
        }
    }
}
