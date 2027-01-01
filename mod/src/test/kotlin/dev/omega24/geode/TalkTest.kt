package dev.omega24.geode

import dev.omega24.geode.data.Coordinates
import dev.omega24.geode.game.Channel
import dev.omega24.geode.game.ChatSource
import dev.omega24.geode.game.PlayerChat
import dev.omega24.geode.game.without
import dev.omega24.geode.module.chat.Names
import dev.omega24.geode.module.links.Main
import dev.omega24.geode.module.party.Asked
import dev.omega24.geode.module.party.Flood
import dev.omega24.geode.module.rules.Action
import dev.omega24.geode.module.rules.Hidden
import dev.omega24.geode.module.rules.OwnTabs
import dev.omega24.geode.module.rules.Rule
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

class TalkTest {
    @TestFactory
    fun `people are told apart from hypixel`() = table(
        "[201] [MVP+] Stranger: hello: you" gives Channel.ALL,
        "[201] ♫ [VIP] Stranger ♲: hello: you" gives Channel.ALL,
        "Party > [MVP++] Stranger: hello: you" gives Channel.PARTY,
        "Party > Stranger: hello: you" gives Channel.PARTY,
        "Guild > [VIP+] Stranger [Lead]: hello: you" gives Channel.GUILD,
        "Co-op > Stranger: hello: you" gives Channel.COOP,
        "From [MVP+] Stranger: hello: you" gives Channel.PRIVATE,
        "Purse: 12" gives null,
        "[NPC] Jacob: hello" gives null,
        "[Sacks] +3 items: x" gives null,
        "Event: Raffle" gives null,
    ) { line ->
        val talk = PlayerChat.read(line)
        if (talk != null) assertEquals("Stranger" to "hello: you", talk.name to talk.text)
        talk?.channel
    }

    /** What to do with ranks, levels and channels. */
    @TestFactory
    fun `parts of a name go and its colour stays`() = table(
        Triple("full", true, "full") gives LINE,
        Triple("colour", true, "full") gives "§9Party §8> §8[§b201§8] §bStranger§f: [VIP] is what I say",
        Triple("colour", false, "short") gives "§9P §8> §8§bStranger§f: [VIP] is what I say",
    ) { (ranks, levels, channels) ->
        Component.literal(LINE).without(Names.extra(LINE, ranks, levels, channels)).string
    }

    @TestFactory
    fun `coordinates in the shapes that mods write`() = table(
        "x: -12, y: 70, z: 345" gives THERE,
        "x: -12, y: 70, z: 345 | Mines of Divan" gives THERE,
        "x:-12 y:70 z:345" gives THERE,
        "-12 70 345" gives THERE,
        "-12, 70, 345" gives THERE,
        "(-12/70/345)" gives THERE,
        "X: -12.4 Y: 70.0 Z: 345.9" gives THERE,
        "x=-12, y=70, z=345" gives THERE,
        Coordinates.write(THERE) gives THERE,
        "I have 3 4 5 of them" gives null,
        "x: 1, y: 999, z: 3" gives null,
        "10 20" gives null,
        rule = Coordinates::read,
    )

    @TestFactory
    fun `a ping keeps its word`() = table(
        "x: 1, y: 70, z: -3 look here" gives "look here",
        "x: 1, y: 70, z: -3 | Mines of Divan" gives "Mines of Divan",
        "x: 1, y: 70, z: -3" gives null,
        rule = Coordinates::note,
    )

    /** Each is a player, the place and the second. The rules of ChatCoordDetector in waypointer. */
    @TestFactory
    fun `nobody floods you with places`() = table(
        Case("the same again", listOf("Digger 1 0", "Digger 1 14", "Digger 1 16"), listOf(true, false, true)),
        Case("another place or player", listOf("Digger 1 0", "Digger 2 1", "Friend 1 1"), listOf(true, true, true)),
        Case("five in half a minute", List(6) { "Digger $it $it" } + "Digger 9 30", List(5) { true } + false + true),
    ) { lines ->
        val flood = Flood()
        lines.map { line ->
            val (name, x, second) = line.split(' ')
            flood.lets(name, BlockPos(x.toInt(), 70, 0), second.toLong() * 1000)
        }
    }

    @TestFactory
    fun `party words become commands and nothing else does`() = table(
        "!warp" gives "p warp",
        "!ptme" gives "p transfer Stranger",
        "!inv Someone" gives "p invite Someone",
        "!inv a;b" gives null,
        "warp" gives null,
        "!op Stranger" gives null,
    ) { Asked.read(PlayerChat(Channel.PARTY, "Stranger", it))?.command }

    @Test
    fun `a rule is read as you type it`() {
        val rule = Rule.parse(ALERT)!!
        assertEquals(Action.ALERT to "The Park", rule.action to rule.where)
    }

