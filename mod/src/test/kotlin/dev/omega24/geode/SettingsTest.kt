package dev.omega24.geode

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Settings
import java.nio.file.Files
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SettingsTest {
    private val file = Files.createTempDirectory("geode").resolve("settings.json")

    @Test
    fun `one setting cannot be made twice`() {
        val settings = Settings(file)
        settings.add("bars", "Bars", true, Kind.Switch)
        assertFailsWith<IllegalArgumentException> { settings.add("bars", "Bars", false, Kind.Switch) }
    }

    @Test
    fun `only changes are saved, and an edit of the file arrives`() {
        val settings = Settings(file)
        val heard = mutableListOf<Boolean>()
        val bars = settings.add("bars", "Bars", true, Kind.Switch) { heard += it }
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

    @Test
    fun `a typed value has to fit`() {
        val room = Settings(file).add("chat.lines", "Lines", 5, Kind.Number(1..9))
        assertEquals(listOf(true, false, false), listOf("7", "12", "many").map(room::set))
        assertEquals(7, room.value)
        assertEquals("{\n  \"chat.lines\": 7\n}\n", file.readText())
        assertTrue(room.set("reset"))
        assertEquals(5, room.value)
    }
}
