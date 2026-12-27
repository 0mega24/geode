package dev.omega24.geode

import dev.omega24.geode.core.Settings
import java.nio.file.Files
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SettingsTest {
    private val file = Files.createTempDirectory("geode").resolve("settings.json")

    @Test
    fun `one setting cannot be made twice`() {
        val settings = Settings(file)
        settings.switch("bars", true)
        assertFailsWith<IllegalArgumentException> { settings.switch("bars", false) }
    }

    @Test
    fun `only changes are saved, and an edit of the file arrives`() {
        val settings = Settings(file)
        val heard = mutableListOf<Boolean>()
        val bars = settings.switch("bars", true) { heard += it }
        bars.value = false
        assertEquals("{\n  \"bars\": false\n}\n", file.readText())

        file.writeText("""{"bars": true, "of.a.module.that.is.gone": 3}""")
        settings.load()
        assertEquals(listOf(false, true), heard)

        file.writeText("""{"bars": """)
        settings.load()
        assertEquals(true, bars.value)

        bars.value = false
        assertEquals("{\n  \"bars\": false,\n  \"of.a.module.that.is.gone\": 3\n}\n", file.readText())
    }
}
