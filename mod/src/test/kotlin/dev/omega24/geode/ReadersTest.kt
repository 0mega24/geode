package dev.omega24.geode

import dev.omega24.geode.game.ActionBar
import dev.omega24.geode.game.ActionBar.Amount
import dev.omega24.geode.game.ActionBar.Skill
import dev.omega24.geode.game.Place
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.SidebarLine
import dev.omega24.geode.game.SidebarLine.Kind
import dev.omega24.geode.game.Skills
import dev.omega24.geode.game.TabList
import dev.omega24.geode.game.TabList.Commission
import dev.omega24.geode.hud.Theme
import kotlin.test.Test
import kotlin.test.assertEquals

class ReadersTest {
    @Test
    fun `reads the action bar`() {
        assertEquals(
            ActionBar(Amount(1992, 2400), 318, Amount(844, 1170)),
            ActionBar.read("§c1,992/2,400❤     §a318§a❈ Defense     §b844/1,170✎ Mana"),
        )
        // Absorption goes over the maximum, and the wand adds what it will heal.
        assertEquals(1f, ActionBar.read("§62,900/2,400❤+§c120▅").health?.share)
        assertEquals(Skill("274.4", "Mining", 62.1f), ActionBar.read("§3+274.4 Mining (62.1%)").skill)
        assertEquals(50f, ActionBar.read("§3+10 Farming (1,000,000/2M)").skill?.percent)
        assertEquals(
            listOf("§b-50 Mana (§6Instant Transmission§b)"),
            ActionBar.read("§c1/1❤     §b-50 Mana (§6Instant Transmission§b)").notes,
        )
    }

    @Test
    fun `reads what Hypixel really sends`() {
        val bar = ActionBar.read("§65,635/5,260\uE010     §a300\uE008     §b607/610\uE003     §4105/105\uE028     ")
        assertEquals(ActionBar(Amount(5635, 5260), 300, Amount(607, 610)), bar)
        val area = ActionBar.read("§65,635/5,260\uE010     §7\uE067 §bUpper Mines     §b-50 Mana (§6Maniac Miner§b)")
        assertEquals(emptyList(), area.rest)
        assertEquals(listOf("§b-50 Mana (§6Maniac Miner§b)"), area.notes)
        val deep = ActionBar.read("§65,635/5,260\uE010     §4111/130\uE028     §9Pressure: \uE01B40%")
        assertEquals(Amount(111, 130), deep.vitality)
        assertEquals(40, deep.pressure)
        assertEquals(emptyList(), deep.rest)
        assertEquals(listOf("§21,250/3k Drill Fuel"), ActionBar.read("§21,250/3k Drill Fuel     §a300\uE008").notes)
        assertEquals(Kind.AREA, SidebarLine.read(listOf("SKYBLOCK ♲", " §7\uE067 §bForge Basin"))[1].kind)
        assertEquals("Forge Basin", Place.read(listOf(" \uE067 Forge Basin"), emptyList()).area)
    }

    @Test
    fun `sorts the sidebar lines`() {
        val lines =
            listOf(
                "§e§lSKYBLOCK" to Kind.TITLE,
                "§712/26/26 §8m123AB" to Kind.LOBBY,
                " " to Kind.BLANK,
                " §fLate Winter 16th" to Kind.DATE,
                " §710:50pm §b☽" to Kind.TIME,
                " §5ф §dWyld Woods" to Kind.AREA,
                "§fPiggy: §61,234,567.8 §e(+5)" to Kind.PURSE,
                "Bits: §b26,923" to Kind.BITS,
                "Heat: §c♨ 12" to Kind.PAIR,
                "§fObjective" to Kind.OBJECTIVE,
                "§eMine some coal" to Kind.OBJECTIVE,
                "" to Kind.BLANK,
                "Something else" to Kind.UNKNOWN,
                "§ewww.hypixel.net" to Kind.ADDRESS,
            )
        val read = SidebarLine.read(lines.map { it.first })
        assertEquals(lines.map { it.second }, read.map { it.kind })
        assertEquals("1,234,567.8", read[6].value)
        assertEquals("10:50pm", read[4].value)
    }

    @Test
    fun `reads the rarity from the lore`() {
        assertEquals(Rarity.MYTHIC, Rarity.read("a MYTHIC DRILL a"))
        assertEquals(Rarity.UNCOMMON, Rarity.read("UNCOMMON"))
        assertEquals(Rarity.SPECIAL, Rarity.read("VERY SPECIAL HATCESSORY"))
        assertEquals(Rarity.ULTIMATE, Rarity.read("ULTIMATE COSMETIC"))
        assertEquals(null, Rarity.read("Grants RARE drops"))
    }

