// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
package com.sbro.emucoreh.core

import java.io.File
import java.io.InputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

/** The ROMs a set cannot start without, from the core's Games.xml. Read once, when a clone lacks its parent. */
internal class Model3SetContents(private val definitions: () -> InputStream) {
    private class Rom(val crc: Long, val alternative: Long?)
    private class Region(var required: Boolean = true, val roms: MutableMap<Long, Rom> = mutableMapOf())
    private class Game(val parent: String, val regions: MutableMap<String, Region> = mutableMapOf())

    private val games: Map<String, Game> by lazy(::parse)

    /** Whether [file] alone holds every required ROM of [set], also those a split clone takes from its parent. */
    fun isComplete(file: File, set: String): Boolean {
        val required = requiredRoms(set) ?: return false
        val present = Model3ContentIdentity.readCrcs(file)
        return required.all { it.crc in present || it.alternative in present }
    }

    /** Files of a clone replace those of its parent at the same offset of a region, as in the core's GameLoader. */
    private fun requiredRoms(set: String): List<Rom>? {
        val game = games[set] ?: return null
        val parent = if (game.parent.isEmpty()) null else games[game.parent] ?: return null
        return (parent?.regions?.keys.orEmpty() + game.regions.keys).flatMap { name ->
            val inherited = parent?.regions?.get(name)
            val own = game.regions[name]
            if ((inherited ?: own)?.required != true) emptyList()
            else (inherited?.roms.orEmpty() + own?.roms.orEmpty()).values
        }.takeIf { it.isNotEmpty() }
    }

    private fun parse(): Map<String, Game> {
        val result = mutableMapOf<String, Game>()
        definitions().use { input ->
            SAXParserFactory.newInstance().newSAXParser().parse(input, object : DefaultHandler() {
                private var game: Game? = null
                private var region: Region? = null
                override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
                    when (qName?.takeIf(String::isNotEmpty) ?: localName) {
                        "game" -> game = Game(attributes.getValue("parent").orEmpty())
                            .also { result[attributes.getValue("name")] = it }
                        "region" -> region = game?.regions?.getOrPut(attributes.getValue("name")) { Region() }
                            ?.also { it.required = attributes.getValue("required") != "false" }
                        "file" -> region?.roms?.set(number(attributes.getValue("offset")),
                            Rom(number(attributes.getValue("crc32")), attributes.getValue("crc32_alt")?.let(::number)))
                    }
                }
                override fun endElement(uri: String?, localName: String?, qName: String?) {
                    if ((qName?.takeIf(String::isNotEmpty) ?: localName) == "region") region = null
                }
            })
        }
        return result
    }

    private fun number(value: String): Long =
        if (value.startsWith("0x", true)) value.substring(2).toLong(16) else value.toLong()
}
