package dev.omega24.geode

import com.google.gson.JsonPrimitive
import dev.omega24.geode.data.Amount
import dev.omega24.geode.module.together.Kept
import dev.omega24.geode.module.together.OwnData
import dev.omega24.geode.module.together.Place
import dev.omega24.geode.module.together.Portions
import dev.omega24.geode.module.together.serverOf
import dev.omega24.geode.together.PartyRun
import net.hypixel.data.type.GameType
import net.hypixel.data.type.LobbyType
import net.hypixel.data.type.ServerType
import net.hypixel.modapi.packet.impl.clientbound.ClientboundPartyInfoPacket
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

    private val one = "00000000-0000-4000-8000-000000000001"
    private val two = "00000000-0000-4000-8000-000000000002"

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

    private fun at(server: String, type: ServerType?) = ClientboundLocationPacket(server, type, null, null, null)

    private fun party(vararg who: String) = ClientboundPartyInfoPacket(
        2,
        who.isNotEmpty(),
        who.map(UUID::fromString).associateWith {
            ClientboundPartyInfoPacket.PartyMember(it, ClientboundPartyInfoPacket.PartyRole.MEMBER)
        },
    )

    @Test
    fun `only SkyBlock is a place, and I am not in my own party`() {
        val place = Place(one) { 0 }
        assertEquals(null, place.run)
        place.hear(at("mini1A", GameType.SKYBLOCK))
        assertEquals(PartyRun("mini1A", setOf()), place.run)
        place.hear(party(one, two))
        assertEquals(PartyRun("mini1A", setOf(two)), place.run)
        place.hear(party())
        assertEquals(PartyRun("mini1A", setOf()), place.run)
        for (other in listOf(GameType.BEDWARS, LobbyType.MAIN, null)) {
            place.hear(at("lobby1", other))
            assertEquals(null, place.run, "$other")
        }
    }

    @Test
    fun `Hypixel is asked for the party when it may be another one`() {
        var now = 100_000L
        var asked: Int
        val place = Place(one) { now }

        fun after(seconds: Int, vararg chat: String): Int {
            now += seconds * 1000
            asked = 0
            place.look(chat.toSet()) {
                asked++
                true
            }
            return asked
        }
        assertEquals(0, after(10), "nowhere")
        place.hear(at("mini1A", GameType.SKYBLOCK))
        assertEquals(1, after(0), "a new place")
        assertEquals(0, after(10), "nothing new")
        assertEquals(1, after(0, "Friend"), "a new name")
        assertEquals(0, after(1, "Friend", "Other"), "too soon after the last")
        assertEquals(1, after(4, "Friend", "Other"), "now it may")
        assertEquals(0, after(59, "Friend", "Other"), "nothing new again")
        assertEquals(1, after(1, "Friend", "Other"), "a minute later all the same")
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
