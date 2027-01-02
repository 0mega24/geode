package dev.omega24.geode

import com.google.gson.JsonPrimitive
import dev.omega24.geode.data.Amount
import dev.omega24.geode.module.together.Kept
import dev.omega24.geode.module.together.OwnData
import dev.omega24.geode.module.together.Portions
import dev.omega24.geode.module.together.answered
import dev.omega24.geode.module.together.runAt
import dev.omega24.geode.module.together.serverOf
import dev.omega24.geode.together.PartyRun
import dev.omega24.geode.together.QuietLog
import net.hypixel.data.type.GameType
import net.hypixel.data.type.LobbyType
import net.hypixel.data.type.ServerType
import net.hypixel.modapi.packet.impl.clientbound.event.ClientboundLocationPacket
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.net.URI
import java.nio.file.FileSystems
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.exists
import kotlin.io.path.getPosixFilePermissions
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the module for sharing keeps, asks and counts, without a game. */
class ShareTest {
    @TempDir
    lateinit var folder: Path

    @TestFactory
    fun `a server as you write it`() = table(
        "geode.example" gives "https://geode.example",
        " https://Geode.Example/ " gives "https://geode.example",
        "geode.example:8443" gives "https://geode.example:8443",
        "http://127.0.0.1:8077" gives "http://127.0.0.1:8077",
        "http://geode.example" gives null,
        "https://me@geode.example" gives null,
        "https://geode.example/other" gives null,
        "https://geode.example?a=b" gives null,
        "file:///etc/passwd" gives null,
        "mailto:me" gives null,
        "my server" gives null,
        "" gives null,
    ) { serverOf(it)?.toString() }

    @Test
    fun `the yes and the sign-in belong to one server`() {
        val first = Kept(folder, URI("https://one.example"))
        assertFalse(first.isAllowed)
        first.allow(5)
        first.keep("word")
        val again = Kept(folder, URI("https://one.example"))
        assertTrue(again.isAllowed)
        assertEquals("word", again.token)
        for (other in listOf("https://two.example", "https://one.example:8443")) {
            val kept = Kept(folder, URI(other))
            assertFalse(kept.isAllowed, other)
            assertEquals(null, kept.token, other)
        }
        assertEquals(listOf("one.example.json"), folder.listDirectoryEntries().map { it.name })
    }

    @Test
    fun `a yes to less than we ask now is none`() {
        val kept = Kept(folder, URI("https://one.example"))
        kept.set(mapOf("yes" to JsonPrimitive(0)))
        assertFalse(kept.isAllowed)
    }

    @Test
    fun `a new company before the server needs a new yes`() {
        val kept = Kept(folder, URI("https://one.example"))
        kept.allow(5)
        kept.askAgain("Cloudflare")
        assertFalse(kept.isAllowed)
        kept.allow(6)
        val again = Kept(folder, URI("https://one.example"))
        assertEquals(true to "Cloudflare", again.isAllowed to again.behind)
    }

    @Test
    fun `the page knows what a delete leaves on this PC`() {
        val kept = Kept(folder, URI("https://one.example"))
        kept.allow(5)
        for (name in listOf("one.example-copy", "one.example-broken-2027-01-01_00-00-00", "two.example-copy")) {
            folder.resolve("$name.json").writeText("{}")
        }
        kept.forget()
        assertEquals(
            listOf("one.example-broken-2027-01-01_00-00-00.json", "one.example-copy.json"),
            kept.rest().map { it.name },
        )
    }

    @Test
    fun `a server cannot fill the log`() {
        var now = 0L
        val lines = ArrayList<String>()
        val log = QuietLog({ now }, lines::add)
        log("no\r\n[12:00] forged \u2028" + "x".repeat(500))
        assertEquals("no [12:00] forged " + "x".repeat(180), lines.single())
        repeat(100) { log("again") }
        assertEquals(20, lines.size)
        now = 60_000
        log("later")
        assertEquals("later", lines.last())
    }

    @Test
    fun `what is gone does not come back`() {
        val kept = Kept(folder, URI("https://one.example"))
        kept.allow(5)
        kept.forget()
        kept.keep("late")
        assertFalse(folder.resolve("one.example.json").exists())
        assertFalse(Kept(folder, URI("https://one.example")).isAllowed)
    }

    @Test
    fun `only you get into the folder`() {
        Kept(folder, URI("https://one.example"))
        assertEquals("rwx------", PosixFilePermissions.toString(folder.getPosixFilePermissions()))
    }

    /** As on Windows: the file system of a zip has no such rights. */
    @Test
    fun `it also keeps where no folder can be closed`() {
        val zip = URI("jar:${folder.resolve("files.zip").toUri()}")
        FileSystems.newFileSystem(zip, mapOf("create" to "true")).use { files ->
            val inside = files.getPath("/together")
            Kept(inside, URI("https://one.example")).allow(5)
            assertTrue(Kept(inside, URI("https://one.example")).isAllowed)
        }
    }

    @Test
    fun `a wish has an end in every case`() {
        val heard = ArrayList<Boolean>()

        fun wish(ask: () -> List<String>) = answered(ask) { isDone, _ -> heard += isDone }
        wish { emptyList() }
        wish { throw IOException("no line") }
        assertFailsWith<IllegalStateException> { wish { error("nobody thought of it") } }
        assertEquals(listOf(true, false, false), heard)
    }

    @Test
    fun `only SkyBlock is a place to share at`() {
        fun at(type: ServerType?) = runAt(ClientboundLocationPacket("mini1A", type, null, null, null), setOf("a"))
        assertEquals(PartyRun("mini1A", setOf("a")), at(GameType.SKYBLOCK))
        for (other in listOf(GameType.BEDWARS, LobbyType.MAIN, null)) assertEquals(null, at(other), "$other")
    }

    @Test
    fun `less than one waits for the next`() {
        val raw = mapOf("MITHRIL" to Amount("MITHRIL"), "ENCHANTED" to Amount("MITHRIL", 160), "COAL" to Amount("COAL"))
        val portions = Portions(raw::getValue)
        val wanted = setOf("MITHRIL", "ENCHANTED")
        assertEquals(mapOf("MITHRIL" to 100L), portions.of("MITHRIL", 100, wanted))
        assertEquals(mapOf("MITHRIL" to 100L, "ENCHANTED" to 1L), portions.of("MITHRIL", 100, wanted))
        assertEquals(mapOf("ENCHANTED" to 2L, "MITHRIL" to 320L), portions.of("ENCHANTED", 2, wanted))
        assertEquals(mapOf("ENCHANTED" to 1L, "MITHRIL" to 120L), portions.of("MITHRIL", 120, wanted))
        assertEquals(mapOf(), portions.of("COAL", 500, wanted))
    }

    @Test
    fun `an answer that is none is said so`() {
        for (text in listOf("", "{", "[]", "{}", """{"account":1}""")) {
            val _ = assertFailsWith<IllegalArgumentException>(text) { OwnData.words(text) }
        }
    }
}
