// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.core

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import java.io.File

data class BiosInstallResult(
    val dreamcast: Int = 0,
    val arcade: Int = 0,
    val segaCd: Int = 0,
    val sega32x: Int = 0,
    val saturn: Int = 0
) {
    val total: Int get() = dreamcast + arcade + segaCd + sega32x + saturn
    val installed: Boolean get() = total > 0
}

/** Imports every BIOS family from one user-selected folder. */
object BiosImport {
    private const val MAX_FILES = 1024
    private const val MAX_DIRECTORIES = 128

    fun hasAnyBios(context: Context): Boolean =
        SaturnBios.isInstalled(context) || DreamcastBios.hasAnyBios(echDcSystemDir(context)) ||
            SegaCdBios.Region.entries.any { SegaCdBios.isInstalled(context, it) } ||
            Sega32XBios.Part.entries.any { Sega32XBios.isInstalled(context, it) }

    /** A flash ROM or an incomplete 32X set cannot satisfy required setup. */
    fun hasBootableBios(context: Context): Boolean =
        SaturnBios.isInstalled(context) ||
            DreamcastBios.hasUsableBootRom(echDcSystemDir(context)) ||
            DreamcastBios.hasArcadeBios(echDcSystemDir(context)) ||
            SegaCdBios.Region.entries.any { SegaCdBios.isInstalled(context, it) } ||
            Sega32XBios.Part.entries.all { Sega32XBios.isInstalled(context, it) }

    /** Re-import persisted user selections after upgrades and when dumps are added to a folder. */
    @Synchronized
    fun restoreSelections(context: Context, paths: List<String>, force: Boolean = false) {
        importHistory(context).restore(paths, force) { path ->
            if (!path.startsWith("content://")) {
                val file = if (path.startsWith("file://")) File(Uri.parse(path).path.orEmpty()) else File(path)
                val canRead = file.exists() && file.canRead()
                if (canRead) installSelection(context, Uri.fromFile(file))
                canRead
            } else {
                val uri = Uri.parse(path)
                val canRead = runCatching {
                    if (DocumentsContract.isTreeUri(uri)) DocumentFile.fromTreeUri(context, uri)?.canRead() == true
                    else context.contentResolver.openFileDescriptor(uri, "r")?.use { true } == true
                }.getOrDefault(false)
                if (canRead) installSelection(context, uri)
                canRead
            }
        }
    }

    @Synchronized
    fun installSelection(context: Context, uri: Uri): BiosInstallResult {
        val result = installSelection(
            context,
            uri,
            EmulatorStorage.echDcSystemDir(context).absolutePath,
            Sega32XBios.directory(context).absolutePath
        )
        // Persist before addBiosPath wakes either onboarding or home collectors.
        if (result.installed) importHistory(context).recordImported(uri.toString())
        return result
    }

    private fun importHistory(context: Context): BiosImportHistory {
        val preferences = context.getSharedPreferences("bios_import_migrations", Context.MODE_PRIVATE)
        return BiosImportHistory(
            read = { preferences.getString(it, null) },
            write = { key, value -> preferences.edit().putString(key, value).apply() }
        )
    }

    internal fun installSelection(
        context: Context,
        uri: Uri,
        echDcSystemDir: String,
        segaSystemDir: String
    ): BiosInstallResult {
        if (uri.scheme == null || uri.scheme.equals("file", ignoreCase = true)) {
            val file = File(uri.path.orEmpty())
            if (file.isDirectory) {
                return installFromDocument(context, DocumentFile.fromFile(file), echDcSystemDir, segaSystemDir)
            }
            if (file.isFile) {
                val counts = Counts()
                installFile(context, Uri.fromFile(file), file.length(), echDcSystemDir, segaSystemDir, counts)
                return counts.result()
            }
            return BiosInstallResult()
        }
        if (DocumentsContract.isTreeUri(uri)) {
            val root = runCatching { DocumentFile.fromTreeUri(context, uri) }.getOrNull()
                ?: return BiosInstallResult()
            return installFromDocument(context, root, echDcSystemDir, segaSystemDir)
        }
        val size = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
        }.getOrNull() ?: -1L
        val counts = Counts()
        installFile(context, uri, size, echDcSystemDir, segaSystemDir, counts)
        return counts.result()
    }

    internal fun installFromDocument(
        context: Context,
        root: DocumentFile,
        echDcSystemDir: String,
        segaSystemDir: String
    ): BiosInstallResult {
        val counts = Counts()
        walk(context, root, echDcSystemDir, segaSystemDir, counts, Budget())
        return counts.result()
    }

    private fun walk(
        context: Context,
        source: DocumentFile,
        echDcSystemDir: String,
        segaSystemDir: String,
        counts: Counts,
        budget: Budget
    ) {
        if (!budget.enterDirectory()) return
        for (child in runCatching { source.listFiles() }.getOrDefault(emptyArray())) {
            if (child.isDirectory || child.type == DocumentsContract.Document.MIME_TYPE_DIR) {
                walk(context, child, echDcSystemDir, segaSystemDir, counts, budget)
                continue
            }
            if (!budget.checkFile()) continue
            val size = runCatching { child.length() }.getOrDefault(-1L)
            installFile(context, child.uri, size, echDcSystemDir, segaSystemDir, counts)
        }
    }

    private fun installFile(
        context: Context,
        uri: Uri,
        size: Long,
        echDcSystemDir: String,
        segaSystemDir: String,
        counts: Counts
    ) {
        if (size > FirmwareContent.MAX_INPUT) return
        FirmwareInstaller.install(context, uri, echDcSystemDir, File(segaSystemDir)).forEach { installed ->
            when (installed.family) {
                FirmwareContent.Family.DREAMCAST -> counts.dreamcast++
                FirmwareContent.Family.ARCADE -> counts.arcade++
                FirmwareContent.Family.SEGA_CD -> counts.segaCd++
                FirmwareContent.Family.SEGA_32X -> counts.sega32x++
                FirmwareContent.Family.SATURN -> counts.saturn++
            }
        }
    }

    private fun echDcSystemDir(context: Context): String =
        EmulatorStorage.echDcSystemDir(context).absolutePath

    private class Counts {
        var dreamcast = 0
        var arcade = 0
        var segaCd = 0
        var sega32x = 0
        var saturn = 0

        fun result() = BiosInstallResult(dreamcast, arcade, segaCd, sega32x, saturn)
    }

    private class Budget {
        private var files = 0
        private var directories = 0

        fun checkFile(): Boolean {
            if (files >= MAX_FILES) return false
            files++
            return true
        }

        fun enterDirectory(): Boolean {
            if (directories >= MAX_DIRECTORIES) return false
            directories++
            return true
        }
    }
}
