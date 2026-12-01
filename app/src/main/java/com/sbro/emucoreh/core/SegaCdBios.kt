package com.sbro.emucoreh.core

import android.content.Context
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** User-supplied Sega CD firmware, isolated from Flycast and backup roots. */
object SegaCdBios {
    const val SIZE = 128 * 1024

    enum class Region(val fileName: String, internal val matchedNames: List<String>) {
        US(
            "bios_CD_U.bin",
            listOf("bios_cd_u.bin", "bios_cd_us.bin", "scd_us.bin", "bios_us.bin")
        ),
        EU(
            "bios_CD_E.bin",
            listOf("bios_cd_e.bin", "bios_cd_eu.bin", "scd_eu.bin", "bios_eu.bin")
        ),
        JP(
            "bios_CD_J.bin",
            listOf("bios_cd_j.bin", "bios_cd_jp.bin", "scd_jp.bin", "bios_jp.bin")
        )
    }

    fun directory(context: Context) = File(context.filesDir, "jgenesis/system")

    fun regionForFileName(name: String?): Region? {
        val fileName = name?.trim()?.substringAfterLast('/')?.substringAfterLast('\\')
            ?.lowercase() ?: return null
        return Region.entries.firstOrNull { fileName in it.matchedNames }
    }

    private val bootRomPattern = Regex("BOOT\\s*ROM")
    private val hardwareMarkerPattern = Regex(
        "(?:MEGA[- ]?CD|SEGA[- ]?CD|\\bCD[12X]?\\b|MULTI[- ]?MEGA|WONDER[- ]?MEGA|X'?EYE|LASERACTIVE|MEGA[- ]?LD)"
    )

    /** Identify supported regions from a console boot ROM header, never by filename. */
    internal fun detectRegions(bytes: ByteArray): Set<Region> {
        if (bytes.size != SIZE) return emptySet()
        if (bytes[0x100] != 'S'.code.toByte() ||
            bytes[0x101] != 'E'.code.toByte() ||
            bytes[0x102] != 'G'.code.toByte() ||
            bytes[0x103] != 'A'.code.toByte()
        ) {
            return emptySet()
        }
        val titleBuilder = StringBuilder(0x60)
        for (i in 0x120 until 0x180) {
            val ch = bytes[i].toInt() and 0xFF
            titleBuilder.append(
                if (ch in 0x20..0x7E) ch.toChar().uppercaseChar() else ' '
            )
        }
        val title = titleBuilder.toString()
        if (!bootRomPattern.containsMatchIn(title) || !hardwareMarkerPattern.containsMatchIn(title)) {
            return emptySet()
        }
        val detected = linkedSetOf<Region>()
        for (i in 0x1f0 until 0x200) {
            when (bytes[i].toInt() and 0xFF) {
                'U'.code -> detected += Region.US
                'E'.code -> detected += Region.EU
                'J'.code -> detected += Region.JP
            }
        }
        if (detected.isNotEmpty()) return detected

        // New-style single hex region digit at $1F0 when the rest of $1F1..$1FF is blank.
        val tailBlank = (0x1f1 until 0x200).all {
            val b = bytes[it].toInt() and 0xFF
            b == 0 || b == ' '.code
        }
        if (tailBlank) {
            val hexChar = (bytes[0x1f0].toInt() and 0xFF).toChar()
            val mask = hexChar.digitToIntOrNull(16) ?: 0
            if (mask != 0) {
                if ((mask and 0x01) != 0) detected += Region.JP
                if ((mask and 0x04) != 0) detected += Region.US
                if ((mask and 0x08) != 0) detected += Region.EU
            }
        }
        return detected
    }

    /** Single-region convenience accessor; multi-region dumps return null. */
    internal fun detectRegion(bytes: ByteArray): Region? = detectRegions(bytes).singleOrNull()

    internal fun normalizeDetected(bytes: ByteArray): ByteArray? {
        if (detectRegions(bytes).isNotEmpty()) return bytes
        if (bytes.size != SIZE) return null
        val swapped = bytes.copyOf()
        for (i in swapped.indices step 2) {
            val first = swapped[i]
            swapped[i] = swapped[i + 1]
            swapped[i + 1] = first
        }
        return swapped.takeIf { detectRegions(it).isNotEmpty() }
    }

    internal fun installDetectedTo(context: Context, uri: Uri, size: Long, directory: File): Region? = runCatching {
        if (size >= 0 && size != SIZE.toLong()) return null
        val raw = context.contentResolver.openInputStream(uri)?.use(::readValidated) ?: return null
        val bytes = normalizeDetected(raw) ?: return null
        val regions = detectRegions(bytes)
        for (region in regions) {
            writeFirmware(bytes, region, directory)
        }
        regions.firstOrNull()
    }.getOrNull()

    fun isInstalled(context: Context, region: Region): Boolean =
        directory(context).listFiles().orEmpty().any {
            it.isFile && it.length() == SIZE.toLong() &&
                (it.name.lowercase() in region.matchedNames ||
                    it.extension.lowercase() in setOf("bin", "rom")) &&
                runCatching {
                    normalizeDetected(it.readBytes())?.let { normalized ->
                        region in detectRegions(normalized)
                    } ?: false
                }.getOrDefault(false)
        }

    fun install(context: Context, uri: Uri, region: Region): Boolean =
        installTo(context, uri, region, directory(context))

    internal fun installTo(context: Context, uri: Uri, region: Region, directory: File): Boolean = runCatching {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            readValidated(input)
        }?.let(::normalizeDetected) ?: return false
        if (region !in detectRegions(bytes)) return false
        writeFirmware(bytes, region, directory)
        true
    }.getOrDefault(false)

    private fun writeFirmware(bytes: ByteArray, region: Region, directory: File) {
        check(directory.mkdirs() || directory.isDirectory)
        val temporary = File.createTempFile("${region.fileName}.", ".tmp", directory)
        try {
            temporary.outputStream().use { it.write(bytes) }
            Files.move(
                temporary.toPath(),
                File(directory, region.fileName).toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } finally {
            temporary.delete()
        }
    }

    internal fun readValidated(input: InputStream): ByteArray? {
        val output = ByteArrayOutputStream(SIZE + 1)
        val buffer = ByteArray(8192)
        while (output.size() <= SIZE) {
            val read = input.read(buffer, 0, minOf(buffer.size, SIZE + 1 - output.size()))
            if (read < 0) break
            if (read == 0) {
                val next = input.read()
                if (next < 0) break
                output.write(next)
                continue
            }
            output.write(buffer, 0, read)
        }
        return output.toByteArray().takeIf { it.size == SIZE }
    }
}
