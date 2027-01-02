package dev.omega24.geode

import dev.omega24.geode.game.ActionBar
import dev.omega24.geode.game.ActionBar.NowAndMax
import dev.omega24.geode.game.ActionBar.Skill
import dev.omega24.geode.game.Location
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.SidebarLine
import dev.omega24.geode.game.SidebarLine.SidebarLineKind
import dev.omega24.geode.game.Skills
import dev.omega24.geode.game.TabList
import dev.omega24.geode.game.TabList.Commission
import net.hypixel.data.type.GameType
import net.hypixel.data.type.GameType.SKYBLOCK
import net.hypixel.modapi.packet.impl.clientbound.event.ClientboundLocationPacket
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

/** What Hypixel writes on the action bar, in the sidebar and in the tab list. */
class ReadersTest {
    @TestFactory
    fun `the action bar tells health, defense and mana`() = table(
        "§c1,992/2,400❤     §a318§a❈ Defense     §b844/1,170✎ Mana" gives
            ActionBar(NowAndMax(1992, 2400), 318, NowAndMax(844, 1170)),
        "§65,635/5,260\uE010     §a300\uE008     §b607/610\uE003     §4105/105\uE028     " gives
            ActionBar(NowAndMax(5635, 5260), 300, NowAndMax(607, 610)),
        rule = ActionBar::read,
    )

    @TestFactory
    fun `the action bar tells more than that`() = table(
        // Absorption goes over the maximum, and the wand adds what it will heal.
        Case("absorption", Ask("§62,900/2,400❤+§c120▅") { it.health?.share }, 1f),
        Case("healing", Ask("§c2484/2484❤+§c120▄     §a642§a❈ Defense") { it.healing }, 120),
        Case("no healing", Ask("§c934/1086❤     §a159§a❈ Defense") { it.healing }, null),
        Case("overflow mana", Ask("§b548/548✎ §3200ʬ") { it.mana to it.overflow }, NowAndMax(548, 548) to 200),
        Case("no overflow", Ask("§b562/516✎ Mana") { it.mana to it.overflow }, NowAndMax(562, 516) to 0),
        Case("the time in the Rift", Ask(RIFT) { it.riftTime }, "71m31s"),
        Case("mana in the Rift", Ask(RIFT) { it.mana }, NowAndMax(209, 209)),
        Case("a skill", Ask("§3+274.4 Mining (62.1%)") { it.skill }, Skill("274.4", "Mining", 62.1f)),
        Case("a skill in numbers", Ask("§3+10 Farming (1,000,000/2M)") { it.skill?.percent }, 50f),
        Case("mana spent", Ask("§c1/1❤     $SPENT") { it.notes }, listOf(SPENT)),
        Case("drill fuel", Ask("$FUEL     §a300\uE008") { it.notes }, listOf(FUEL)),
        Case("true defense", Ask("§a300❈ Defense     §f69\uE027") { it.trueDefense }, 69),
        Case("true defense for others", Ask("§f69\uE027") { it.notes }, listOf("§f69\uE027")),
        Case("secrets", Ask("§a300❈ Defense     §73/7 Secrets") { it.secrets }, NowAndMax(3, 7)),
        Case("vitality", Ask(DEEP) { it.vitality }, NowAndMax(111, 130)),
        Case("pressure", Ask(DEEP) { it.pressure }, 40),
    ) { it.about(ActionBar.read(it.line)) }

    private class Ask(val line: String, val about: (ActionBar) -> Any?)

    /** What nobody reads is shown as it is, so the rest has to be empty. */
    @TestFactory
    fun `nothing of a known action bar is left over`() = each(
        listOf(
            DEEP,
            RIFT,
            "§65,635/5,260\uE010     §7\uE067 §bUpper Mines     §b-50 Mana (§6Maniac Miner§b)",
            "§c1/1\uE010     §cNOT ENOUGH MANA     §3+6 SkyBlock XP (Attribute Levels) (29/100)",
        ),
    ) { line ->
        ActionBar
            .read(line)
            .rest
            .ifEmpty { null }
            ?.toString()
    }

