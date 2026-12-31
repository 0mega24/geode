package dev.omega24.geode

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.SafeFile
import dev.omega24.geode.core.Settings
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.Sacks
import dev.omega24.geode.module.keys.Bind
import dev.omega24.geode.module.keys.Binds
import dev.omega24.geode.module.rules.Rules
import dev.omega24.geode.module.waypoints.Group
import dev.omega24.geode.module.waypoints.Groups
import org.junit.jupiter.api.TestFactory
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
        SafeFile.news()
    }

    /** Starts with this file broken, and gives back what changes something in it. */
    private class Own(val name: String, val start: (Path) -> () -> Unit)

    private fun settings(file: Path) = Settings(file).add("bars", "Bars", true, Kind.Switch).let {
        { it.value = false }
    }

    private fun keys(file: Path) = Binds(file).let { { it.set(listOf(Bind("key.keyboard.h", line = "/hub"))) } }

    private fun rules(file: Path): () -> Unit = Rules(file).let { { it.add("slain by > hide") } }

    private fun waypoints(file: Path): () -> Unit = Groups(file).let { { it.change { listOf(Group("Mine", "Hub")) } } }

    private fun sets(file: Path) = ProfileFile("sets.json", { file.parent.parent }) { "Coconut" }.let {
        it.json;
        { it.change { addProperty("Miner", 1) } }
    }

    private fun sacks(file: Path): () -> Unit = Sacks.load(file.parent).let { { Sacks.save() } }

    @TestFactory
    fun `a broken file is kept, and the chat names it`() = each(
        listOf(
            Own("settings.json", ::settings),
            Own("keys.json", ::keys),
            Own("chat-rules.json", ::rules),
            Own("Coconut/sets.json", ::sets),
            Own("sacks.json", ::sacks),
            Own("waypoints.json", ::waypoints),
        ),
        Own::name,
    ) { own ->
        val file = createTempDirectory("geode").resolve(own.name)
        file.parent.createDirectories()
        file.writeText(BROKEN)
        val change = own.start(file)
        val aside = file.parent.listDirectoryEntries("*-broken-*").single()
        val news = SafeFile.news().single()
        change()
        when {
            aside.readText() != BROKEN -> "the broken text is lost"
            aside.name !in news -> "the chat says $news"
            !file.exists() || "years" in file.readText() -> "the change is not saved"
            else -> null
        }
    }

    /** When the new text cannot be written to the end, the old one is still whole. */
    private fun isWhole(file: Path, change: () -> Unit) {
        val before = file.readText()
        file.resolveSibling("${file.name}.part").createDirectory()
        assertFailsWith<IOException> { change() }
        assertEquals(before, file.readText())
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

        val groups = Groups(folder.resolve("waypoints.json"))
        groups.change { listOf(Group("Mine", "Hub")) }
        isWhole(folder.resolve("waypoints.json")) { groups.change { emptyList() } }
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
        assertEquals(1, SafeFile.news().size)

        bars.value = true
        assertEquals("""{"bars": fal""", folder.listDirectoryEntries("*-broken-*").single().readText())
        assertEquals("{\n  \"bars\": true\n}\n", file.readText())
        assertEquals(1, SafeFile.news().size)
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
        SafeFile(file, "Nothing is locked now").read { it.toInt() }
        val line = SafeFile.news().single()
        assertTrue("-broken-" in line && "Nothing is locked now" in line, line)
    }

    private companion object {
        const val BROKEN = """{"mine": "years of work", """
    }
}
