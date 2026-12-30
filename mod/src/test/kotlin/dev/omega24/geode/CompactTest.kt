package dev.omega24.geode

import dev.omega24.geode.module.chat.Compact
import dev.omega24.geode.module.chat.Compact.Hide
import dev.omega24.geode.module.chat.Compact.Short
import dev.omega24.geode.module.chat.Loot
import dev.omega24.geode.module.chat.Show
import dev.omega24.geode.module.chat.Topic
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

/** All lines are from recorded chat. */
class CompactTest {
    private fun read(vararg lines: String) = Compact().let { c -> lines.map(c::read) }

    @TestFactory
    fun `lines that say little get short`() = table(
        Case(
            "the stash",
            listOf(
                "§f                 §7You have §31,361 §7materials stashed away!",
                "§f               §8(This totals 2 types of materials stashed!)",
                "§f                §3§l>>> §3§lCLICK HERE§b to pick them up! §3§l<<<",
            ),
            listOf(Short("§7Stash: §31,361 materials §8- §bpick up"), Hide, Hide),
        ),
        Case(
            "the buff of the day",
            listOf("§bNew day! §eYour §2Lottery §ebuff changed!", "§eNew buff§r: §fGain §6+50 Mangrove Fortune§f."),
            listOf(Hide, Short("§2Lottery: §fGain +50 Mangrove Fortune")),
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
                Short(
                    "§cFire sale: §6Tactical Canine Wolf Skin§7, §4Tactical Wolfhound Helmet Skin " +
                        "§8- §72d 10h 29m §8- §awarp",
                ),
            ),
        ),
        Case(
            "a phone that rings",
            listOf("§e✆ RING... ", "§e✆ RING... RING... ", "§e✆ RING... RING... RING... "),
            List(3) { Short("§e✆ Ringing") },
        ),
        Case("an ad", listOf(AD), listOf(Hide)),
        Case("sacks", listOf(SACKS), listOf(Short(SACKS))),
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
        assertEquals(null, Compact { Show.FULL }.read(AD))
        assertEquals(Hide, Compact { if (it == Topic.SACKS) Show.HIDDEN else it.default }.read(SACKS))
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

    @Test
    fun `a chest is one line with its rare things first`() {
        val lines = read("§aYou uncovered a treasure chest!", *first.toTypedArray(), *second.toTypedArray())
        assertEquals(
            listOf(
                "§6Chest§8: §aFlawed Amethyst§8, §a25 Sludge Juice§8, §716 Rough Amethyst§8, §71,056 Gem Powder",
                "§6Chest§8: §a5 Sludge Juice§8, §748 Rough Amethyst",
            ).map { Compact.Chest(it, isAgain = false) },
            lines.filter { it != Hide },
        )
        // The doubled rewards may be told before or after the divider.
        val inside = read(*second.dropLast(1).toTypedArray(), doubled, divider).last { it != Hide }
        assertEquals(Compact.Chest("§6Chest§8: §a5 Sludge Juice§8, §748 Rough Amethyst §2doubled", false), inside)
        val after = read(*second.toTypedArray(), doubled).last()
        assertEquals(Compact.Chest("§6Chest§8: §a5 Sludge Juice§8, §748 Rough Amethyst §2doubled", true), after)
    }

    @Test
    fun `chests add up while you dig when you want it`() {
        val lines = Compact({ true }).let { (first + second).map(it::read) }.filter { it != Hide }
        val sum = "§62 chests§8: §aFlawed Amethyst§8, §a30 Sludge Juice§8, §764 Rough Amethyst§8, §71,056 Gem Powder"
        assertEquals(Compact.Chest(sum, isAgain = true), lines.last())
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
    fun `a block about something else stays`() = table(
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
            listOf(Hide, Hide, null, null, Hide, null, null, Hide, Hide),
        ),
    ) { lines -> read(*lines.toTypedArray()) }

    @TestFactory
    fun `one chest is one, and a level up is none`() = stillWrong(
        "geode-play.43",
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
            List(5) { Hide } + Compact.Chest("§6Chest§8: §712 Rough Topaz", isAgain = false),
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
            listOf(Hide, null, Hide, null, null, null, Hide),
        ),
    ) { lines -> Compact({ true }).let { lines.map(it::read) } }

    @Test
    fun `no reward vanishes when the divider does not come`() {
        var now = 0L
        val cut = second.dropLast(1)
        val line = "§6Chest§8: §a5 Sludge Juice§8, §748 Rough Amethyst"

        fun loot(adds: Boolean = false, lines: List<String> = cut) =
            Loot { now }.also { loot -> lines.forEach { loot.read(it, adds) } }
        // Nothing while more may come, then the line once.
        val slow = loot()
        assertEquals(null, slow.late())
        now += 1001
        assertEquals(Compact.Chest(line, isAgain = false), slow.late())
        assertEquals(null, slow.late())
        // Another line, a new chest and another world do not wait. The other line stays.
        val other = loot()
        assertEquals(null, other.read("§cThere are blocks in the way!", false))
        assertEquals(line, other.late()?.text)
        val next = loot(lines = cut + first.drop(1))
        assertEquals(line, next.late()?.text)
        assertEquals(null, next.late())
        assertEquals(line, loot().late(isOver = true)?.text)
        // Rewards that come after the other line are not hidden.
        assertEquals(null, loot(lines = cut + "§cThere are blocks in the way!").read("    §aOil Barrel", false))
        // Doubled is told in the same line, also when that one is late.
        val twice = loot(lines = cut + "§cThere are blocks in the way!")
        assertEquals(Compact.Chest("$line §2doubled", isAgain = false), twice.read(doubled, false))
        assertEquals(null, twice.late())
        // One sum has the things of both, whether the first was told or not.
        val sum = loot(adds = true, lines = cut + second.drop(1).dropLast(1))
        val both = "§62 chests§8: §a10 Sludge Juice§8, §796 Rough Amethyst"
        assertEquals(Compact.Chest(both, isAgain = false), sum.read(divider, true))
        assertEquals(null, sum.late())
        // A head without a thing says nothing.
        assertEquals(null, loot(lines = second.take(3)).late(isOver = true))
    }

    private companion object {
        const val AD = "§6§lHOLIDAYS! §bTemporarily earn §a30% §bmore skill AND dungeon experience!"
        const val SACKS = "§6[Sacks] §a+1,345§e items§e, §c-1,280§e items§e.§8 (Last 11s.)"
    }
}
