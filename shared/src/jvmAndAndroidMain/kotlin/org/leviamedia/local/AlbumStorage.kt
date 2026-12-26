// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.local

import java.nio.file.*
import java.nio.file.attribute.BasicFileAttributes
import org.leviamedia.core.*

/** Owns only the entry created for this submission, until its queue rows are durable. */
class AlbumReservation internal constructor(private val path: Path) : AutoCloseable {
    val name = path.fileName.toString()
    private fun attributes() = Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
    private val original = attributes()
    private var released = false

    fun commit() { released = true }

    override fun close() {
        if (released) return
        released = true
        try {
            val current = attributes()
            if (current.isSymbolicLink || current.isOther || current.isDirectory != original.isDirectory ||
                current.fileKey() != original.fileKey() || current.creationTime() != original.creationTime() ||
                (!current.isDirectory && (!current.isRegularFile || current.size() != 0L)) ||
                path.toRealPath() != path) return
            Files.delete(path) // Never recurse, even if another writer populated the directory.
        } catch (_: NoSuchFileException) {
            // Already removed.
        } catch (_: DirectoryNotEmptyException) {
            // The directory now contains data that is not ours to remove.
        }
    }
}

fun allocateAlbum(date: String, root: Path, directory: Boolean, taken: (String) -> Boolean = { false }): AlbumReservation {
    require(date.matches(Regex("[0-9]{12}")))
    val parent = root.toRealPath()
    for (i in 0..99999) {
        val name = if (i == 0) date else date + "_" + i.toString().padStart(2, '0')
        if (taken(name)) continue
        val path = parent.resolve(name)
        try {
            if (directory) Files.createDirectory(path) else Files.createFile(path)
        } catch (_: FileAlreadyExistsException) {
            continue
        }
        return AlbumReservation(path)
    }
    throw LeviaException(FailureCode.STORAGE)
}

internal fun originalImageExtension(path: Path): String {
    val bytes = ByteArray(32)
    val count = Files.newInputStream(path).use { it.read(bytes) }
    if (count < 16) throw LeviaException(FailureCode.VERIFICATION)
    val header = bytes.toHexString()
    val brand = String(bytes, 8, 4, Charsets.US_ASCII)
    return when {
        header.startsWith("ffd8ff") -> "jpg"
        header.startsWith("89504e470d0a1a0a0000000d49484452") -> "png"
        header.startsWith("52494646") && brand == "WEBP" && header.substring(24, 30) == "565038" -> "webp"
        header.startsWith("474946383761") || header.startsWith("474946383961") -> "gif"
        header.substring(8, 16) == "66747970" && brand in setOf("avif", "avis") -> "avif"
        header.substring(8, 16) == "66747970" && brand in setOf("heic", "heix") -> "heic"
        else -> throw LeviaException(FailureCode.VERIFICATION)
    }
}
