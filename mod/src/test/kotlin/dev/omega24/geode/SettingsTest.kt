package dev.omega24.geode

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Settings
import java.nio.file.Files
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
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
    fun `only a new player gets the better start, and keeps what they choose`() {
        fun adds(settings: Settings) = settings.add("chat.adds", "Adds", false, Kind.Switch).also { it.beginWith(true) }
        val settings = Settings(file)
        val new = adds(settings)
        assertTrue(new.value)
        new.value = false
        new.forget()
        // The module starts again, and then the game.
        assertFalse(adds(settings).value)
        assertFalse(adds(Settings(file)).value)
        file.writeText("""{"bars": true}""")
        assertFalse(adds(Settings(file)).value)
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

    @Test
    fun `a broken value costs only itself when others change`() {
        file.writeText("""{"hud.scale":"nonsense","menu.where":false}""")
        val settings = Settings(file)
        val scale = settings.add("hud.scale", "Scale", 100, Kind.Number(50..200))
        val new = settings.all().apply { add("tooltips.where", remove("menu.where")) }
        assertTrue(settings.replace(new))
        assertEquals(new, settings.all())
        assertEquals(100, scale.value)
        // One that is new has to fit.
        assertFalse(settings.replace(settings.all().apply { addProperty("hud.scale", "other nonsense") }))
        assertEquals(new, settings.all())
    }

    @Test
    fun `an order keeps all, whatever stands in the file`() {
        val kind = Kind.Order(linkedMapOf("a" to "A", "b" to "B", "c" to "C", "d" to "D"))
        val stored = mapOf(
            "d,c,b,a" to "d,c,b,a",
            // One is missing: it stands behind the one that usually is before it, or is the first.
            "d,c,a" to "d,c,a,b",
            "d,c,b" to "a,d,c,b",
            // A word that nobody knows, one twice, spaces, and nothing at all.
            "d, bb,c,d,,a" to "d,c,a,b",
            "" to "a,b,c,d",
        )
        for ((text, order) in stored) assertEquals(order, kind.show(kind.parse(text)), text)
    }

    @Test
    fun `an order is there again after a restart, and the usual one is not saved`() {
        val items = linkedMapOf("a" to "A", "b" to "B", "c" to "C")

        fun start() = Settings(file).add("tips.order", "Order", items.keys.toList(), Kind.Order(items))
        start().value = listOf("c", "a", "b")
        assertEquals("{\n  \"tips.order\": \"c,a,b\"\n}\n", file.readText())
        val again = start()
        assertEquals(listOf("c", "a", "b"), again.value)
        again.value = again.default
        assertEquals("{}\n", file.readText())

        // Anything can stand in a file.
        for (broken in listOf("7", "[\"c\"]", "null", "{}")) {
            file.writeText("""{"tips.order": $broken}""")
            assertEquals(setOf("a", "b", "c"), start().value.toSet(), broken)
        }
    }

    @Test
    fun `a key has a name that the game knows`() {
        val key = Settings(file).add("zoom.key", "Zoom key", "key.keyboard.c", Kind.Key)
        // The last ones look like numbers of keys, but no keyboard has them.
        val wrong = listOf("c", "key.keyboard", "key.keyboard.nothing", "key.keyboard.99999", "key.keyboard.-3")
        for (name in wrong) assertFalse(key.set(name), name)
        assertEquals("key.keyboard.c", key.value)
        for (name in listOf("key.keyboard.f9", "key.mouse.4", "key.mouse.left", "")) assertTrue(key.set(name), name)
    }

    @Test
    fun `a stored key that nobody knows is no key, and its text stays`() {
        file.writeText("""{"zoom.key": "c"}""")
        val settings = Settings(file)
        val key = settings.add("zoom.key", "Zoom key", "key.keyboard.c", Kind.Key)
        assertEquals("", key.value)
        settings.add("bars", "Bars", true, Kind.Switch).value = false
        assertEquals("{\n  \"bars\": false,\n  \"zoom.key\": \"c\"\n}\n", file.readText())
        assertTrue(key.set("reset"))
        assertEquals("{\n  \"bars\": false\n}\n", file.readText())
    }
}
