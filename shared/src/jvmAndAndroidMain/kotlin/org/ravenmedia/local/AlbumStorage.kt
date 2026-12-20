// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.local

import java.nio.file.*
import org.ravenmedia.core.*

fun allocateAlbum(date: String, claim: (String) -> Boolean): String {
    require(date.matches(Regex("[0-9]{12}")))
    for (i in 0..99999) {
        val name = if (i == 0) date else date + "_" + i.toString().padStart(2, '0')
        if (claim(name)) return name
    }
    throw RavenException(FailureCode.STORAGE)
}

internal fun originalImageExtension(path: Path): String {
    val bytes = ByteArray(32)
    val count = Files.newInputStream(path).use { it.read(bytes) }
    if (count < 16) throw RavenException(FailureCode.VERIFICATION)
    val header = bytes.toHexString()
    val brand = String(bytes, 8, 4, Charsets.US_ASCII)
    return when {
        header.startsWith("ffd8ff") -> "jpg"
        header.startsWith("89504e470d0a1a0a0000000d49484452") -> "png"
        header.startsWith("52494646") && brand == "WEBP" && header.substring(24, 30) == "565038" -> "webp"
        header.startsWith("474946383761") || header.startsWith("474946383961") -> "gif"
        header.substring(8, 16) == "66747970" && brand in setOf("avif", "avis") -> "avif"
        header.substring(8, 16) == "66747970" && brand in setOf("heic", "heix") -> "heic"
        else -> throw RavenException(FailureCode.VERIFICATION)
    }
}
