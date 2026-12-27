package dev.omega24.geode

import dev.omega24.geode.core.pairs
import dev.omega24.geode.game.State
import dev.omega24.geode.module.menu.Cell
import dev.omega24.geode.module.menu.Costs
import dev.omega24.geode.module.menu.Entry
import dev.omega24.geode.module.menu.Loadout
import dev.omega24.geode.module.menu.Notes
import dev.omega24.geode.module.menu.Outfits
import dev.omega24.geode.module.menu.Perk
import dev.omega24.geode.module.menu.Pins
import dev.omega24.geode.module.menu.flow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The texts are those of the real menus, from a recording. */
class MenuTextTest {
    @Test
    fun `a set is called what its pieces share`() {
        fun name(vararg pieces: String, reforge: String = "") = Pins.common(pieces.map { it to reforge })
        assertEquals("Divan", Pins.common(listOf("Jaded Helmet of Divan ✦" to "jaded", "✿ Boots of Divan" to "")))
        assertEquals(
            "Glossy Mineral",
            name("Light Glossy Mineral Helmet", "Light Glossy Mineral Boots", reforge = "light"),
        )
        assertEquals("Fig", name("Groovy Fig Cap", "Groovy Figmail", "Groovy Fig Trousers", reforge = "groovy"))
        assertEquals("Diver's", name("Very Wise Diver's Mask", "Very Wise Diver's Shirt", reforge = "very_wise"))
        // Nothing in common, and a single piece.
        assertEquals("Mangrove", name("Mangrove Locket", "Moonglade Belt"))
        assertEquals("Snow Suit", name("Snow Suit Helmet"))
        assertEquals("", name())
    }

    @Test
    fun `the price of an offer is read`() {
        val end = listOf("", "Click to trade!", "Right-click for more trading options!")
        assertEquals("8", Costs.of(listOf("COMMON", "", "Cost", "8 Coins") + end))
        assertEquals("25k", Costs.of(listOf("Cost", "25,000 Coins") + end))
        assertEquals("25k +1", Costs.of(listOf("Cost", "Jungle Key x2", "25,000 Coins") + end))
        assertEquals("42 Exp Levels", Costs.of(listOf("Combine the items", "", "Cost", "42 Exp Levels")))
        assertNull(Costs.of(listOf("Click items in your inventory to sell")))
    }

    @Test
    fun `a button of the SkyBlock menu says what matters`() {
        assertEquals("average 32.2", Notes.of("Your Skills", listOf("rewards.", "32.2 Skill Avg. (non-cosmetic)")))
        assertEquals("74/91", Notes.of("Collections", listOf("Collections Unlocked: 81.3%", "        74/91")))
        assertEquals("52/100 XP", Notes.of("SkyBlock Leveling", listOf("Progress to Level 152:", "     52/100 XP")))
        assertEquals("Sheep", Notes.of("Pets", listOf("Selected pet: Sheep")))
        assertEquals("§cnot active", Notes.of("Booster Cookie", listOf("Status: Not active!")))
        val next = listOf("Next Event: 447th Election Booth Opens", "Starting in: 18h 10m 10s")
        assertEquals("§618h 10m §7Election Booth Opens", Notes.of("Calendar and Events", next))
        assertNull(Notes.of("Your Bags", listOf("Different bags allow you to store")))
    }

    @Test
    fun `the state of a thing is read from its text`() {
        assertEquals(State.CLAIM, State.of("Commission #1", listOf("COMPLETED", "", "Click to claim rewards!")))
        assertEquals(State.NEW, State.of("Commission #3 NEW", listOf("Progress", "   0%")))
        assertNull(State.of("Commission #2", listOf("Rewards", "   90%")))
        assertEquals(State.DONE, State.of("Mining LX", listOf("Max Skill level reached!")))
        assertEquals(State.CHOSEN, State.of("Slot 2: Equipped", listOf("Slot 2: Equipped")))
        assertEquals(State.LOCKED, State.of("Gift Milestone X", listOf("Rewards:", " 1 North Star", "Locked")))
        assertNull(State.of("Pets", listOf("Selected pet: Bal", "", "MAX LEVEL")))
        assertNull(State.of("Quests & Chapters", listOf("Complete tasks within a Chapter to")))
    }

