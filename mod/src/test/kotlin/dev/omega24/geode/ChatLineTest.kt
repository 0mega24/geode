package dev.omega24.geode

import dev.omega24.geode.hud.About
import dev.omega24.geode.hud.ChatLine
import dev.omega24.geode.hud.ChatLines
import dev.omega24.geode.hud.Thing
import org.junit.jupiter.api.TestFactory

class ChatLineTest {
    /** All are as Hypixel writes them, in chat, in a hover text or in a menu. */
    @TestFactory
    fun `a thing is read in each way that it is written`() = table(
        "§2381 ᠅ Mithril Powder" gives "§fMithril Powder §7x381",
        "§8+§325,000 Mining Experience" gives "§f+25,000 Mining XP",
        "§a1,000 Fishing Skill Exp" gives "§f+1,000 Fishing XP",
        "§8- §3+7.5k Mining Exp" gives "§f+7.5k Mining XP",
        "§8+§357.9 Mage Experience" gives "§f+58 Mage XP",
        "§8+§3500 Experience" gives "§f+500 XP",
        "§8+§fEnchanted Book (§dFlowstate I§f)" gives "§dFlowstate I",
        "§8+§aDwarven O's Ore Oats" gives "§aDwarven O's Ore Oats",
        "an §9Enchanted Mithril" gives "§9Enchanted Mithril",
        "§a\uE010 Flawed Ruby Gemstone §8x11" gives "§aFlawed Ruby §7x11",
        "§a5x §aRusty Coin" gives "§aRusty Coin §7x5",
        "§2Forest Essence§8 x4" gives "§fForest Essence §7x4",
    ) { Thing.read(it)?.text }

    private val minions = ChatLine(
        About.MINION,
        "Minion",
        listOf(Thing("Revenant I", count = 2), Thing("Snow XI")),
        apart = true,
    )
    private val chests =
        ChatLine(About.CHEST, "Chests", listOf(Thing("Oil Barrel", 'a'), Thing("Control Switch", '9')), 3)

    @TestFactory
    fun `things that belong together stand as you want it`() = table(
        Case(
            "auto",
            ChatLines.Together.FITS,
            listOf(
                "§3§lMinion§8: §fRevenant I §7x2\n§3§lMinion§8: §fSnow XI",
                "§6§lChests §7x3§8: §9Control Switch§8, §aOil Barrel",
            ),
        ),
        Case(
            "one line",
            ChatLines.Together.ONE,
            listOf(
                "§3§lMinion§8: §fRevenant I §7x2§8, §fSnow XI",
                "§6§lChests §7x3§8: §9Control Switch§8, §aOil Barrel",
            ),
        ),
        Case(
            "separate",
            ChatLines.Together.EACH,
            listOf(
                "§3§lMinion§8: §fRevenant I §7x2\n§3§lMinion§8: §fSnow XI",
                "§6§lChests §7x3§8: §9Control Switch\n§6§lChests§8: §aOil Barrel",
            ),
        ),
    ) { way ->
        ChatLines.together = way
        try {
            listOf(minions.text, chests.text)
        } finally {
            ChatLines.together = ChatLines.Together.FITS
        }
    }

    /** The rare ones stay in the line, and what is cut stands in the hover: each thing once. */
    @TestFactory
    fun `a long line keeps the rare things and has the rest on hover`() = table(
        Case("twenty kinds", 20, 20),
        Case("one", 1, 1),
    ) { kinds ->
        val things = (1..kinds).map { Thing("Rough Gem Number $it", if (it == kinds) '6' else 'f', it.toLong() + 1) }
        val line = ChatLine(About.CHEST, "Chest", things)
        check(line.text.startsWith("§6§lChest§8: §6Rough Gem Number $kinds "))
        check((kinds == 1) == line.rest.isEmpty())
        things.count { thing ->
            (line.text.split("§8, ", "§8: ") + line.rest.split("\n")).count { it == thing.text } == 1
        }
    }
}
