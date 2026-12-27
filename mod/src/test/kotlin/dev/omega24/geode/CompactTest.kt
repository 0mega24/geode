package dev.omega24.geode

import dev.omega24.geode.module.chat.Compact
import dev.omega24.geode.module.chat.Compact.Hide
import dev.omega24.geode.module.chat.Compact.Short
import dev.omega24.geode.module.chat.Show
import dev.omega24.geode.module.chat.Topic
import kotlin.test.Test
import kotlin.test.assertEquals

/** All lines are from recorded chat. */
class CompactTest {
    private fun read(vararg lines: String) = Compact().let { c -> lines.map(c::read) }

    @Test
    fun `three lines about the stash become one`() {
        val lines = read(
            "§f                 §7You have §31,361 §7materials stashed away!",
            "§f               §8(This totals 2 types of materials stashed!)",
            "§f                §3§l>>> §3§lCLICK HERE§b to pick them up! §3§l<<<",
        )
        assertEquals(listOf(Short("§7Stash: §31,361 materials §8- §bpick up"), Hide, Hide), lines)
    }

    @Test
    fun `the buff of the day keeps its name`() {
        assertEquals(
            listOf(Hide, Short("§2Lottery: §fGain +50 Mangrove Fortune")),
            read("§bNew day! §eYour §2Lottery §ebuff changed!", "§eNew buff§r: §fGain §6+50 Mangrove Fortune§f."),
        )
    }

    @Test
    fun `a fire sale is one line`() {
        val sale = "§6§k§lA§r §c§lFIRE SALE §r§6§k§lA\n§c♨ §eSelling multiple items for a limited time!\n" +
            "§c   ♨ §6Tactical Canine Wolf Skin §e(§a1,320 left§e)§c\n" +
            "§c   ♨ §4Tactical Wolfhound Helmet Skin §e(§a4,654 left§e)§c\n" +
            "§c♨ §a§l[WARP] §eTo §dElizabeth §ein the next §c2d 10h 29m §eto grab yours!"
        val items = "§6Tactical Canine Wolf Skin§7, §4Tactical Wolfhound Helmet Skin"
        assertEquals(listOf<Compact.Result?>(Short("§cFire sale: $items §8- §72d 10h 29m §8- §awarp")), read(sale))
    }

    @Test
    fun `a phone that rings is always the same line`() {
        val lines = read("§e✆ RING... ", "§e✆ RING... RING... ", "§e✆ RING... RING... RING... ")
        assertEquals(listOf<Compact.Result?>(Short("§e✆ Ringing")), lines.distinct())
    }

    @Test
    fun `each topic can be whole, small or gone`() {
        val ad = "§6§lHOLIDAYS! §bTemporarily earn §a30% §bmore skill AND dungeon experience!"
        val sacks = "§6[Sacks] §a+1,345§e items§e, §c-1,280§e items§e.§8 (Last 11s.)"
        assertEquals(listOf(Hide, Short(sacks)), read(ad, sacks))
        assertEquals(null, Compact { Show.FULL }.read(ad))
        assertEquals(Hide, Compact { if (it == Topic.SACKS) Show.HIDDEN else it.default }.read(sacks))
    }

    @Test
    fun `people and drops stay whole`() {
        val lines = arrayOf(
            "§8[§b201§8] §b[MVP§c+§b] Stranger§f: You have 5 materials stashed away!",
            "§6§lRARE DROP! §9Goblin Omelette §b(+212% ✯ Magic Find)",
            "§a§lTREASURE HOARDER PUNCHER §eCommission Complete! Visit the King to claim your rewards!",
        )
        assertEquals(listOf(null, null, null), read(*lines))
    }
}
