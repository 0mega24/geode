package dev.omega24.geode

import dev.omega24.geode.game.Channel
import dev.omega24.geode.game.Talk
import dev.omega24.geode.game.without
import dev.omega24.geode.module.chat.Names
import dev.omega24.geode.module.links.Main
import dev.omega24.geode.module.party.Asked
import dev.omega24.geode.module.party.Coordinates
import dev.omega24.geode.module.rules.Action
import dev.omega24.geode.module.rules.Rule
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TalkTest {
    @Test
    fun `people are told apart from hypixel`() {
        val lines = mapOf(
            "[201] [MVP+] Stranger: hello: you" to Channel.ALL,
            "[201] ♫ [VIP] Stranger ♲: hello: you" to Channel.ALL,
            "Party > [MVP++] Stranger: hello: you" to Channel.PARTY,
            "Party > Stranger: hello: you" to Channel.PARTY,
            "Guild > [VIP+] Stranger [Lead]: hello: you" to Channel.GUILD,
            "Co-op > Stranger: hello: you" to Channel.COOP,
            "From [MVP+] Stranger: hello: you" to Channel.PRIVATE,
        )
        for ((line, channel) in lines) {
            val talk = Talk.read(line) ?: error("not read: $line")
            assertEquals(listOf(channel, "Stranger", "hello: you"), listOf(talk.channel, talk.name, talk.text), line)
        }
        for (line in listOf("Purse: 12", "[NPC] Jacob: hello", "[Sacks] +3 items: x", "Event: Raffle")) {
            assertNull(Talk.read(line), line)
        }
    }

    @Test
    fun `parts of a name go and its colour stays`() {
        val line = "§9Party §8> §8[§b201§8] §b[MVP§c+§b] Stranger§f: [VIP] is what I say"

        fun shown(ranks: String, levels: Boolean, channels: String) =
            Component.literal(line).without(Names.extra(line, ranks, levels, channels)).string
        assertEquals(line, shown("full", true, "full"))
        assertEquals("§9Party §8> §8[§b201§8] §bStranger§f: [VIP] is what I say", shown("colour", true, "full"))
        assertEquals("§9P §8> §8§bStranger§f: [VIP] is what I say", shown("colour", false, "short"))
    }

    @Test
    fun `coordinates in the shapes that mods write`() {
        val there = BlockPos(-12, 70, 345)
        for (text in listOf(
            "x: -12, y: 70, z: 345",
            "x: -12, y: 70, z: 345 | Mines of Divan",
            "x:-12 y:70 z:345",
            "-12 70 345",
        )) {
            assertEquals(there, Coordinates.read(text), text)
        }
        assertEquals(there, Coordinates.read(Coordinates.write(there)))
        for (text in listOf("I have 3 4 5 of them", "x: 1, y: 999, z: 3", "10 20")) {
            assertNull(
                Coordinates.read(text),
                text,
            )
        }
    }

    @Test
    fun `party words become commands and nothing else does`() {
        fun asked(text: String) = Asked.read(Talk(Channel.PARTY, "Stranger", text))?.command
        assertEquals("p warp", asked("!warp"))
        assertEquals("p transfer Stranger", asked("!ptme"))
        assertEquals("p invite Someone", asked("!inv Someone"))
        assertNull(asked("!inv a;b"))
        assertNull(asked("warp"))
        assertNull(asked("!op Stranger"))
    }

    @Test
    fun `rules as you type them`() {
        val alert = Rule.parse("""/^(\w+) is ready/ > alert &a$1 now! in "The Park"""") ?: error("not read")
        assertEquals(listOf(Action.ALERT, "The Park"), listOf(alert.action, alert.where))
        assertEquals("§aForge now!", alert.read("Forge is ready", "The Park", ""))
        assertNull(alert.read("Forge is ready", "Hub", "Village"))
        assertEquals("", Rule.parse("slain BY > hide")?.read("You were slain by a Goblin", "", ""))
        assertNull(Rule.parse("something > explode"))
        assertNull(Rule.parse("something > text"))
    }

    @Test
    fun `pictures come from known hosts only`() {
        val hosts = "i.imgur.com, cdn.discordapp.com"
        assertTrue(Main.isPicture("https://i.imgur.com/a.png", hosts))
        assertTrue(Main.isPicture("https://cdn.discordapp.com/x/a.jpg?ex=1", hosts))
        for (url in listOf(
            "https://evil.example/a.png",
            "https://i.imgur.com@evil.example/a.png",
            "https://i.imgur.com:8080/a.png",
            "https://i.imgur.com/a",
        )) {
            assertFalse(Main.isPicture(url, hosts), url)
        }
    }
}
