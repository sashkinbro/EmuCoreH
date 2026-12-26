// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
package com.sbro.emucoreh.core

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.UUID

/** The set is a clone: it lacks the ROMs of [archive], which was not found next to it. */
internal class Model3ParentMissingException(val archive: String) :
    IOException("Cannot access parent ZIP $archive; grant access to its containing folder")

internal interface Model3ContentSource {
    fun displayName(path: String): String
    fun open(path: String): InputStream?
    fun resolveReference(path: String, reference: String): String?
    /** Changes with the content of the file (size and time); null if the provider does not tell. */
    fun stamp(path: String): String? = null
}

/**
 * A directory per launch preserves parent ZIP names. The one of the last game is kept, and used again while
 * its sources are unchanged: a set has up to 135 MB to copy.
 */
internal class Model3ContentCache(
    private val cacheDirectory: File,
    private val maxZipBytes: Long = 256L * 1024 * 1024,
    private val maxTotalBytes: Long = 2L * 1024 * 1024 * 1024,
    private val identify: (File, Model3Game, (Model3Game) -> File?) -> Model3Game? = Model3ContentIdentity::resolve,
    /** Whether the ZIP holds the whole game, so that a clone can do without the ZIP of its parent. */
    private val isComplete: (File, Model3Game) -> Boolean = { _, _ -> false },
) {
    private val root = File(cacheDirectory, "model3-content")
    private val active = linkedSetOf<File>()

    /** Direct files need staging only when their identified native names or parent names differ. */
    @Synchronized fun prepareFile(file: File): File {
        val source = fileSource(file)
        val selected = resolveFile(file) ?: throw IOException("Model 3 program CRCs are incomplete or ambiguous")
        var game = selected
        val visited = mutableSetOf<String>()
        var canonicalFamily = file.name == "${game.name}.zip"
        while (game.parent.isNotBlank()) {
            check(visited.add(game.name) && visited.size <= 16) { "Recursive Model 3 parent chain" }
            game = requireSet("${game.parent}.zip")
            val parent = File(file.parentFile, "${game.name}.zip")
            canonicalFamily = canonicalFamily && parent.isFile && parent.canRead() &&
                parent.length() in 1..maxZipBytes && parent.canonicalFile.name == "${game.name}.zip"
        }
        if (canonicalFamily) return file.canonicalFile
        if (file.name == "${selected.name}.zip" && needsNoParent(file, selected, file.absolutePath, source)) return file.canonicalFile
        return prepare(file.absolutePath, source)
    }

    /** Cheap central-directory inspection of direct content; no retained identity cache. */
    @Synchronized fun resolveFile(file: File): Model3Game? {
        requireReadableFile(file)
        val source = fileSource(file)
        return identify(file, requireSet(file.name)) { game ->
            resolveParent(file.absolutePath, source, game)?.let(::File)?.also(::requireReadableFile)
        }
    }

    private fun fileSource(file: File) = object : Model3ContentSource {
        override fun displayName(path: String) = File(path).name
        override fun open(path: String): InputStream {
            val source = File(path)
            requireReadableFile(source)
            return source.inputStream()
        }
        override fun resolveReference(path: String, reference: String): String? =
            file.parentFile?.listFiles()?.firstOrNull { it.name.equals(reference, true) && it.isFile }?.absolutePath
    }

    private fun requireReadableFile(file: File) {
        require(file.isFile && file.canRead() && file.length() in 1..maxZipBytes) {
            "Model 3 ZIP is missing, unreadable or too large"
        }
    }

    private fun resolveParent(path: String, source: Model3ContentSource, game: Model3Game): String? =
        Model3Romsets.sourceNames(game).asSequence()
            .mapNotNull { source.resolveReference(path, it) }
            .firstOrNull { candidate -> runCatching { requireSet(source.displayName(candidate)).name == game.name }.getOrDefault(false) }

    /** The parent's ZIP can add optional ROMs, so it is left out only if it is missing or is the same file. */
    private fun needsNoParent(file: File, game: Model3Game, path: String, source: Model3ContentSource): Boolean {
        if (game.parent.isBlank()) return true
        val parent = resolveParent(path, source, requireSet("${game.parent}.zip"))
        return (parent == null || parent == path) && isComplete(file, game)
    }

    @Synchronized fun prepare(path: String, source: Model3ContentSource): File =
        reuse(path, source) ?: stage(path, source, true).first

    private fun reuse(path: String, source: Model3ContentSource): File? = runCatching {
        if (!root.isDirectory) return null
        ensureRoot()
        val directory = lastPrepared() ?: return null
        val entries = File(directory, SOURCES).readLines().map { it.split('\t', limit = 4) }
        if (entries.isEmpty() || entries.first()[3] != path) return null
        val unchanged = entries.all { (name, length, stamp, origin) ->
            name.endsWith(".zip") && '/' !in name && File(directory, name).length() == length.toLong() &&
                source.stamp(origin) == stamp
        }
        if (!unchanged) return null
        active += directory
        File(directory, entries.first()[0])
    }.getOrNull()

    private fun lastPrepared(): File? = root.listFiles().orEmpty()
        .filter { sessionName.matches(it.name) && File(it, SOURCES).isFile }
        .maxByOrNull { File(it, SOURCES).lastModified() }

    /** Explicit import inspection uses its own bounded files and leaves active launch files alone. */
    @Synchronized fun resolveExpectedSet(path: String, source: Model3ContentSource): String? {
        val staged = stage(path, source, false)
        val directory = staged.first.parentFile!!
        return try { staged.second.name } finally {
            active -= directory
            check(removeManagedDirectory(directory)) { "Unable to remove Model 3 inspection content" }
        }
    }

    private fun stage(path: String, source: Model3ContentSource, includeParents: Boolean): Pair<File, Model3Game> {
        val selected = requireSet(source.displayName(path))
        ensureRoot()
        // The copy of the last game makes room for the next one.
        check(cleanupAbandoned(keepLast = !includeParents)) { "Unable to clear abandoned Model 3 content" }
        val directory = File(root, "session-${UUID.randomUUID()}")
        check(directory.mkdir()) { "Unable to create Model 3 content directory" }
        active += directory
        try {
            var total = 0L
            fun copy(targetPath: String, fileName: String): File {
                val destination = File(directory, fileName)
                require(destination.parentFile == directory) { "Invalid Model 3 content name" }
                val partial = File(directory, "$fileName.partial")
                source.open(targetPath)?.use { input ->
                    partial.outputStream().use { output ->
                        val buffer = ByteArray(128 * 1024)
                        var size = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            check(count.toLong() <= maxZipBytes - size && count.toLong() <= maxTotalBytes - total) {
                                "Model 3 ZIP content exceeds its cache limit"
                            }
                            output.write(buffer, 0, count)
                            size += count
                            total += count
                        }
                        require(size > 0) { "Model 3 ZIP is empty" }
                    }
                } ?: throw IOException("Cannot read Model 3 ZIP: $fileName")
                Files.move(partial.toPath(), destination.toPath())
                return destination
            }
            val copiedParents = mutableMapOf<String, File>()
            val origins = mutableMapOf<String, Pair<String, String?>>()
            fun parent(game: Model3Game): File? = copiedParents[game.name] ?: resolveParent(path, source, game)?.let {
                origins[game.name] = it to source.stamp(it)
                copy(it, "${game.name}.zip").also { file -> copiedParents[game.name] = file }
            }
            val stamp = source.stamp(path)
            val provisional = copy(path, ".selected.zip")
            val actual = identify(provisional, selected, ::parent)
                ?: throw IOException("Model 3 program CRCs are incomplete or ambiguous")
            val destination = File(directory, "${actual.name}.zip")
            // A parent's ZIP may have been examined while evaluating a split clone.
            copiedParents.remove(actual.name)?.let { check(it.delete()) }
            Files.move(provisional.toPath(), destination.toPath())
            val requiredParents = mutableSetOf<String>()
            if (includeParents && !needsNoParent(destination, actual, path, source)) {
                var game = actual
                while (game.parent.isNotBlank()) {
                    check(requiredParents.add(game.parent) && requiredParents.size <= 16) { "Recursive Model 3 parent chain" }
                    game = requireSet("${game.parent}.zip")
                    parent(game) ?: throw Model3ParentMissingException("${game.name}.zip")
                }
            }
            copiedParents.filterKeys { it !in requiredParents }.values.forEach { check(it.delete()) }
            origins[actual.name] = path to stamp
            val lines = (listOf(actual.name) + requiredParents).map { name ->
                val (origin, originStamp) = origins.getValue(name)
                if (originStamp == null || (origin + originStamp).any { it == '\t' || it == '\n' || it == '\r' }) null
                else "$name.zip\t${File(directory, "$name.zip").length()}\t$originStamp\t$origin"
            }
            if (includeParents && null !in lines) File(directory, SOURCES).writeText(lines.joinToString("\n"))
            return destination to actual
        } catch (failure: Exception) {
            active -= directory
            if (!removeManagedDirectory(directory)) failure.addSuppressed(IOException("Unable to remove partial Model 3 content"))
            throw failure
        }
    }

    /** Caller must unload the core before releasing its launch directories. A game that failed to load keeps nothing. */
    @Synchronized fun release(keepLast: Boolean = true): Boolean {
        active.clear()
        return cleanupAbandoned(keepLast)
    }

    @Synchronized fun cleanupAbandoned(keepLast: Boolean = true): Boolean {
        if (!root.exists()) return true
        ensureRoot()
        var success = true
        val kept = if (keepLast) lastPrepared() else null
        root.listFiles().orEmpty().forEach { directory ->
            if (sessionName.matches(directory.name) && directory !in active && directory != kept) {
                success = removeManagedDirectory(directory) && success
            }
        }
        return success
    }

    private fun ensureRoot() {
        check(!Files.isSymbolicLink(root.toPath()) && root.canonicalFile.parentFile == cacheDirectory.canonicalFile) {
            "Model 3 cache must stay inside app storage"
        }
        check(root.isDirectory || root.mkdirs()) { "Unable to create Model 3 cache" }
    }

    private fun removeManagedDirectory(directory: File): Boolean = runCatching {
        if (!sessionName.matches(directory.name) || Files.isSymbolicLink(directory.toPath()) ||
            directory.canonicalFile.parentFile != root.canonicalFile) return@runCatching false
        Files.walkFileTree(directory.toPath(), object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                Files.deleteIfExists(file)
                return FileVisitResult.CONTINUE
            }
            override fun postVisitDirectory(path: Path, failure: IOException?): FileVisitResult {
                if (failure != null) throw failure
                Files.deleteIfExists(path)
                return FileVisitResult.CONTINUE
            }
        })
        true
    }.getOrDefault(false)

    companion object {
        private const val SOURCES = "sources.txt"
        private val sessionName = Regex("session-[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
        internal fun requireSet(fileName: String): Model3Game {
            require(fileName.matches(Regex("[A-Za-z0-9_]+\\.[zZ][iI][pP]"))) { "Model 3 content must have a safe ROM-set ZIP basename" }
            return Model3Romsets.find(fileName) ?: throw IOException("Unknown Model 3 ROM-set ZIP")
        }
    }
}
