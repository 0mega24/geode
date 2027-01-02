package dev.omega24.geode

import com.google.gson.JsonPrimitive
import dev.omega24.geode.data.Amount
import dev.omega24.geode.module.together.Kept
import dev.omega24.geode.module.together.OwnData
import dev.omega24.geode.module.together.Portions
import dev.omega24.geode.module.together.runAt
import dev.omega24.geode.module.together.serverOf
import dev.omega24.geode.together.PartyRun
import net.hypixel.data.type.GameType
import net.hypixel.data.type.LobbyType
import net.hypixel.data.type.ServerType
import net.hypixel.modapi.packet.impl.clientbound.event.ClientboundLocationPacket
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.io.TempDir
import java.net.URI
import java.nio.file.Path
import java.util.UUID
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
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
    fun `what is gone does not come back`() {
        val kept = Kept(folder, URI("https://one.example"))
        kept.allow(5)
        kept.forget()
        kept.keep("late")
        assertFalse(folder.resolve("one.example.json").exists())
        assertFalse(Kept(folder, URI("https://one.example")).isAllowed)
    }

    @Test
    fun `only SkyBlock is a place to share at`() {
        val two = UUID(0, 2)

        fun at(type: ServerType?) = runAt(ClientboundLocationPacket("mini1A", type, null, null, null), setOf(two))
        assertEquals(PartyRun("mini1A", setOf("$two")), at(GameType.SKYBLOCK))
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
