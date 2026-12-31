package dev.omega24.geode

import dev.omega24.geode.module.chat.Compact
import dev.omega24.geode.module.chat.Loot
import dev.omega24.geode.module.chat.Show
import dev.omega24.geode.module.chat.Topic
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

/** All lines are from recorded chat. */
class CompactTest {
    private fun read(vararg lines: String) = Compact().let { c -> lines.map { said(c.read(it)) } }

    /** What you see; [AGAIN] stands before a line that takes the place of the one before. */
    private fun said(result: Compact.Result?) = when (result) {
        null -> null
        is Compact.Hide -> HIDE
        is Compact.Short -> result.text
        is Compact.Own -> result.line.text
        is Compact.Sum -> (if (result.isAgain) AGAIN else "") + result.line.text
    }

    @TestFactory
    fun `lines that say little get short`() = table(
        Case(
            "the stash",
            listOf(
                "§f                 §7You have §31,361 §7materials stashed away!",
                "§f               §8(This totals 2 types of materials stashed!)",
                "§f                §3§l>>> §3§lCLICK HERE§b to pick them up! §3§l<<<",
            ),
            listOf("§eStash§8: §fmaterials §7x1,361 §8- §bpick up", HIDE, HIDE),
        ),
        Case(
            "the buff of the day",
            listOf("§bNew day! §eYour §2Lottery §ebuff changed!", "§eNew buff§r: §fGain §6+50 Mangrove Fortune§f."),
            listOf(HIDE, "§2Lottery§8: §fGain +50 Mangrove Fortune"),
        ),
        Case(
            "a fire sale",
            listOf(
                "§6§k§lA§r §c§lFIRE SALE §r§6§k§lA\n§c♨ §eSelling multiple items for a limited time!\n" +
                    "§c   ♨ §6Tactical Canine Wolf Skin §e(§a1,320 left§e)§c\n" +
                    "§c   ♨ §4Tactical Wolfhound Helmet Skin §e(§a4,654 left§e)§c\n" +
                    "§c♨ §a§l[WARP] §eTo §dElizabeth §ein the next §c2d 10h 29m §eto grab yours!",
            ),
            listOf(
                "§cFire sale§8: §4Tactical Wolfhound Helmet Skin§8, §6Tactical Canine Wolf Skin " +
                    "§8- §72d 10h 29m §8- §bwarp",
            ),
        ),
        Case(
            "a phone that rings",
            listOf("§e✆ RING... ", "§e✆ RING... RING... ", "§e✆ RING... RING... RING... "),
            List(3) { "§e✆ Ringing" },
        ),
        Case("an ad", listOf(AD), listOf(HIDE)),
        Case("sacks", listOf(SACKS), listOf(SACKS)),
        Case(
            "people",
            listOf("§8[§b201§8] §b[MVP§c+§b] Stranger§f: You have 5 materials stashed away!"),
            listOf(null),
        ),
        Case("a drop", listOf("§6§lRARE DROP! §9Goblin Omelette §b(+212% ✯ Magic Find)"), listOf(null)),
        Case(
            "a commission",
            listOf("§a§lTREASURE HOARDER PUNCHER §eCommission Complete! Visit the King to claim your rewards!"),
            listOf(null),
        ),
    ) { lines -> read(*lines.toTypedArray()) }

    @Test
    fun `each topic can be whole or gone`() {
        assertEquals(null, said(Compact { Show.FULL }.read(AD)))
        assertEquals(HIDE, said(Compact { if (it == Topic.SACKS) Show.HIDDEN else it.default }.read(SACKS)))
    }

    private val divider = "§e§l" + "▬".repeat(64)
    private val doubled = "§a§lSERENDIPITOUS! §2Your Crystal Serendipity attribute doubled your rewards!"

    private fun chest(vararg things: String) =
        listOf(divider, "  §6§lCHEST LOCKPICKED ", "  §a§lREWARDS", *things, divider)

    private val first = chest(
        "    §f\uE008 Rough Amethyst Gemstone §8x16",
        "    §a\uE008 Flawed Amethyst Gemstone",
        "    §aSludge Juice §8x25",
        "    §dGemstone Powder §8x1,056",
    )
    private val second = chest("    §f\uE008 Rough Amethyst Gemstone §8x48", "    §aSludge Juice §8x5")

    private val small = "§6Chest§8: §aSludge Juice §7x5§8, §fRough Amethyst §7x48"

    @Test
    fun `a chest is one line with its rare things first`() {
        val lines = read("§aYou uncovered a treasure chest!", *first.toTypedArray(), *second.toTypedArray())
        assertEquals(
            listOf(
                "§6Chest§8: §aSludge Juice §7x25§8, §aFlawed Amethyst§8, §fGem Powder §7x1,056§8, §fRough Amethyst §7x16",
                "§6Chest§8: §aSludge Juice §7x5§8, §fRough Amethyst §7x48",
            ),
            lines.filter { it != HIDE },
        )
        // The doubled rewards may be told before or after the divider.
        val inside = read(*second.dropLast(1).toTypedArray(), doubled, divider).last { it != HIDE }
        assertEquals("$small §8- §2doubled", inside)
        val after = read(*second.toTypedArray(), doubled).last()
        assertEquals("$AGAIN$small §8- §2doubled", after)
    }

