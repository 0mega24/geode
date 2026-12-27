package dev.omega24.geode

import com.google.gson.JsonParser
import dev.omega24.geode.module.recorder.Privacy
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
    }

    @Test
    fun `what players type is chat`() {
        listOf(
            "[123] [MVP+] Someone: hello",
            "[MVP++] Someone: hello",
            "[45] ♲ Someone: hello",
            "Steve_01: hello",
            "From [VIP] Someone: hello",
            "To Someone: hello",
            "Party > [MVP+] Someone: hello",
            "Guild > Someone [GM]: hello",
            "Co-op > Someone: hello",
        ).forEach { assertTrue(privacy.isChat(it), it) }
    }

    @Test
    fun `what the game says is not chat`() {
        listOf(
            "[NPC] Fetchur: its yellow and see through",
            "RARE DROP! Enchanted Ender Pearl (+350% ✯ Magic Find)",
            "Reward: 5,000 coins",
            "[Sacks] +1,204 items. (Last 30s.)",
            "PRISTINE! You found ✧ Flawed Jasper Gemstone x24!",
        ).forEach { assertFalse(privacy.isChat(it), it) }
    }

    @Test
    fun `names, ids and lobbies are replaced the same way each time`() {
        privacy.learn("[MVP+] Finder found a Lapis Corpse")
        val line = "Finder and steve_01 met Owner in m123AB, id 0123abcd-0123-4123-8123-0123456789ab"
        val hidden = privacy.hide(line)
        assertEquals("Player2 and Player1 met Me in lobby-1, id uuid-1", hidden)
        assertEquals("uuid-1", privacy.hide("0123abcd012341238123" + "0123456789ab"))
    }

    @Test
    fun `a colour code in front does not hide a name from us`() {
        val id = "0123abcd-0123-4123-8123-0123456789ab"
        assertEquals("§8lobby-1 §bPlayer1§f §7uuid-1", privacy.hide("§8m123AB §bSteve_01§f §7$id"))
    }

    @Test
    fun `game text stays as it is`() {
        val line = "+12.5 Mining (45,231/100,000) ❈ 512 Defense §b1,204/1,204✎ Mana"
        assertEquals(line, privacy.hide(line))
    }

    @Test
    fun `a skin keeps its picture and loses its owner`() {
        val skin = """{"profileId":"0123","profileName":"Uploader","textures":{"SKIN":{"url":"http://textures.minecraft.net/texture/${"a".repeat(
            150,
        )}"}}}"""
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
}
