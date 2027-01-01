// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.android

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.leviamedia.local.YtDlp
import java.nio.file.Files
import java.util.zip.ZipFile

class EngineArchiveTest {
    @Test fun bundledZipAppRunsAndIsReused() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val work = Files.createTempDirectory(context.cacheDir.toPath(), "engine-smoke")
        try {
            val components = prepareComponents(context)
            val archive = components.ytDlpArchive
            ZipFile(archive.toFile()).use { zip ->
                assertTrue(zip.getEntry("__main__.py") != null)
                assertTrue(zip.getEntry("yt_dlp/version.py") != null)
            }
            val modified = Files.getLastModifiedTime(archive)
            assertTrue(YtDlp(components).version(work, smoke = true).isNotBlank())
            prepareComponents(context)
            assertEquals(modified, Files.getLastModifiedTime(archive))
        } finally {
            work.toFile().deleteRecursively()
        }
    }
}