    @Test
    fun `chests add up while you dig when you want it`() {
        val lines = Compact({ true }).let { (first + second).map { line -> said(it.read(line)) } }.filter { it != HIDE }
        val sum = "§6Chests §7x2§8: §aSludge Juice §7x30§8, §aFlawed Amethyst§8, " +
            "§fGem Powder §7x1,056§8, §fRough Amethyst §7x64"
        assertEquals(AGAIN + sum, lines.last())
        assertEquals(2, lines.size)
    }

    @Test
    fun `the old lines of a chest and rewards of other things stay`() {
        val old = Compact { if (it == Topic.CHESTS) Show.FULL else it.default }
        assertEquals(first.drop(1).dropLast(1).map { null }, first.drop(1).dropLast(1).map(old::read))
        val gift = arrayOf("    §7§fWhite Gift §8x3", "    §7§8+§610,000 Coins", "§a§l                 REWARDS")
        assertEquals(listOf(null, null, null), read(*gift))
        assertEquals(listOf(null, null, null), read(*first.toTypedArray(), *gift).takeLast(3))
    }

    /** Whole blocks as Hypixel sends them, with their empty lines; the numbers are made up. */
    @TestFactory
    fun `one chest is one, and other rewards stay`() = table(
        Case(
            "a chest with its empty line",
            listOf(
                divider,
                "  §6§lCHEST LOCKPICKED ",
                "",
                "  §a§lREWARDS",
                "    §f\ue003 Rough Topaz Gemstone §8x12",
                divider,
            ),
            List(5) { HIDE } + "§6Chest§8: §fRough Topaz §7x12",
        ),
        Case(
            "a milestone",
            listOf(
                "§3§l" + "▬".repeat(64),
                " ",
                "§f                         §6§lBESTIARY MILESTONE",
                "§f                                 §8XI§8➡§e§eXII",
                " ",
                "§f                                  §6§lREWARDS",
                "§f                      §8+§320,000 §7Combat Experience",
                " ",
                "§3§l" + "▬".repeat(64),
            ),
            listOf(HIDE, HIDE, null, null, HIDE, null, null, HIDE, HIDE),
        ),
        Case(
            "a level up",
            listOf(
                "§3§l" + "▬".repeat(64),
                "  §b§lSKILL LEVEL UP §3Combat §8XI➜§3XII",
                "",
                "  §a§lREWARDS",
                "   §eWarrior XII",
                "   §7§8+§65,000 Coins",
                "§3§l" + "▬".repeat(64),
            ),
            listOf(HIDE, null, HIDE, null, null, null, HIDE),
        ),
    ) { lines -> Compact({ true }).let { lines.map { line -> said(it.read(line)) } } }

    @Test
    fun `no reward vanishes when the divider does not come`() {
        var now = 0L
        val cut = second.dropLast(1)

        fun loot(adds: Boolean = false, lines: List<String> = cut) =
            Loot { now }.also { loot -> lines.forEach { loot.read(it, adds) } }
        // Nothing while more may come, then the line once.
        val slow = loot()
        assertEquals(null, slow.late())
        now += 1001
        assertEquals(small, said(slow.late()))
        assertEquals(null, slow.late())
        // Another line, a new chest and another world do not wait. The other line stays.
        val other = loot()
        assertEquals(null, other.read("§cThere are blocks in the way!", false))
        assertEquals(small, other.late()?.line?.text)
        val next = loot(lines = cut + first.drop(1))
        assertEquals(small, next.late()?.line?.text)
        assertEquals(null, next.late())
        assertEquals(small, loot().late(isOver = true)?.line?.text)
        // Rewards that come after the other line are not hidden.
        assertEquals(null, loot(lines = cut + "§cThere are blocks in the way!").read("    §aOil Barrel", false))
        // Doubled is told in the same line, also when that one is late.
        val twice = loot(lines = cut + "§cThere are blocks in the way!")
        assertEquals("$small §8- §2doubled", said(twice.read(doubled, false)))
        assertEquals(null, twice.late())
        // One sum has the things of both, whether the first was told or not.
        val sum = loot(adds = true, lines = cut + second.drop(1).dropLast(1))
        val both = "§6Chests §7x2§8: §aSludge Juice §7x10§8, §fRough Amethyst §7x96"
        assertEquals(both, said(sum.read(divider, true)))
        assertEquals(null, sum.late())
        // A head without a thing says nothing.
        assertEquals(null, loot(lines = second.take(3)).late(isOver = true))
    }

    private companion object {
        const val HIDE = "hidden"
        const val AGAIN = "again: "
        const val AD = "§6§lHOLIDAYS! §bTemporarily earn §a30% §bmore skill AND dungeon experience!"
        const val SACKS = "§6[Sacks] §a+1,345§e items§e, §c-1,280§e items§e.§8 (Last 11s.)"
    }
}
