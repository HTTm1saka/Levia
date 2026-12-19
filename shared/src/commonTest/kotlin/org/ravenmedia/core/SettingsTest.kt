// SPDX-License-Identifier: GPL-3.0-only

package org.ravenmedia.core

import kotlin.test.*

class SettingsTest {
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
