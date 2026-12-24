package com.sbro.emucoreh.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FormerCoreNamesTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun everyFormerOptionKeyMapsToAnOptionOfToday() {
        assertEquals("ech_dc_region", FormerCoreNames.optionKey("reicast_region"))
        assertEquals("ech_md_region", FormerCoreNames.optionKey("jgenesis_region"))
        assertEquals("GENESIS:ech_md_region", FormerCoreNames.optionKey("GENESIS:jgenesis_region"))
        assertEquals("ech_m3_emucoreh_ppc_mhz", FormerCoreNames.optionKey("supermodel_emucoreh_ppc_mhz"))
        assertEquals("ech_ss_midsync", FormerCoreNames.optionKey("beetle_saturn_midsync"))
        assertEquals("ech_dc_region", FormerCoreNames.optionKey("ech_dc_region"))
        assertEquals("yabasanshiro_addon_cart", FormerCoreNames.optionKey("yabasanshiro_addon_cart"))
        EmulationPlatform.entries.flatMap { ConsoleCoreOptions.options(it) }.forEach { option ->
            assertTrue(option.key, Regex("ech_(md|m3|ss)_.+").matches(option.key))
        }
    }

    @Test fun theValueOfTodayWinsOverTheFormerOne() {
        assertEquals(mapOf("ech_dc_region" to "USA", "ech_dc_language" to "French"),
            FormerCoreNames.renamedOptions(mapOf("ech_dc_region" to "USA", "reicast_region" to "Japan", "reicast_language" to "French")))
    }

    @Test fun backupsOfFormerVersionsAreRestored() {
        val old = JSONObject().put("reicast_region", "Japan").put("reicast_unknown", "x")
        assertEquals(mapOf("ech_dc_region" to "Japan"), CoreOptionStore.importableEntries(old))
    }

    @Test fun aFormerFolderIsMovedWhole() {
        val old = file("root/saves/jgenesis/genesis/sonic.sav", "save")
        FormerCoreNames.migrateDataRoot(File(folder.root, "root"))
        assertFalse(old.exists())
        assertFalse(File(folder.root, "root/saves/jgenesis").exists())
        assertEquals("save", File(folder.root, "root/saves/ech_md/genesis/sonic.sav").readText())
    }

    @Test fun filesOfBothFoldersSurviveAMerge() {
        file("old/a/kept.sav", "old")
        file("old/a/only-old.sav", "moved")
        file("new/a/kept.sav", "new")
        FormerCoreNames.rename(File(folder.root, "old"), File(folder.root, "new"))
        assertEquals("new", File(folder.root, "new/a/kept.sav").readText())
        assertEquals("moved", File(folder.root, "new/a/only-old.sav").readText())
        // The older copy of a file that exists twice is left where it was.
        assertEquals("old", File(folder.root, "old/a/kept.sav").readText())
    }

    @Test fun rememberedCoversFollowTheFolder() {
        assertEquals("/data/user/0/app/files/game-covers/ech_dc/a.webp", FormerCoreNames.coverPath("/data/user/0/app/files/game-covers/flycast/a.webp"))
        assertEquals("https://x.y/covers/a.webp", FormerCoreNames.coverPath("https://x.y/covers/a.webp"))
        assertEquals("", FormerCoreNames.coverPath(""))
    }

    private fun file(path: String, text: String) = File(folder.root, path).apply { parentFile!!.mkdirs(); writeText(text) }
}