    @Test
    fun `theme colours have alpha at the end`() {
        assertEquals(0x70121216, Theme.parse("#12121670"))
        assertEquals("#12121670", Theme.write(0x70121216))
        assertEquals(0xFFFFB84D.toInt(), Theme.parse("#FFB84D"))
        assertEquals(null, Theme.parse("orange"))
    }

    @Test
    fun `reads the tab list as Hypixel sends it`() {
        val tab =
            TabList.read(
                listOf(
                    "         §aPlayers §f(21)",
                    "§8[§b209§8] §bMe §7♲",
                    "§8[§4480§8] §6Other ♫",
                    "and 3 other players...",
                    "         §aPlayers §f(21)",
                    "§8[§966§8] §bThird",
                    "",
                    "               §3Info",
                    "§bArea: §7Hub",
                    " Server: §8m1",
                    " Gems: §a24.8k",
                    "",
                    "§9Commissions:",
                    " §fRuby Collector: §e64.5%",
                    " §fHard Stone: §aDONE",
                    "",
                    " §fOther: §e5%",
                    "               §3Info",
                    "§bMinions: §f19§7/§f19",
                    " §f2x Snow XI §7[§aACTIVE§7]",
                    "§eSkills:",
                    " §fForaging 54: §a100%",
                    "§aShard Traps",
                    " Trap 1: Empty",
                ),
            )
        assertEquals(listOf(Commission("Ruby Collector", 64.5f), Commission("Hard Stone", 100f)), tab.commissions)
        assertEquals("21/26", tab.lobby("Hub"))
        assertEquals("21/24", tab.lobby("Crystal Hollows"))
        assertEquals("24.8k", tab.info("Gems"))
        assertEquals("§f19§7/§f19", tab.section("Minions")?.value)
        assertEquals(1, tab.section("Shard Traps")?.lines?.size)
        assertEquals(54, tab.skillLevel("Foraging"))
        val players = tab.groups.single().players
        assertEquals(listOf("§b209", "§4480", "§966"), players.map { it.level })
        assertEquals("Me", players[0].name)
        val coop = TabList.read(listOf("  Coop (2)", "Friend (Offline 4h)", "   Info", "Area: Hub"))
        assertEquals(
            "4h",
            coop.groups
                .single()
                .players
                .single()
                .note,
        )
        assertEquals("", coop.lobby("Private Island"))
    }

    @Test
    fun `counts skill levels past the cap`() {
        // Level 60 needs 111,672,425 XP and level 61 another 7,600,000.
        assertEquals(60, Skills.at(111_672_425.0).level)
        val mining = Skills.read(ActionBar.read("+79 Mining (125,894,538/0)").skill!!, 60)!!
        assertEquals(61, mining.level)
        assertEquals(80.8f, mining.percent, 0.1f)
        // Foraging stops at 54 until it is unlocked further, but the percent goes on.
        val foraging = Skills.read(ActionBar.read("+39.6 Foraging (146.33%)").skill!!, 54)!!
        assertEquals(55, foraging.level)
        assertEquals(Skills.Level(33, 79.6f, false), Skills.read(Skill("1", "Farming", 79.6f), 33))
        // The step after level 70 is still 13.6M; from there on the steps grow twice as fast.
        val at70 = 111_672_425.0 + (1..10).sumOf { 7_000_000.0 + 600_000 * it }
        assertEquals(70, Skills.at(at70).level)
        assertEquals(70, Skills.at(at70 + 13_500_000).level)
        assertEquals(71, Skills.at(at70 + 13_600_000).level)
    }

    @Test
    fun `knows the lines of slayer quests and contests`() {
        val lines = listOf("title", "Slayer Quest", "Sven Packmaster III", "(120/1.2k) Combat XP", "5/20 Kills") +
            listOf("Boss slain!", "Agatha's Contest 12m3s", "Collected 120", "COMMON with 450")
        assertEquals(List(8) { Kind.EVENT }, SidebarLine.read(lines).drop(1).map { it.kind })
        val rest =
            ActionBar.read("§c1/1\uE010     §cNOT ENOUGH MANA     §3+6 SkyBlock XP (Attribute Levels) (29/100)").rest
        assertEquals(emptyList(), rest)
    }
}
