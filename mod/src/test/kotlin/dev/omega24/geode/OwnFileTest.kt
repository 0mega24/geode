package dev.omega24.geode

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.OwnFile
import dev.omega24.geode.core.Settings
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.Sacks
import dev.omega24.geode.module.keys.Bind
import dev.omega24.geode.module.keys.Binds
import dev.omega24.geode.module.rules.Rules
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createDirectory
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the player wrote or collected is never lost, whatever stands in the file at the start. */
class OwnFileTest {
    private val folder = createTempDirectory("geode")

    @BeforeTest
    fun forget() {
        OwnFile.news()
    }

    /** Starts with a broken file, changes something, and looks for the old text and for the line in the chat. */
    private fun keeps(name: String, start: (Path) -> () -> Unit) {
        val file = folder.resolve(name)
        file.parent.createDirectories()
        val broken = """{"mine": "years of work", """
        file.writeText(broken)
        val change = start(file)
        val aside = file.parent.listDirectoryEntries("*-broken-*").single()
        assertEquals(broken, aside.readText())
        val line = OwnFile.news().single()
        assertTrue(aside.name in line, line)
        change()
        assertEquals(broken, aside.readText())
        assertTrue(file.exists() && "years" !in file.readText(), "the change is not saved")
    }

    /** When the new text cannot be written to the end, the old one is still whole. */
    private fun isWhole(file: Path, change: () -> Unit) {
        val before = file.readText()
        file.resolveSibling("${file.name}.part").createDirectory()
        assertFailsWith<IOException> { change() }
        assertEquals(before, file.readText())
    }

    @Test
    fun `a broken settings file is kept`() = keeps("settings.json") {
        val bars = Settings(it).add("bars", "Bars", true, Kind.Switch);
        { bars.value = false }
    }

    @Test
    fun `a broken file of keys is kept`() = keeps("keys.json") {
        val binds = Binds(it);
        { binds.set(listOf(Bind("key.keyboard.h", line = "/hub"))) }
    }

    @Test
    fun `a broken file of chat rules is kept`() = keeps("chat-rules.json") {
        val rules = Rules(it);
        { rules.add("slain by > hide") }
    }

    @Test
    fun `a broken file of a profile is kept`() = keeps("Coconut/sets.json") {
        val file = ProfileFile("sets.json", { folder }) { "Coconut" }
        file.json;
        { file.change { addProperty("Miner", 1) } }
    }

    @Test
    fun `a broken file of sacks is kept`() = keeps("sacks.json") {
        Sacks.load(folder);
        { Sacks.save() }
    }

    @Test
    fun `each file is written beside and moved`() {
        val rules = Rules(folder.resolve("chat-rules.json"))
        rules.add("slain by > hide")
        isWhole(folder.resolve("chat-rules.json")) { rules.add("Boop > note") }

        val profile = ProfileFile("sets.json", { folder }) { "Coconut" }
        profile.change { addProperty("Miner", 1) }
        isWhole(folder.resolve("Coconut/sets.json")) { profile.change { addProperty("Miner", 2) } }

        Sacks.load(folder)
        Sacks.save()
        isWhole(folder.resolve("sacks.json")) { Sacks.save() }
    }

    @Test
    fun `a file that breaks while you write in it stays there until something is saved`() {
        val file = folder.resolve("settings.json")
        file.writeText("""{"bars": false}""")
        val settings = Settings(file)
        val bars = settings.add("bars", "Bars", true, Kind.Switch)
        file.writeText("""{"bars": fal""")
        settings.load()
        assertFalse(bars.value)
        assertEquals("""{"bars": fal""", file.readText())
        assertEquals(1, OwnFile.news().size)

        bars.value = true
        assertEquals("""{"bars": fal""", folder.listDirectoryEntries("*-broken-*").single().readText())
        assertEquals("{}\n", file.readText())
        assertEquals(1, OwnFile.news().size)
    }

    @Test
    fun `two broken files of the same second are both kept`() {
        for (text in listOf("{ one", "{ two")) {
            folder.resolve("settings.json").writeText(text)
            Settings(folder.resolve("settings.json"))
        }
        val kept = folder.listDirectoryEntries("*-broken-*").map { it.readText() }
        assertEquals(setOf("{ one", "{ two"), kept.toSet())
    }

    @Test
    fun `the line also says what no longer works`() {
        val file = folder.resolve("kept.json")
        file.writeText("{ oops")
        OwnFile(file, "Nothing is locked now").read { it.toInt() }
        val line = OwnFile.news().single()
        assertTrue("-broken-" in line && "Nothing is locked now" in line, line)
    }
}
