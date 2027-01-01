package dev.omega24.geode

import com.google.gson.JsonParser
import dev.omega24.geode.game.Privacy
import org.junit.jupiter.api.TestFactory
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What must never reach a recording: other people's words, names and ids. */
class PrivacyTest {
    private val privacy = Privacy("Owner").apply {
        online("Steve_01")
        online("!A-a")
        learn("[MVP+] Finder found a Lapis Corpse")
    }

    @TestFactory
    fun `what players type is chat, and what the game says is not`() = table(
        "[123] [MVP+] Someone: hello" gives true,
        "[MVP++] Someone: hello" gives true,
        "[45] ♲ Someone: hello" gives true,
        "Steve_01: hello" gives true,
        "From [VIP] Someone: hello" gives true,
        "To Someone: hello" gives true,
        "Party > [MVP+] Someone: hello" gives true,
        "Guild > Someone [GM]: hello" gives true,
        "Co-op > Someone: hello" gives true,
        "[NPC] Fetchur: its yellow and see through" gives false,
        "RARE DROP! Enchanted Ender Pearl (+350% ✯ Magic Find)" gives false,
        "Reward: 5,000 coins" gives false,
        "[Sacks] +1,204 items. (Last 30s.)" gives false,
        "PRISTINE! You found ✧ Flawed Jasper Gemstone x24!" gives false,
        rule = privacy::isChat,
    )

    @TestFactory
    fun `names, ids and lobbies are replaced, and the text of the game stays`() = table(
        "Finder and steve_01 met Owner in m123AB, id $ID" gives "Player2 and Player1 met Me in lobby-1, id uuid-1",
        ID.replace("-", "") gives "uuid-1",
        "§8m123AB §bSteve_01§f §7$ID" gives "§8lobby-1 §bPlayer1§f §7uuid-1",
        GAME gives GAME,
    ) { line ->
        // The number of a person is the order in which they came.
        privacy.hide("Steve_01 Finder")
        privacy.hide(line)
    }

    @Test
    fun `two that ask at once get a number of its own for each id`() {
        val ids = List(2_000) { "%08x-0000-4000-8000-000000000000".format(it) }
        val hidden = ids.parallelStream().map(privacy::hide).toList()
        assertEquals(ids.size, hidden.toSet().size)
    }

    @Test
    fun `a skin keeps its picture and loses its owner`() {
        val picture = "http://textures.minecraft.net/texture/${"a".repeat(150)}"
        val skin = """{"profileId":"0123","profileName":"Uploader","textures":{"SKIN":{"url":"$picture"}}}"""
        val json = JsonParser.parseString("""{"value":"${Base64.getEncoder().encodeToString(skin.toByteArray())}"}""")
        val value = privacy
            .hide(json)
            .asJsonObject
            .get("value")
            .asString
        val shown = String(Base64.getDecoder().decode(value))
        assertTrue("textures.minecraft.net" in shown)
        assertFalse("Uploader" in shown)
    }

    private companion object {
        const val ID = "0123abcd-0123-4123-8123-0123456789ab"
        const val GAME = "+12.5 Mining (45,231/100,000) ❈ 512 Defense §b1,204/1,204✎ Mana"
    }
}