    @TestFactory
    fun `a rule holds for its lines in its place`() = table(
        Triple(ALERT, "Forge is ready", "The Park") gives "§aForge now!",
        Triple(ALERT, "Forge is ready", "Hub") gives null,
        Triple("slain BY > hide", "You were slain by a Goblin", "") gives "",
        Triple("something > explode", "something", "") gives null,
        Triple("something > text", "something", "") gives null,
        Triple("""Boop > note in "Dungeon Hub"""", "Boop", "Hub") gives null,
        Triple("""Boop > note in "Dungeon Hub"""", "Boop", "Dungeon Hub") gives "",
        Triple("* > hide from guild", "Guild > Somebody joined.", "") gives "",
        Triple("* > hide from guild", "Party > [MVP+] Somebody: hello", "") gives null,
        Triple("""hello > note §aHi from guild in "Hub"""", "G > Somebody: Hello", "Hub") gives "§aHi",
        Triple("* > hide from mods", "Guild > Somebody joined.", "") gives null,
        Triple("* > hide", "Guild > Somebody joined.", "") gives null,
    ) { (rule, line, island) -> Rule.parse(rule)?.read(line, island, "") }

    /** The lines are those of `data/values/chat.json`. */
    @TestFactory
    fun `each line comes from somewhere`() = table(
        "Party > [MVP+] Somebody: peee" gives ChatSource.PARTY,
        "G > Somebody: hello" gives ChatSource.GUILD,
        "Officer > Somebody: hello" gives ChatSource.GUILD,
        "Co-op > Somebody: hello" gives ChatSource.COOP,
        "From [MVP+] Somebody: hello" gives ChatSource.PRIVATE,
        "To Somebody: hello" gives ChatSource.PRIVATE,
        "[58] Somebody: haiiiii" gives ChatSource.PUBLIC,
        "[NPC] Professor Robot: You've brought me all of the components!" gives ChatSource.NPC,
        "☠ You were killed by Zealot." gives ChatSource.SERVER,
        "From stone to gold" gives ChatSource.SERVER,
        rule = ChatSource::of,
    )

    @TestFactory
    fun `the list in the settings hides by text and source`() = table(
        ("wave guild" to "Guild > Somebody: a WAVE to you") gives true,
        ("wave guild" to "Party > Somebody: a wave to you") gives false,
        ("wave any" to "Party > Somebody: a wave to you") gives true,
        ("wave" to "Party > Somebody: a wave to you") gives true,
        ("coal party, * npc" to "[NPC] Professor Robot: You've brought me all of the components!") gives true,
        ("*" to "a * in the text") gives false,
    ) { (rows, line) -> Hidden().has(rows, line) }

    @Test
    fun `the lines of mods are hidden where they are shown`() {
        assertEquals(listOf("tick", "*", "wave"), Hidden.ofMods("tick mods, * mods, wave, * guild, *"))
    }

    /** `Name = words source > /command`: which of these lines it has, and where your words go. */
    @TestFactory
    fun `a tab of your own has the lines of its rule`() = table(
        "Trades = /lowball|selling/ public > /ac" gives "Trades to ac: 0",
        "Trades = SELLING" gives "Trades to null: 0 1",
        "Guild waves = wave guild > /gc" gives "Guild waves to gc: 2",
        "Helpers = * npc" gives "Helpers to null: 3",
        "A = wave, B = selling party > /msg Somebody" gives "A to null: 2; B to msg Somebody: 1",
        "All = *" gives "",
        "G = /^Guild > /" gives "G to null: 2",
        "G = /^Guild > / guild" gives "G to null: 2",
        "G = /^Guild > / > /gc" gives "G to gc: 2",
        "G = /^Guild > / guild > /gc" gives "G to gc: 2",
        "G = * guild > /1" gives "G to null: ",
        "Broken = /(/" gives "",
        "Nothing =" gives "",
    ) { rows ->
        OwnTabs().read(rows).joinToString("; ") { tab ->
            val has = SAID.indices.filter { tab.has(ChatSource.of(SAID[it]), SAID[it]) }
            "${tab.title} to ${tab.writes}: ${has.joinToString(" ")}"
        }
    }

    @TestFactory
    fun `pictures come from known hosts only`() = table(
        "https://i.imgur.com/a.png" gives true,
        "https://cdn.discordapp.com/x/a.jpg?ex=1" gives true,
        "https://evil.example/a.png" gives false,
        "https://i.imgur.com@evil.example/a.png" gives false,
        "https://i.imgur.com:8080/a.png" gives false,
        "https://i.imgur.com/a" gives false,
    ) { Main.isPicture(it, "i.imgur.com, cdn.discordapp.com") }

    private companion object {
        const val LINE = "§9Party §8> §8[§b201§8] §b[MVP§c+§b] Stranger§f: [VIP] is what I say"
        const val ALERT = """/^(\w+) is ready/ > alert &a$1 now! in "The Park""""
        val THERE = BlockPos(-12, 70, 345)
        val SAID = listOf(
            "[58] Somebody: selling a boat",
            "Party > Somebody: selling a boat",
            "Guild > Somebody: a WAVE to you",
            "[NPC] Somebody: hello",
        )
    }
}