    @Test
    fun `a commission becomes a row`() {
        val lore =
            listOf("by the king", "rewards.", "", "§9Royal Mines Titanium", "§7Mine §a10", "", "§9Rewards", "§7- x")
        val open = Entry.of("Commission #3 NEW", lore + listOf("", "§9Progress", "§9§l§m      §f 40%"))
        assertEquals("§9Royal Mines Titanium", open.title)
        assertEquals(0.4f, open.share)
        assertEquals(listOf("§7Mine §a10") to listOf("§7- x"), open.details to open.rewards)
        val done = Entry.of("Commission #1", lore + listOf("", "§a§lCOMPLETED", "", "§eClick to claim rewards!"))
        assertEquals(State.CLAIM to 1f, done.state to done.share)
    }

    @Test
    fun `other things keep their name and text`() {
        val skill = Entry.of("§aMining LIV", listOf("§7Progress to Level LV: §e62.5%", "", "§eClick to view!"))
        assertEquals("§aMining LIV", skill.title)
        assertEquals(0.625f, skill.share)
        assertEquals(3, skill.details.size)
        assertNull(Entry.of("§aTalk to Marco", listOf("§c✖ Talk to Marco.")).share)
        assertEquals("Commission #2", Entry.of("Commission #2", listOf("§7Tasks", "", "§9Progress", "§b0%")).title)
    }

    @Test
    fun `buttons that do not fit go into the next line`() {
        assertEquals(listOf(Cell(0, 0, 100)), flow(listOf(30), 100, 2))
        assertEquals(listOf(Cell(0, 0, 53), Cell(55, 0, 45), Cell(0, 1, 100)), flow(listOf(48, 40, 60), 100, 2))
        assertEquals(emptyList(), flow(emptyList(), 100, 2))
    }

    @Test
    fun `a loadout names its parts`() {
        val lore = listOf("Helmet: Wise Yog Helmet ✦", "Pet: [Lvl 100] Bal", "HOTM: None", "", "Right-click to edit")
        val loadout = Loadout(lore)
        assertEquals("Wise Yog Helmet ✦" to "None", loadout.part("Helmet") to loadout.part("HOTM"))
        assertEquals(true to false, loadout.isWorn to Loadout(lore + "Left-click to equip!").isWorn)
        assertEquals(true, Loadout(listOf("Helmet: None", "Pet: None")).isEmpty)
        assertEquals(listOf("Bal Pet"), Outfits.guesses("[Lvl 100] Bal"))
        assertEquals("Mineral Boots", Outfits.guesses("✿ Light Glossy Mineral Boots")[2])
        assertEquals(State.CHOSEN, State.of("Slot 7: Equipped", listOf("Click to unequip!")))
    }

    @Test
    fun `a perk knows what its last level costs`() {
        fun lore(level: String, price: String, end: String) = listOf(level, "Grants.", "", "Cost", price, "", end)
        val mole = Perk("Mole", lore("Level 1/200", "10 Gemstone Powder", "ENABLED"))
        assertEquals(10L to 10L + 20 + 33, mole.costTo(2) to mole.costTo(4))
        assertEquals(listOf(1, 1, 2, 3), listOf(0L, 9L, 29L, 30L).map(mole::levelFor))
        assertEquals("Gemstone Powder", mole.coin)
        val master = Perk("Mining Master", lore("Level 1/10", "59,049 Glacite Powder", "ENABLED"))
        assertEquals(59_049L + 100_000, master.costTo(3))
        // A price that we do not know: rather nothing than something wrong.
        assertEquals(null, Perk("Mole", lore("Level 1/200", "11 Gemstone Powder", "ENABLED")).costTo(200))
        val locked = Perk("Gem Lover", lore("Level 1/20", "1 Token of the Mountain", "Click to unlock!"))
        assertEquals(listOf(true, true, false), listOf(locked.isLocked, locked.isReady, locked.isFull))
        val full = Perk("Efficient Miner", listOf("Level 100", "Grants +300 Mining Spread.", "", "ENABLED"))
        assertEquals(true to 100, full.isFull to full.level)
    }

    @Test
    fun `buttons are read as you write them`() {
        assertEquals(listOf("Craft" to "/craft", "Pets" to "/pets"), pairs("Craft = /craft,Pets=/pets, , x ="))
    }
}
