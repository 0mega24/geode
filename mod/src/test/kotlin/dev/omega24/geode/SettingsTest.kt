package dev.omega24.geode

import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import dev.omega24.geode.core.FrontView
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.MovedSettings
import dev.omega24.geode.core.OldDefaults
import dev.omega24.geode.core.RenamedValues
import dev.omega24.geode.core.SafeFile
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Settings
import dev.omega24.geode.core.SplitSetting
import dev.omega24.geode.core.SwitchesOfRows
import dev.omega24.geode.game.PetInfo
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.TestFactory
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsTest {
    private companion object {
        const val FRONT = "\"defaults.zoom.front\":true"

        /** What a new player gets with the pack. */
        val PACK: Path = Path.of("../pack/config/geode/settings.json")
        val OLD =
            OldDefaults(
                "0.2",
                mapOf("strip" to true, "grid" to true, "chat.adds" to false).mapValues { JsonPrimitive(it.value) },
            )
    }

    private val file = Files.createTempDirectory("geode").resolve("settings.json")

    @Test
    fun `one setting cannot be made twice`() {
        val settings = Settings(file)
        settings.add("bars", "Bars", true, Kind.Switch)
        assertFailsWith<IllegalArgumentException> { settings.add("bars", "Bars", false, Kind.Switch) }
    }

    @Test
    fun `only what you set is saved, and an edit of the file arrives`() {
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

    /** All parts are drawn anew after it, and some are gone until they have their text again. */
    @Test
    fun `what we saved ourselves is not loaded again`() {
        val settings = Settings(file)
        val wide = settings.add("wide", "Wide", 100, Kind.Number(0..200))
        var loads = 0
        with(Scope("test")) { settings.loaded.listen { loads++ } }
        wide.value = 120
        settings.load()
        assertEquals(0, loads)

        file.writeText("""{"wide": 130}""")
        settings.load()
        assertEquals(1 to 130, loads to wide.value)
    }

    /** What the player typed while the default was off, and what counts once it is on. */
    @TestFactory
    fun `what you picked stays when the default changes`() = table(
        Case("never touched", emptyList<String>(), true),
        Case("on and off again", listOf("on", "off"), false),
        Case("typed as it was already", listOf("off"), false),
        Case("reset", listOf("on", "off", "reset"), true),
    ) { typed ->
        val file = Files.createTempDirectory("geode").resolve("settings.json")
        val before = Settings(file).add("nucleus", "Nucleus", false, Kind.Switch)
        typed.forEach(before::set)
        Settings(file).add("nucleus", "Nucleus", true, Kind.Switch).value
    }

    /** The old value goes over to all of them, and what you set for one of them alone stays. */
    @TestFactory
    fun `a setting that became several keeps its value`() = table(
        """{"tools":false}""" gives """{"axes":false,"wands":false}""",
        """{"tools":true,"zoom":1}""" gives """{"axes":true,"wands":true,"zoom":1}""",
        """{"tools":false,"wands":true}""" gives """{"axes":false,"wands":true}""",
        """{"tools@Hub":false}""" gives """{"axes@Hub":false,"wands@Hub":false}""",
        """{"zoom":1}""" gives """{"zoom":1}""",
        "{}" gives "{}",
    ) { before ->
        file.writeText(before)
        val settings = Settings(file, moved = listOf(SplitSetting("tools", listOf("axes", "wands"))))
        val new = settings.all()
        assertEquals(new, json(file.readText()))
        // An old file that takes the place of this one, and an old copy that you bring back.
        file.writeText(before)
        settings.load()
        assertEquals(new, settings.all())
        assertTrue(settings.replace(json(before)))
        assertEquals(new, settings.all())
        new.entrySet().sortedBy { it.key }.joinToString(",", "{", "}") { (key, value) -> "\"$key\":$value" }
    }

    @TestFactory
    fun `numbers for Roman numerals stay off for who had them off in menus`() = table(
        """{"menu.numbers":false}""" gives false,
        """{"menu":false}""" gives true,
    ) { before ->
        file.writeText(before)
        Settings(file, moved = MovedSettings.ALL).add("theme.roman", "", true, Kind.Switch).value
    }

    @TestFactory
    fun `each row of an old list is a switch now`() = table(
        Case("both, in any case", "{\"old\":\"chat, f3\"}", "{\"chat\":true,\"debug\":true}"),
        Case("one", "{\"old\":\"F3\"}", "{\"debug\":true}"),
        Case("a switch of yours stays", "{\"old\":\"chat\",\"chat\":false}", "{\"chat\":false}"),
        Case("nothing chosen", "{\"old\":\"\"}", "{}"),
        Case("no list", "{\"debug\":false}", "{\"debug\":false}"),
    ) { before ->
        json(before).also { SwitchesOfRows("old", mapOf("chat" to "chat", "F3" to "debug")).move(it) }.toString()
    }

    /** Also as a switch, which it was before; without a value it is the first way. */
    @TestFactory
    fun `the pet level of tooltips is the one of menus, unless you had them apart`() = table(
        """{"tooltips.petLevel":"100","menu.petLevel":"100"}""" gives """{"menu.petLevel":"100"}""",
        """{"tooltips.petLevel":false,"menu.petLevel":"100"}""" gives """{"menu.petLevel":"100"}""",
        """{"tooltips.petLevel":"134"}""" gives "{}",
        """{"tooltips.petLevel":"nonsense"}""" gives "{}",
        """{"menu.petLevel":"100"}""" gives """{"menu.petLevel":"100"}""",
        """{"menu.petLevel":"100","tooltips.petLevel":"134"}""" gives
            """{"menu.petLevel":"100","tooltips.petLevel":"134"}""",
        """{"tooltips.petLevel":"100"}""" gives """{"tooltips.petLevel":"100"}""",
    ) { before ->
        file.writeText(before)
        val new = Settings(file, moved = listOf(RenamedValues.ALL, PetInfo.JOINED)).all()
        assertEquals(new, json(file.readText()))
        new.entrySet().sortedBy { it.key }.joinToString(",", "{", "}") { (key, value) -> "\"$key\":$value" }
    }

    @TestFactory
    fun `what you picked keeps its meaning when it gets another name`() = table(
        """{"gamehud.cross":"as in the game"}""" gives """{"gamehud.cross":"vanilla"}""",
        """{"menu.pets":"chest","menu.size":"3"}""" gives """{"menu.pets":"vanilla","menu.size":"3"}""",
        """{"menu.petLevel":false}""" gives """{"menu.petLevel":"100"}""",
        """{"menu.petLevel":"100 +34"}""" gives """{"menu.petLevel":"100+34"}""",
        """{"tooltips.shines":true}""" gives """{"tooltips.shines":"mythic"}""",
        """{"wiki.reader":"game"}""" gives """{"wiki.reader":"game"}""",
    ) { before -> json(before).also(RenamedValues.ALL::move).toString() }

    @TestFactory
    fun `who had no front view with F5 keeps it that way once`() = table(
        """{"light":true}""" gives """{"light":true,"zoom.front":true,$FRONT}""",
        """{"light":true,"light.front":true}""" gives """{"light":true,$FRONT}""",
        """{"light":false,"light.front":false}""" gives """{"light":false,$FRONT}""",
        """{"light":true,$FRONT}""" gives """{"light":true,$FRONT}""",
        "{}" gives "{$FRONT}",
    ) { before -> json(before).also(FrontView::move).toString() }

    private fun json(text: String) = JsonParser.parseString(text).asJsonObject

    @Test
    fun `a file from before stays as it is until you set something`() {
        val text = """{"zoom":false,"bars":true}"""
        file.writeText(text)
        val settings = Settings(file)
        val zoom = settings.add("zoom", "Zoom", true, Kind.Switch)
        settings.add("bars", "Bars", true, Kind.Switch)
        settings.load()
        assertFalse(zoom.value)
        assertEquals(text, file.readText())
    }

    @Test
    fun `one that leaves it to others is not in the file`() {
        val settings = Settings(file)
        val own = settings.add("hud.look@Hub", "Look", "", Kind.Own(Kind.Switch) { "on" })
        own.set("off")
        assertTrue(settings.isFor("Hub"))
        own.set("")
        assertFalse(settings.isFor("Hub"))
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

    /** What is on, and the copy that is kept of the file. */
    private data class Start(val copy: String?, val strip: Boolean, val grid: Boolean, val adds: Boolean)

    /** A module that is on or off by the file, as the next start finds it too. */
    @TestFactory
    fun `who has settings keeps the bar and the grid, and only a new player starts without`() = table(
        Case("no file", null, Start(null, strip = false, grid = false, adds = true)),
        Case("nothing set in 0.1.0", "{}", Start("{}", strip = true, grid = true, adds = false)),
        Case(
            "something else set",
            """{"zoom": false}""",
            Start("""{"zoom": false}""", strip = true, grid = true, adds = false),
        ),
        Case(
            "the grid off",
            """{"grid": false}""",
            Start("""{"grid": false}""", strip = true, grid = false, adds = false),
        ),
        Case("the file of the pack", PACK.readText(), Start(null, strip = false, grid = false, adds = true)),
    ) { text ->
        val folder = Files.createTempDirectory("geode")
        val file = folder.resolve("settings.json")
        text?.let(file::writeText)

        fun start() = Settings(file, OLD).let { settings ->
            listOf("strip" to false, "grid" to false, "chat.adds" to true).map { (key, isOn) ->
                settings.add(key, key, isOn, Kind.Switch)
            }
        }
        val first = start().map { it.value }
        // Whoever switches one later has it so at the next start.
        for (isOn in listOf(false, true)) {
            start().first().value = isOn
            assertEquals(isOn, start().first().value)
        }
        val copy = folder.resolve("settings-before-0.2.json").takeIf { it.exists() }?.readText()
        Start(copy, first[0], first[1], first[2])
    }

    /** As at three starts, with a change after the first: what the recorder is does not change with it. */
    @TestFactory
    fun `the recorder stays on for who played before, and is off for a new player`() = table(
        Case("no file", null, false),
        Case("the file of the pack", PACK.readText(), false),
        Case("nothing set in 0.1.0", "{}", true),
        Case("settings of 0.1.0", """{"zoom": false}""", true),
        Case("settings since the last mark", """{"defaults.0.2": true, "zoom": false}""", true),
        Case("turned off before", """{"defaults.0.2": true, "recorder": false}""", false),
    ) { text ->
        val file = Files.createTempDirectory("geode").resolve("settings.json")
        text?.let(file::writeText)

        fun start() = Settings(file, OLD, MovedSettings.ALL)

        fun Settings.recorder() = add("recorder", "Recorder", false, Kind.Switch).value
        val first = start().recorder()
        start().add("bars", "Bars", true, Kind.Switch).value = false
        assertEquals(first, start().recorder())
        assertEquals(first, start().apply { load() }.recorder())
        first
    }

    /** The folder can be written or not; then the broken file cannot be moved aside either. */
    @TestFactory
    fun `a settings file that cannot be read is never lost at the start`() = table(
        Case("moved aside", true, "settings-broken"),
        Case("cannot be moved", false, "settings.json"),
    ) { canWrite ->
        val folder = Files.createTempDirectory("geode")
        val broken = """{"zoom": false, """
        folder.resolve("settings.json").writeText(broken)
        val copy = folder.resolve("settings-before-0.2.json").apply { writeText("from the first time") }
        folder.toFile().setWritable(canWrite)
        assumeTrue(canWrite || !Files.isWritable(folder), "root may write anywhere")
        try {
            val settings = Settings(folder.resolve("settings.json"), OLD)
            assertTrue(settings.add("strip", "Strip", false, Kind.Switch).value)
        } finally {
            folder.toFile().setWritable(true)
            SafeFile.news()
        }
        assertEquals("from the first time", copy.readText())
        val name = folder.listDirectoryEntries().single { it.readText() == broken }.name
        if (canWrite) name.substringBefore("-20") else name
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
    fun `an order is there again after a restart, also the usual one`() {
        val items = linkedMapOf("a" to "A", "b" to "B", "c" to "C")

        fun start() = Settings(file).add("tips.order", "Order", items.keys.toList(), Kind.Order(items))
        start().value = listOf("c", "a", "b")
        assertEquals("{\n  \"tips.order\": \"c,a,b\"\n}\n", file.readText())
        val again = start()
        assertEquals(listOf("c", "a", "b"), again.value)
        again.value = again.default
        assertEquals("{\n  \"tips.order\": \"a,b,c\"\n}\n", file.readText())
        again.set("reset")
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
