package dev.omega24.geode

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Settings
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.module.keys.Binds
import org.junit.jupiter.api.TestFactory
import kotlin.io.path.createTempDirectory
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

class RowsTest {
    private val color = Kind.Choice(Theme.names + "rainbow") { Theme.named(it) != null }
    private val mobs = ListSetting("Add a mob", color, "pink")
    private val sounds = ListSetting("Add a sound", Kind.Number(0..200, 10, "%"), "0%") { Regex("[a-z.]+").matches(it) }
    private val buttons = ListSetting("Add a button", isPair = true)
    private val keys = ListSetting("Add a key", key = { Binds.keys(it).first })

    private fun ListSetting.seen(text: String) =
        split(text).map(::read).joinToString("; ") { "${it.first}|${it.second}${if (it.isRead) "" else "?"}" }

    @TestFactory
    fun `each kind of list is read as its module reads it`() = table(
        Case(
            "mobs",
            mobs to "zealot aqua, ghost #FF88CC,Automaton , old lurker rainbow,, bat off",
            "zealot|aqua; ghost|#FF88CC; Automaton|pink; old lurker|rainbow; bat off|pink",
        ),
        Case(
            "sounds",
            sounds to "entity.phantom, block.anvil.land 30%, block.bell 5, What is this?",
            "entity.phantom|0%; block.anvil.land|30%; block.bell|5; What is this?|0%?",
        ),
        Case("buttons", buttons to "Craft = /craft, no command, a=/b c=d", "Craft|/craft; no command|?; a|/b c=d"),
        Case("keys", keys to "1 minus alt+q nothing", "1|; minus|; alt+q|; nothing|?"),
    ) { (kind, text) -> kind.seen(text) }

    @Test
    fun `only the row that you change is another one`() {
        val old = "ghost #FF88CC, What?! is this, lurker, zealot aqua"
        val rows = mobs.split(old)
        assertEquals(old, mobs.join(rows))
        val new = mobs.join(rows.mapIndexed { i, row -> if (i == 3) mobs.write("zealot", "red") else row })
        assertEquals("ghost #FF88CC, What?! is this, lurker, zealot red", new)
        assertEquals("ghost #FF88CC, lurker, zealot aqua", mobs.join(rows - rows[1]))
    }

    @Test
    fun `what you type stays one row`() {
        assertEquals(1, mobs.split(mobs.write("bat, blue", "pink")).size)
        // The colour stands behind it, so a name can end with one.
        assertEquals("bat blue", mobs.read(mobs.write("bat blue", "pink")).first)
        assertEquals("ab|/c d", buttons.seen(buttons.write("a=b", "/c,d")))
        assertEquals("Hub|/hub", buttons.seen(buttons.write("Hub = /hub", "")))
        assertEquals("Hub|?", buttons.seen(buttons.write("Hub", "")))
        assertEquals("", mobs.join(listOf(" ")))
    }

    @Test
    fun `what is known and not there can be added`() {
        val jumps = ListSetting("", known = listOf("Stats", "Pets", "Storage"))
        assertEquals(listOf("Stats"), jumps.missing("storage, Nothing, Pets"))
        assertEquals("storage|; Nothing|?; Pets|", jumps.seen("storage, Nothing, Pets"))
    }

    @Test
    fun `a settings file from before the lists loads and nothing is lost`() {
        val file = createTempDirectory().resolve("settings.json")
        val before =
            """
            {
              "highlights.names": "zealot aqua, ghost",
              "keys.picks": "1 2 3 what",
              "menu.buttons": "Craft = /craft, broken",
              "menu.details": "Skills, Slayer",
              "sounds.muted": "entity.phantom ,,What is this?"
            }

            """.trimIndent()
        file.writeText(before)
        val settings = Settings(file)
        val kinds = mapOf(
            "highlights.names" to mobs,
            "keys.picks" to keys,
            "menu.buttons" to buttons,
            "sounds.muted" to sounds,
        )
        for ((key, kind) in kinds) {
            assertEquals(settings.all()[key].asString, settings.add(key, key, "", kind).value)
        }
        // Something else is saved, and all of it is there again.
        settings.add("a.switch", "", true, Kind.Switch).value = false
        assertEquals(before.replaceFirst("{\n", "{\n  \"a.switch\": false,\n"), file.readText())
    }
}
