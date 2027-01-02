package dev.omega24.geode

import dev.omega24.geode.game.DungeonRuns
import dev.omega24.geode.game.GoalKind
import dev.omega24.geode.game.MenuCounts
import dev.omega24.geode.game.MenuCounts.Shown
import dev.omega24.geode.game.Skills
import dev.omega24.geode.module.goal.Pointed
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

/** Menus as recorded, with other numbers and without the members of the co-op. */
class MenuCountsTest {
    private class Entry(val menu: String, val name: String, vararg val lore: String)

    private val next = Entry(
        "Combat Collections",
        "Blaze Rod IV",
        *arrayOf("View all your Blaze Rod Collection", "progress and rewards!", ""),
        "Progress to Blaze Rod V: 70.8%",
        *arrayOf("                          3,539/5k", "", "Co-op Contributions:", "Somebody: 3.4k"),
    )
    private val full = Entry(
        "Mining Collections",
        "Coal IX",
        *arrayOf("View all your Coal Collection", "progress and rewards!", ""),
        *arrayOf("Co-op Contributions:", "Somebody: 3.2M"),
    )
    private val total = Entry(
        "Ice Collection",
        "Ice XI",
        *arrayOf("View all your Ice Collection progress", "and rewards!", "", "Total Collected: 1,234,567"),
    )
    private val step = Entry(
        "Ice Collection",
        "Ice V",
        *arrayOf("", "Progress: 100%", "                          1,234,567/1k", "", "Rewards:", "  +4 SkyBlock XP"),
    )
    private val boss = Entry(
        "Boss Collections",
        "Bonzo",
        *arrayOf("View all your Bonzo Collection", "progress and rewards!", "", "Progress to Bonzo I: 4%"),
        "                          1/25",
    )
    private val skin = Entry("Taylor's Collection", "Knight Skin", "Combinable in Anvil", "", "Cost", "1,350 Gems")
    private val combat = Entry(
        "Your Skills",
        "Combat XXXIII",
        *arrayOf("Fight mobs and special bosses to", "earn Combat EXP!", "", "Progress to Level XXXIV: 62.2%"),
        "                          994,677.8/1.6M",
    )
    private val foraging = Entry(
        "Your Skills",
        "Foraging LIV",
        *arrayOf("Cut trees", "", "Progress to Level LV: 147.7%", "                          8,126,144.5/5.5M"),
    )
    private val mage = Entry("Dungeoneering", "Mage 2", "Progress to Level 3: 6.2%", "       6.8/110")
    private val wolf = Entry("Slayer", "☠ Sven Packmaster", "", "Wolf Slayer: LVL 7", "", "Click to view boss!")

    @TestFactory
    fun `a menu tells what you have and what comes next`() = table(
        Case("a collection on its way", next, Shown("Blaze Rod Collection", 3_539, 5_000)),
        Case("one with all steps has only rounded parts", full, Shown("Coal Collection", null, null)),
        Case("its own menu has the sum", total, Shown("Ice Collection", 1_234_567, null)),
        Case("a step of it", step, Shown("Ice Collection", 1_234_567, 1_000)),
        Case("a boss", boss, Shown("Bonzo Collection", 1, 25)),
        Case("a shop that is called a collection", skin, null),
        Case("a skill", combat, Shown("Combat", 33, 34)),
        Case("a skill past its cap", foraging, Shown("Foraging", 55, 56)),
        Case("the Catacombs", Entry("Dungeoneering", "The Catacombs 10"), Shown("Catacombs", 10, 11)),
        Case("a class", mage, Shown("Mage", 2, 3)),
        Case("a class that you never played", Entry("Dungeoneering", "Healer"), Shown("Healer", 0, 1)),
        Case("a button", Entry("Your Skills", "Go Back", "To SkyBlock Menu"), null),
        Case("a slayer", wolf, Shown("Wolf Slayer", 7, 8)),
        Case("a commission with that word", Entry("Commissions", "Commission #3", "Glacite Walker Slayer"), null),
        Case("the same text in another menu", Entry("Wardrobe", "Combat XXXIII"), null),
    ) { MenuCounts.read(it.menu, it.name, it.lore.toList()) }

    @TestFactory
    fun `the key makes a goal for the next level or step`() = table(
        Case("a slayer", wolf, "Wolf Slayer" to 8L),
        Case("a slayer with all levels", Entry("Slayer", "", "Wolf Slayer: LVL 9"), null),
        Case("one with fewer levels", Entry("Slayer", "", "Vampire Slayer: LVL 5"), null),
        Case("a skill", combat, "Combat" to 34L),
        Case("a step of a collection", step, "Ice Collection" to 1_000L),
        Case("a collection", next, "Blaze Rod Collection" to 5_000L),
    ) { Pointed.counted(it.menu, it.name, it.lore.toList()) }

    @TestFactory
    fun `a skill that goes up`() = table(
        "  SKILL LEVEL UP Combat XXXIII➜XXXIV" gives ("Combat" to 34),
        "  SKILL LEVEL UP Fishing 22➜23" gives ("Fishing" to 23),
        "[MVP+] Somebody:   SKILL LEVEL UP Combat X➜XI" gives null,
        rule = Skills::up,
    )

    /** The lines of a run, and the same again for the extra stats. Forms of SkyHanni; none is recorded here. */
    private val won = listOf(
        "                                 Master Mode The Catacombs - Floor V",
        "                               Team Score: 300 (S+)",
        "                          ☠ Defeated Livid in 01m 23s",
    )

    private class Run(val area: String, vararg val lines: String)

    @TestFactory
    fun `a run counts once, when it is won`() = table(
        Case("a floor", Run("The Catacombs (M5)", *(won + won).toTypedArray()), listOf("Master Mode Floor 5")),
        Case("a lost one", Run("The Catacombs (M5)", *won.take(2).toTypedArray()), emptyList()),
        Case(
            "the entrance",
            Run("", "            The Catacombs - Entrance", "       ☠ Defeated The Watcher in 01m 23s"),
            listOf("Catacombs Entrance"),
        ),
        Case("Kuudra", Run("Kuudra's Hollow (T5)", "          KUUDRA DOWN!"), listOf("Infernal Kuudra")),
        Case("what a player writes", Run("Kuudra's Hollow (T5)", "[MVP+] Somebody: KUUDRA DOWN!"), emptyList()),
    ) { run ->
        DungeonRuns.leave()
        DungeonRuns.enter(run.area)
        run.lines.mapNotNull(DungeonRuns::won)
    }

    @Test
    fun `each run that can be won is a name that a goal can have`() {
        val floors = listOf("" to "Catacombs", "Master Mode " to "Master Mode").flatMap { (mode, name) ->
            listOf("I", "II", "III", "IV", "V", "VI", "VII").mapIndexed { i, floor ->
                DungeonRuns.leave()
                DungeonRuns.won("   ${mode}The Catacombs - Floor $floor")
                "$name Floor ${i + 1}" to DungeonRuns.won("   ☠ Defeated Somebody in 01m 23s")
            }
        }
        for ((name, run) in floors) {
            assertEquals(name, run)
            assertEquals(GoalKind.RUNS, GoalKind.of(name, 1))
        }
    }
}
