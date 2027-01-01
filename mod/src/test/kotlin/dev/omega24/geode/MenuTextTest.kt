package dev.omega24.geode

import dev.omega24.geode.core.pairs
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.module.menu.Cell
import dev.omega24.geode.module.menu.Costs
import dev.omega24.geode.module.menu.Entry
import dev.omega24.geode.module.menu.Loadout
import dev.omega24.geode.module.menu.Notes
import dev.omega24.geode.module.menu.Outfits
import dev.omega24.geode.module.menu.Perk
import dev.omega24.geode.module.menu.Pins
import dev.omega24.geode.module.menu.flow
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

/** The texts are those of the real menus, from a recording. */
class MenuTextTest {
    /** Each piece with its reforge. */
    @TestFactory
    fun `a set is called what its pieces share`() = table(
        listOf("Jaded Helmet of Divan ✦" to "jaded", "✿ Boots of Divan" to "") gives "Divan",
        listOf("Light Glossy Mineral Helmet" to "light", "Light Glossy Mineral Boots" to "light") gives
            "Glossy Mineral",
        listOf("Groovy Fig Cap" to "groovy", "Groovy Figmail" to "groovy", "Groovy Fig Trousers" to "groovy") gives
            "Fig",
        listOf("Very Wise Diver's Mask" to "very_wise", "Very Wise Diver's Shirt" to "very_wise") gives "Diver's",
        Case("nothing in common", listOf("Mangrove Locket" to "", "Moonglade Belt" to ""), "Mangrove"),
        Case("a single piece", listOf("Snow Suit Helmet" to ""), "Snow Suit"),
        Case("no piece", emptyList(), ""),
        rule = Pins::common,
    )

    @TestFactory
    fun `the name of a set loses words while it is the only one with that name`() = table(
        "Light Young Dragon" gives listOf("Light Young", "Light", "Young Dragon"),
        "Fierce Unstable Dragon" gives listOf("Fierce Unstable", "Unstable Dragon"),
        "Fierce Mastiff" gives listOf("Mastiff"),
        "Glossy Mineral" gives listOf("Mineral"),
        "Divan" gives emptyList(),
    ) { name ->
        Pins.shorter(name, NAMES)
    }

    @TestFactory
    fun `a name that is cut begins with a word of its own`() = table(
        "Fierce Mastiff" gives "Mastiff",
        "Light Young Dragon" gives "Light",
        "Fierce Unstable Dragon" gives "Unstable Dragon",
        "Divan" gives "Divan",
    ) { name ->
        Pins.shortest(name, NAMES)
    }

    @TestFactory
    fun `the price of an offer is read`() = table(
        listOf("COMMON", "", "Cost", "8 Coins", "", "Click to trade!") gives "8",
        listOf("Cost", "25,000 Coins", "", "Click to trade!") gives "25k",
        listOf("Cost", "Jungle Key x2", "25,000 Coins", "", "Click to trade!") gives "25k +1",
        listOf("Combine the items", "", "Cost", "42 Exp Levels") gives "42 Exp Levels",
        listOf("Click items in your inventory to sell") gives null,
        rule = Costs::of,
    )

    @TestFactory
    fun `a button of the SkyBlock menu says what matters`() = table(
        ("Your Skills" to listOf("rewards.", "32.2 Skill Avg. (non-cosmetic)")) gives "average 32.2",
        ("Collections" to listOf("Collections Unlocked: 81.3%", "        74/91")) gives "74/91",
        ("SkyBlock Leveling" to listOf("Progress to Level 152:", "     52/100 XP")) gives "52/100 XP",
        ("Pets" to listOf("Selected pet: Sheep")) gives "Sheep",
        ("Booster Cookie" to listOf("Status: Not active!")) gives "§cnot active",
        ("Calendar and Events" to listOf("Next Event: 447th Election Booth Opens", "Starting in: 18h 10m 10s")) gives
            "§618h 10m §7Election Booth Opens",
        ("Your Bags" to listOf("Different bags allow you to store")) gives null,
    ) { (name, lore) -> Notes.of(name, lore) }

    @TestFactory
    fun `the state of a thing is read from its text`() = table(
        ("Commission #1" to listOf("COMPLETED", "", "Click to claim rewards!")) gives MenuItemState.CLAIM,
        ("Commission #3 NEW" to listOf("Progress", "   0%")) gives MenuItemState.NEW,
        ("Commission #2" to listOf("Rewards", "   90%")) gives null,
        ("Mining LX" to listOf("Max Skill level reached!")) gives MenuItemState.DONE,
        ("Slot 2: Equipped" to listOf("Slot 2: Equipped")) gives MenuItemState.CHOSEN,
        ("Slot 7: Equipped" to listOf("Click to unequip!")) gives MenuItemState.CHOSEN,
        ("Gift Milestone X" to listOf("Rewards:", " 1 North Star", "Locked")) gives MenuItemState.LOCKED,
        ("Pets" to listOf("Selected pet: Bal", "", "MAX LEVEL")) gives null,
        ("Quests & Chapters" to listOf("Complete tasks within a Chapter to")) gives null,
    ) { (name, lore) -> MenuItemState.of(name, lore) }