    /** One sidebar; a line can hang on the one before it. */
    @TestFactory
    fun `each line of the sidebar has its kind`() = kinds(
        "§e§lSKYBLOCK" gives SidebarLineKind.TITLE,
        "§712/26/26 §8m123AB" gives SidebarLineKind.LOBBY,
        " " gives SidebarLineKind.BLANK,
        " §fLate Winter 16th" gives SidebarLineKind.DATE,
        " §710:50pm §b☽" gives SidebarLineKind.TIME,
        " §5ф §dWyld Woods" gives SidebarLineKind.AREA,
        " §7\uE067 §bForge Basin" gives SidebarLineKind.AREA,
        "§fPiggy: §61,234,567.8 §e(+5)" gives SidebarLineKind.PURSE,
        "Bits: §b26,923" gives SidebarLineKind.BITS,
        "Heat: §c♨ 12" gives SidebarLineKind.PAIR,
        "§fObjective" gives SidebarLineKind.OBJECTIVE,
        "§eMine some coal" gives SidebarLineKind.OBJECTIVE,
        "" gives SidebarLineKind.BLANK,
        "Something else" gives SidebarLineKind.UNKNOWN,
        "§ewww.hypixel.net" gives SidebarLineKind.ADDRESS,
    )

    @TestFactory
    fun `slayer quests and contests are events`() = kinds(
        "title" gives SidebarLineKind.TITLE,
        "Slayer Quest" gives SidebarLineKind.EVENT,
        "Sven Packmaster III" gives SidebarLineKind.EVENT,
        "(120/1.2k) Combat XP" gives SidebarLineKind.EVENT,
        "5/20 Kills" gives SidebarLineKind.EVENT,
        "Boss slain!" gives SidebarLineKind.EVENT,
        "Agatha's Contest 12m3s" gives SidebarLineKind.EVENT,
        "Collected 120" gives SidebarLineKind.EVENT,
        "COMMON with 450" gives SidebarLineKind.EVENT,
    )

    private fun kinds(vararg lines: Case<String, SidebarLineKind>) =
        SidebarLine.read(lines.map { it.input }).let { read ->
            each(lines.indices, { lines[it].name }) { i ->
                "${read[i].kind}".takeIf { read[i].kind != lines[i].result }
            }
        }

    @TestFactory
    fun `a line of the sidebar has a value`() = table(
        "§fPiggy: §61,234,567.8 §e(+5)" gives "1,234,567.8",
        " §710:50pm §b☽" gives "10:50pm",
    ) { SidebarLine.read(listOf("§e§lSKYBLOCK", it))[1].value }

    /** The sidebar and the tab list. */
    @TestFactory
    fun `they tell where you are`() = table(
        (listOf("SKYBLOCK", "Early Winter 3rd", " ⏣ Jungle Temple") to listOf("Info", "Area: Crystal Hollows")) gives
            Location("Crystal Hollows", "Jungle Temple"),
        (listOf(" ф Wyld Woods") to listOf("Area: The Rift")) gives Location("The Rift", "Wyld Woods"),
        (listOf(" ⏣ The Catacombs (F7)") to listOf("Dungeon: Catacombs")) gives
            Location("Catacombs", "The Catacombs (F7)"),
        (listOf(" \uE067 Forge Basin") to listOf("Area: Dwarven Mines")) gives Location("Dwarven Mines", "Forge Basin"),
    ) { (sidebar, tab) -> Location.read(sidebar, tab) }

    /** The name of the tab list for each, as layouts and settings of an island are kept by it. */
    @TestFactory
    fun `Hypixel tells the island before the tab list does`() = table(
        ClientboundLocationPacket("mini1A", SKYBLOCK, null, "mining_3", "Dwarven Mines") gives "Dwarven Mines",
        ClientboundLocationPacket("mini1A", SKYBLOCK, null, "mining_1", "Gold Mine") gives "Golemforge",
        ClientboundLocationPacket("mini1A", SKYBLOCK, null, "dungeon", "Dungeon") gives "Catacombs",
        ClientboundLocationPacket("mini1A", SKYBLOCK, null, "new_1", "New Island") gives "New Island",
        ClientboundLocationPacket("mini1A", SKYBLOCK, null, null, null) gives "Hub",
        ClientboundLocationPacket("mini1A", GameType.BEDWARS, null, "eight_one", "Lighthouse") gives "",
        ClientboundLocationPacket("limbo", null, null, null, null) gives "",
        null gives "Hub",
    ) { told -> Location.read(emptyList(), listOf("Area: Hub"), told).island }

