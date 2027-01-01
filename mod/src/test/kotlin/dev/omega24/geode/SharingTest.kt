package dev.omega24.geode

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.core.KeptOn
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Settings
import dev.omega24.geode.game.TextReplacements
import dev.omega24.geode.module.backup.Copies
import dev.omega24.geode.module.backup.Shared
import org.junit.jupiter.api.TestFactory
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A mistake here loses what somebody has set up. */
class SharingTest {
    @Test
    fun `broken settings of a friend change nothing`() {
        val file = createTempDirectory().resolve("settings.json")
        val settings = Settings(file)
        val size = settings.add("wheel.size", "Size", 5, Kind.Number(1..9))
        settings.add("privacy.name", "Name", "Me", Kind.Text).value = "Somebody"
        size.value = 7
        val before = file.readText()
        assertFalse("Somebody" in Shared.write(settings.all()))
        for (text in listOf("", "{", "[]", """{"geode":2,"settings":{}}""", """{"geode":1,"settings":{"a":[1]}}""")) {
            assertNull(Shared.read(text), text)
        }
        val wrong = Shared.read("""{"geode":1,"settings":{"wheel.size":70,"other":true}}""")!!
        assertFalse(settings.replace(wrong))
        assertEquals(before, file.readText())
        val right = Shared.read("""{"geode":1,"settings":{"wheel.size":3,"other":true}}""")!!
        assertTrue(settings.replace(right))
        assertEquals(3, size.value)
        // What this version does not know stays, for the module that comes later.
        assertTrue("other" in file.readText())
        assertTrue(settings.replace(JsonObject()))
        assertEquals(5, size.value)
    }

    /** With the recorder of a friend who had it on, or with settings from before it was off at the start. */
    @TestFactory
    fun `settings of a friend do not switch your recorder`() = table(
        """{"recorder":true,"recorder.packets":false,"defaults.recorder":true,"zoom":1}""" gives "off",
        """{"zoom":1}""" gives "off",
    ) { theirs ->
        val settings = Settings(createTempDirectory().resolve("settings.json"), moved = listOf(KeptOn("recorder")))
        val recorder = settings.add("recorder", "Recorder", false, Kind.Switch)
        val new = Shared.read("""{"geode":1,"settings":$theirs}""")!!
        Shared.keepOwn(new, settings.all())
        assertTrue(settings.replace(new))
        assertEquals(setOf("zoom"), Shared.read(Shared.write(settings.all()))!!.keySet(), "it is not for the next one")
        recorder.shown
    }

    @Test
    fun `your own recorder stays on`() {
        val new = JsonParser.parseString("""{"recorder":false,"zoom":1}""").asJsonObject
        Shared.keepOwn(new, JsonParser.parseString("""{"recorder":true,"zoom":2}""").asJsonObject)
        assertEquals("""{"zoom":1,"recorder":true}""", new.toString())
    }

    @Test
    fun `old copies go, and nothing else does`() {
        val home = createTempDirectory()
        val config = home.resolve("config").createDirectories()
        val folder = home.resolve("backups")
        config.resolve("settings.json").writeText("""{"a":1}""")
        folder.resolve("my own").createDirectories()
        val copies = Copies(folder, mapOf("config" to config))
        for (day in 1..4) copies.make("2026-01-0$day", 2)
        assertEquals(listOf("2026-01-03", "2026-01-04"), copies.names())
        assertTrue(folder.resolve("my own").exists())
        assertEquals("1", copies.settings("2026-01-04")!!["a"].asString)
        assertNull(copies.settings("../config"))
    }

    @Test
    fun `only whole words are changed`() {
        val scope = Scope("test")
        TextReplacements.replace(scope) { mapOf("Gold" to "Player1", "m12AB" to "lobby")[it] }
        assertEquals("§bPlayer1§f: Golden Gold_ore lobby", TextReplacements.change("§bGold§f: Golden Gold_ore m12AB"))
        scope.stop()
        assertEquals("Gold", TextReplacements.change("Gold"))
    }
}
