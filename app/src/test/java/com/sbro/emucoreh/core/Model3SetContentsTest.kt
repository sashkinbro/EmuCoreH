// SPDX-FileCopyrightText: 2026 SBRO
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
package com.sbro.emucoreh.core

import java.io.File
import java.nio.file.Files
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element

class Model3SetContentsTest {
    private fun rom(id: Int) = byteArrayOf(id.toByte(), 37, 5)
    private fun crc(id: Int) = "0x%08x".format(CRC32().apply { update(rom(id)) }.value)
    private fun zip(file: File, vararg ids: Int) = file.also {
        ZipOutputStream(it.outputStream()).use { zip ->
            ids.forEach { id -> zip.putNextEntry(ZipEntry("rom$id")); zip.write(rom(id)); zip.closeEntry() }
        }
    }
    /** Parent: program 1 and 2, graphics 3, optional 4. Clone: another program 5 for 1. */
    private val contents = Model3SetContents {
        """<games>
          <game name="scud"><roms>
            <region name="crom"><file offset="0" name="a" crc32="${crc(1)}" /><file offset="0x2" name="b" crc32="${crc(2)}" crc32_alt="${crc(6)}" /></region>
            <region name="vrom"><file offset="0" name="c" crc32="${crc(3)}" /></region>
            <region name="board" required="false"><file offset="0" name="d" crc32="${crc(4)}" /></region>
          </roms></game>
          <game name="scudau" parent="scud"><roms>
            <region name="crom"><file offset="0" name="e" crc32="${crc(5)}" /></region>
          </roms></game>
        </games>""".byteInputStream()
    }
    private fun inDirectory(test: (File) -> Unit) {
        val directory = Files.createTempDirectory("model3-contents").toFile()
        try { test(directory) } finally { directory.deleteRecursively() }
    }

    @Test fun aSetIsCompleteWithEveryRequiredRomAndNoOther() = inDirectory { dir ->
        assertTrue(contents.isComplete(zip(File(dir, "a"), 1, 2, 3), "scud"))
        assertTrue("another accepted dump", contents.isComplete(zip(File(dir, "b"), 1, 6, 3), "scud"))
        assertTrue("a clone with the files of its parent", contents.isComplete(zip(File(dir, "c"), 5, 2, 3), "scudau"))
        assertFalse("a split clone", contents.isComplete(zip(File(dir, "d"), 5), "scudau"))
        assertFalse("the parent is not the clone", contents.isComplete(zip(File(dir, "e"), 1, 2, 3), "scudau"))
        assertFalse(contents.isComplete(zip(File(dir, "f"), 1, 2, 3), "unknown"))
    }

    @Test fun aCompleteCloneStartsWithoutTheZipOfItsParentAndASplitOneAsksForIt() = inDirectory { dir ->
        val clone = Model3Romsets.find("scudau.zip")!!
        val cache = Model3ContentCache(File(dir, "cache").apply { mkdir() }, identify = { _, _, _ -> clone },
            isComplete = { file, game -> contents.isComplete(file, game.name) })
        val whole = zip(File(dir, "scudau.zip"), 5, 2, 3)
        assertEquals("used in place", whole.canonicalFile, cache.prepareFile(whole))
        val renamed = zip(File(File(dir, "renamed").apply { mkdir() }, "scud.zip"), 5, 2, 3)
        assertEquals("not copied a second time as its own parent", listOf("scudau.zip"),
            cache.prepareFile(renamed).parentFile!!.list()!!.toList())
        zip(File(dir, "scudau.zip"), 5)
        val missing = runCatching { cache.prepareFile(whole) }.exceptionOrNull()
        assertEquals("scud.zip", (missing as Model3ParentMissingException).archive)
        zip(File(dir, "scud.zip"), 1, 2, 3, 4)
        assertEquals("a parent in the same folder is still used", whole.canonicalFile, cache.prepareFile(whole))
        assertTrue(cache.release(keepLast = false))
    }

    @Test fun bundledDefinitionsCoverEverySet() = inDirectory { dir ->
        val file = listOf(File("../core-supermodel/Config/Games.xml"), File("core-supermodel/Config/Games.xml")).first(File::isFile)
        val bundled = Model3SetContents(file::inputStream)
        val empty = zip(File(dir, "x"), 1)
        Model3Romsets.games.forEach { assertFalse(it.name, bundled.isComplete(empty, it.name)) }
    }

    /** The core skips a patch only when it finds that region, so a wrong name would apply the patch always. */
    @Test fun aPatchForAMissingBoardNamesAnOptionalRegionOfTheGameOrItsParent() {
        val file = listOf(File("../core-supermodel/Config/Games.xml"), File("core-supermodel/Config/Games.xml")).first(File::isFile)
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("game")
        val games = (0 until nodes.length).map { nodes.item(it) as Element }.associateBy { it.getAttribute("name") }
        fun Element.all(tag: String) = getElementsByTagName(tag).let { list -> (0 until list.length).map { list.item(it) as Element } }
        val patched = games.values.filter { game -> game.all("patch").any { it.hasAttribute("without_region") } }
        assertEquals(setOf("swtrilgy", "swtrilgya"), patched.map { it.getAttribute("name") }.toSet())
        patched.forEach { game ->
            val regions = listOfNotNull(game, games[game.getAttribute("parent")]).flatMap { it.all("region") }
            game.all("patch").map { it.getAttribute("without_region") }.filter(String::isNotEmpty).forEach { name ->
                val region = regions.firstOrNull { it.getAttribute("name") == name }
                assertEquals("$name of ${game.getAttribute("name")}", "false", region?.getAttribute("required"))
            }
        }
    }
}