    /** Its title, how far it is, and its state. */
    @TestFactory
    fun `a commission becomes a row, and other things keep their name`() = table(
        ("Commission #3 NEW" to TASK + listOf("", "§9Progress", "§9§l§m      §f 40%")) gives
            Triple("§9Royal Mines Titanium", 0.4f, MenuItemState.NEW),
        ("Commission #1" to TASK + listOf("", "§a§lCOMPLETED", "", "§eClick to claim rewards!")) gives
            Triple("§9Royal Mines Titanium", 1f, MenuItemState.CLAIM),
        ("Commission #2" to listOf("§7Tasks", "", "§9Progress", "§b0%")) gives Triple("Commission #2", 0f, null),
        ("§aMining LIV" to listOf("§7Progress to Level LV: §e62.5%", "", "§eClick to view!")) gives
            Triple("§aMining LIV", 0.625f, null),
        ("§aTalk to Marco" to listOf("§c✖ Talk to Marco.")) gives Triple("§aTalk to Marco", null, null),
    ) { (name, lore) -> Entry.of(name, lore).let { Triple(it.title, it.share, it.state) } }

    @Test
    fun `a commission tells its task and its rewards apart`() {
        val entry = Entry.of("Commission #3 NEW", TASK + listOf("", "§9Progress", "§9§l§m      §f 40%"))
        assertEquals(listOf("§7Mine §a10") to listOf("§7- x"), entry.details to entry.rewards)
    }

    @TestFactory
    fun `buttons that do not fit go into the next line`() = table(
        listOf(30) gives listOf(Cell(0, 0, 100)),
        listOf(48, 40, 60) gives listOf(Cell(0, 0, 53), Cell(55, 0, 45), Cell(0, 1, 100)),
        emptyList<Int>() gives emptyList(),
    ) { flow(it, 100, 2) }

    @Test
    fun `a loadout names its parts`() {
        val lore = listOf("Helmet: Wise Yog Helmet ✦", "Pet: [Lvl 100] Bal", "HOTM: None", "", "Right-click to edit")
        val loadout = Loadout(lore)
        assertEquals("Wise Yog Helmet ✦" to "None", loadout.part("Helmet") to loadout.part("HOTM"))
        assertEquals(true to false, loadout.isWorn to Loadout(lore + "Left-click to equip!").isWorn)
        assertEquals(true, Loadout(listOf("Helmet: None", "Pet: None")).isEmpty)
    }

    @TestFactory
    fun `a part of a loadout is looked up without its reforge`() = table(
        "[Lvl 100] Bal" gives "Bal Pet",
        "✿ Light Glossy Mineral Boots" gives "Mineral Boots",
    ) { Outfits.guesses(it).last { guess -> guess in listOf("Bal Pet", "Mineral Boots") } }

    /** The level that you want, and what it costs from here. */
    @TestFactory
    fun `a perk knows what its last level costs`() = table(
        Case("one", perk("Mole", "Level 1/200", "10 Gemstone Powder") to 2, 10L),
        Case("three", perk("Mole", "Level 1/200", "10 Gemstone Powder") to 4, 10L + 20 + 33),
        Case("another way to count", perk("Mining Master", "Level 1/10", "59,049 Glacite Powder") to 3, 159_049L),
        Case("a price that nobody knows", perk("Mole", "Level 1/200", "11 Gemstone Powder") to 200, null),
    ) { (perk, level) -> perk.costTo(level) }

    @TestFactory
    fun `a perk knows how far your powder goes`() = table(
        0L gives 1,
        9L gives 1,
        29L gives 2,
        30L gives 3,
        rule = perk("Mole", "Level 1/200", "10 Gemstone Powder")::levelFor,
    )

    /** Locked, ready to be unlocked, and at its last level. */
    @TestFactory
    fun `a perk knows its state`() = table(
        Case("open", perk("Mole", "Level 1/200", "10 Gemstone Powder"), listOf(false, false, false)),
        Case(
            "locked",
            perk("Gem Lover", "Level 1/20", "1 Token of the Mountain", "Click to unlock!"),
            listOf(true, true, false),
        ),
        Case(
            "full",
            Perk("Efficient Miner", listOf("Level 100", "Grants +300 Mining Spread.", "", "ENABLED")),
            listOf(false, false, true),
        ),
    ) { listOf(it.isLocked, it.isReady, it.isFull) }

    private fun perk(name: String, level: String, price: String, end: String = "ENABLED") =
        Perk(name, listOf(level, "Grants.", "", "Cost", price, "", end))

    @Test
    fun `buttons are read as you write them`() {
        assertEquals(listOf("Craft" to "/craft", "Pets" to "/pets"), pairs("Craft = /craft,Pets=/pets, , x ="))
    }

    private companion object {
        val NAMES = "Light Young Dragon,Fierce Unstable Dragon,Fierce Mastiff,Glossy Mineral,Glossy,Divan".split(",")
        val TASK =
            listOf("by the king", "rewards.", "", "§9Royal Mines Titanium", "§7Mine §a10", "", "§9Rewards", "§7- x")
    }
}
