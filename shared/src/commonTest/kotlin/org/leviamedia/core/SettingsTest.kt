// SPDX-License-Identifier: GPL-3.0-only

package org.leviamedia.core

import kotlin.test.*

class SettingsTest {
    @Test fun biliGuideUsesTheCurrentPlatformAndLanguage() {
        for (chinese in listOf(true, false)) {
            val strings = Strings(chinese)
            for (android in listOf(true, false)) {
                val steps = strings.biliCookieGuide(android)
                assertTrue(steps.all { (title, body) -> title.isNotBlank() && body.isNotBlank() })
                val text = steps.joinToString { it.second }
                assertContains(text, "SESSDATA")
                assertContains(text, "%2C")
                assertContains(text, strings[Label.BILI_COOKIE_BEST])
                assertContains(text, strings[if (android) Label.DOWNLOAD_SETTINGS else Label.DETAILS])
                assertEquals(android, "USB" in text)
            }
        }
    }

    @Test
    fun optionsAreTypedAndRoundTrip() {
        val config = EngineSettings.parse("--socket-timeout 15 -probesize 5000000 -threads 4", legacy = true)
        assertEquals(config, EngineSettings.parse(config.preview()))
        assertEquals("--socket-timeout 15", config.preview())
        assertFailsWith<IllegalArgumentException> { EngineSettings.parse("-threads 4") }
    }

    @Test
    fun rejectsOverrideSecretsScriptsAndInjection() {
        listOf("--exec calc", "--config-location file", "--cookies token", "-o out", "-i file",
            "-vf movie=secret", "-threads 1;calc", "-threads 1 -threads 2", "-threads 999",
            "--limit-rate 1024 --concurrent-fragments 3", "-probesize 0", "-threads -1").forEach {
            assertFailsWith<IllegalArgumentException> { EngineSettings.parse(it) }
        }
    }
}