    @Test
    fun `another game of Hypixel is not SkyBlock`() =
        assertEquals(false, Location.read(listOf("HYPIXEL", "Rank: MVP"), listOf("Someone")).inSkyBlock)

    @TestFactory
    fun `the lore tells the rarity`() = table(
        "a MYTHIC DRILL a" gives Rarity.MYTHIC,
        "UNCOMMON" gives Rarity.UNCOMMON,
        "VERY SPECIAL HATCESSORY" gives Rarity.SPECIAL,
        "ULTIMATE COSMETIC" gives Rarity.ULTIMATE,
        "Grants RARE drops" gives null,
        rule = Rarity::read,
    )

    @TestFactory
    fun `the tab list as Hypixel sends it`() = table(
        Case(
            "commissions",
            TabList::commissions,
            listOf(Commission("Ruby Collector", 64.5f), Commission("Hard Stone", 100f)),
        ),
        Case("a full lobby of the hub", { it.lobby("Hub") }, "21/26"),
        Case("a full lobby of another island", { it.lobby("Crystal Hollows") }, "21/24"),
        Case("a fact", { it.info("Gems") }, "24.8k"),
        Case("a section with a value", { it.section("Minions")?.value }, "§f19§7/§f19"),
        Case("a section without one", { it.section("Shard Traps")?.lines?.size }, 1),
        Case("a skill", { it.skillLevel("Foraging") }, 54),
        Case("levels", {
            it.groups
                .single()
                .players
                .map { it.level }
        }, listOf("§b209", "§4480", "§966")),
        Case("a name", {
            it.groups
                .single()
                .players[0]
                .name
        }, "Me"),
    ) { ask: (TabList) -> Any? -> ask(TabList.read(TAB)) }

    @Test
    fun `the tab list of an island of your own`() {
        val coop = TabList.read(listOf("  Coop (2)", "Friend (Offline 4h)", "   Info", "Area: Hub"))
        assertEquals(
            listOf("4h"),
            coop.groups
                .single()
                .players
                .map { it.note },
        )
        assertEquals("", coop.lobby("Private Island"))
    }

    /** Level 60 needs 111,672,425 XP and level 61 another 7,600,000; from 70 on the steps grow twice as fast. */
    @TestFactory
    fun `skill levels go on past the cap`() = table(
        111_672_425.0 gives 60,
        AT_70 gives 70,
        AT_70 + 13_500_000 gives 70,
        AT_70 + 13_600_000 gives 71,
    ) { Skills.at(it).level }

    /** The action bar with the level that the tab list says; then the level and the percent of the next one. */
    @TestFactory
    fun `the level of a skill is counted from both`() = table(
        ("+79 Mining (125,894,538/0)" to 60) gives (61 to 80.8f),
        // Foraging stops at 54 until it is unlocked further, but the percent goes on; the next step is longer.
        ("+39.6 Foraging (146.33%)" to 54) gives (55 to 43.9f),
        ("+1 Farming (79.6%)" to 33) gives (33 to 79.6f),
    ) { (line, level) ->
        Skills.read(ActionBar.read(line).skill!!, level)!!.let { it.level to "%.1f".format(it.percent).toFloat() }
    }

    private companion object {
        const val FUEL = "§21,250/3k Drill Fuel"
        const val SPENT = "§b-50 Mana (§6Instant Transmission§b)"
        const val RIFT = "§771m31sф Left     §7⏣ §dWizard Tower     §b209/209✎ Mana"
        const val DEEP = "§65,635/5,260\uE010     §4111/130\uE028     §9Pressure: \uE01B40%"
        val AT_70 = 111_672_425.0 + (1..10).sumOf { 7_000_000.0 + 600_000 * it }
        val TAB = listOf(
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
        )
    }
}
