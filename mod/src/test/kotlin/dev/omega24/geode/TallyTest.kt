package dev.omega24.geode

import dev.omega24.geode.core.withoutSign
import dev.omega24.geode.data.Amount
import dev.omega24.geode.data.Catalog
import dev.omega24.geode.data.Recipe
import dev.omega24.geode.data.SkyItem
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.Procs
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.Tally
import dev.omega24.geode.module.alerts.BigLines
import dev.omega24.geode.module.alerts.Triggers
import dev.omega24.geode.module.info.ServerSpeed
import dev.omega24.geode.module.rates.Collected
import dev.omega24.geode.module.rates.Run
import dev.omega24.geode.module.rates.Units
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TallyTest {
    @Test
    fun `a break does not lower the rate`() {
        val tally = Tally(idleAfter = 60_000)
        for (minute in 1L..30L) tally.add("Ruby", 10.0, minute * 60_000)
        assertEquals(600.0, tally.perHour(tally.total("Ruby"))!!, 30.0)
        // Two hours later only one minute of them counts.
        tally.add("Ruby", 10.0, 150 * 60_000)
        assertEquals(600.0, tally.perHour(tally.total("Ruby"))!!, 30.0)
        assertNull(Tally().perHour(10.0))
    }

    @Test
    fun `the tab list tells how far a collection is`() {
        val read = Collected.read(listOf(" §fSpruce Log IX§7: §e16,919§6/§e25k", " Birch Log IX: MAX"))
        assertEquals(listOf("Spruce Log"), read.map { it.name })
        assertEquals(4.04, read[0].hours(2000.0), 0.01)
    }

    @Test
    fun `two runs side by side, by the hour and not by the total`() {
        val hour = 3_600_000L
        val old = Run(1, "Old", mapOf("Ruby" to Run.Total(100.0, hour), "Coal" to Run.Total(900.0, hour)))
        val new = Run(2, "", mapOf("Ruby" to Run.Total(75.0, hour / 2), "Gold" to Run.Total(5.0, 1000)))
        assertEquals(
            listOf("§fRuby §7100 §8> §7150 §8per hour §a+50%", "§fCoal §7900 §8> §7- §8per hour"),
            Run.compare(old, new).take(2),
        )
        val back = Run.read("1", old.json())
        assertEquals(listOf("Old", 900.0, hour), listOf(back.name, back.totals["Coal"]?.amount, back.busy))
    }

    /** Lines of the chat patterns of SkyHanni and recorded ones. */
    @TestFactory
    fun `what gave you more is counted by its word`() = table(
        "COMPACT! You found an Enchanted Hard Stone!" gives "Compact procs",
        "  CRYSTAL NUCLEUS LOOT BUNDLE" gives "Nucleus runs",
        "PRISTINE! You found \uE010 Flawed Jade Gemstone x20!" gives "Pristine procs",
        "SERENDIPITOUS! Your Crystal Serendipity attribute doubled your rewards!" gives "Serendipitous procs",
        "                                TREE GIFT" gives "Tree gifts",
        "WOW! You found a Glacite Mineshaft portal!" gives null,
        "[MVP+] Somebody: COMPACT! You found an Enchanted Hard Stone!" gives null,
        rule = Procs::read,
    )

    @Test
    fun `a pause does not count`() {
        val tally = Tally(idleAfter = 60_000)
        tally.add("Ruby", 1.0, 1000)
        tally.add("Ruby", 1.0, 31_000)
        tally.rest()
        tally.add("Ruby", 1.0, 71_000)
        assertEquals(30_000, tally.busy)
    }

    /** Recorded lines. */
    @Test
    fun `chat raises alerts`() {
        fun read(line: String) = Triggers.CHAT.mapNotNull { it.read(line, line.replace(Regex("§."), "")) }
        assertEquals(listOf("§6Maniac Miner §aready"), read("§6Maniac Miner §ais now available!"))
        assertEquals(listOf("§cPack Enforcer"), read("§c§lMINIBOSS! §cA Pack Enforcer §7spawned!"))
        assertEquals(emptyList(), read("§b[MVP] Stranger§f: Maniac Miner is now available!!"))
    }

    private val catalog = run {
        fun item(id: String, name: String) = id to SkyItem(id, name, emptyList(), "", 0, "")
        val pressed = Recipe(
            Recipe.RecipeKind.CRAFTING,
            List(5) { Amount("MITHRIL", 32) },
            listOf(Amount("ENCHANTED_MITHRIL")),
        )
        val items = mapOf(item("MITHRIL", "§fMithril"), item("ENCHANTED_MITHRIL", "§aEnchanted Mithril"))
        Catalog(items, emptyMap(), listOf(pressed))
    }

    private class Got(val goal: String, val catalog: Catalog?, vararg val items: Pair<String, Double>)

    @TestFactory
    fun `what you get counts for a goal by what it is made of`() = table(
        Case("the pressed one for the raw", Got("Mithril", catalog, "§aEnchanted Mithril" to 2.0), 320.0),
        Case("the raw one for the pressed", Got("Enchanted Mithril", catalog, "§fMithril" to 80.0), 0.5),
        Case("both", Got("mithril", catalog, "§aEnchanted Mithril" to 1.0, "§fMithril" to 5.0), 165.0),
        Case("something else", Got("Mithril", catalog, "§fTitanium" to 5.0), 0.0),
        Case("no item data", Got("Mithril", null, "§aEnchanted Mithril" to 9.0, "§fMithril" to 5.0), 5.0),
    ) { case ->
        val tally = Tally()
        for ((name, count) in case.items) tally.add(name, count, 1_000)
        Goals.got(Goal(case.goal, 1), tally, case.catalog)
    }

    /** The recipe is Hypixel's. Items have the sign of the gem in their names, the lines of the sacks do not. */
    @Test
    fun `gems count as rough or as flawed, from the sacks and from the inventory`() {
        fun item(id: String, name: String) = id to SkyItem(id, name, emptyList(), "", 0, "")
        val rough = "§f\uE010 Rough Ruby Gemstone"
        val flawed = "§a\uE010 Flawed Ruby Gemstone"
        val press = Recipe(
            Recipe.RecipeKind.CRAFTING,
            List(5) { Amount("ROUGH_RUBY_GEM", 16) },
            listOf(Amount("FLAWED_RUBY_GEM")),
        )
        val items = mapOf(item("ROUGH_RUBY_GEM", rough), item("FLAWED_RUBY_GEM", flawed))
        val gems = Catalog(items, emptyMap(), listOf(press))
        val tally = Tally()
        tally.add("§fRough Ruby Gemstone", 600.0, 1_000)
        tally.add(rough, 40.0, 1_000)
        tally.add("§fFlawed Ruby Gemstone", 11.0, 1_000)
        tally.add(flawed, 1.0, 1_000)
        assertEquals(listOf("§fRough Ruby Gemstone" to 1_600.0), Units(gems).read(tally, "raw"))
        assertEquals(listOf("§aFlawed Ruby Gemstone" to 20.0), Units(gems).read(tally, "enchanted"))
        assertEquals("ROUGH_RUBY_GEM", gems.idOf("Rough Ruby Gemstone"))
        assertEquals(listOf("Flawed Ruby Gemstone"), gems.compacted("Rough Ruby Gemstone"))
        assertEquals("§6\uE068 Terminator", "§6\uE068 Terminator".withoutSign)
    }

    @TestFactory
    fun `the speed of the server, packets by the second`() = table(
        Case("just arrived", listOf(1, 2, 3) to 3, null),
        Case("all is well", listOf(1, 2, 3, 4) to 5, 20.0),
        Case("half as fast", listOf(2, 4, 6, 8) to 9, 10.0),
        Case("it stands still", listOf(1, 2, 3, 4) to 24, 15.25),
        Case("no packet at all", emptyList<Int>() to 9, null),
    ) { (packets, now) ->
        val server = ServerSpeed()
        packets.forEach { server.time(it * 1000L) }
        server.tps(now * 1000L)
    }

    @Test
    fun `a wrong line goes with all that counts into it, and the rest stays`() {
        val units = Units(catalog)
        val names = listOf("§fMithril", "§aEnchanted Mithril", "§fTitanium")

        fun drop(typed: String, unit: String): List<String> {
            Session.clear()
            names.forEach { Session.items.add(it, 1.0, 1_000) }
            Session.remove { units.isIn(it, typed, unit) }
            return Session.items.names()
        }
        assertEquals(names.drop(1), drop("mithril", "received"))
        assertEquals(listOf("§fTitanium"), drop("mithril", "raw"))
        assertEquals(names, drop("Coal", "raw"))
        Session.clear()
    }

    @Test
    fun `the same big alert again is counted, makes no sound and stays longer`() {
        val lines = BigLines()
        val drop = "§6§lRARE DROP! §9Goblin Omelette"
        assertEquals(listOf(true, false, true), listOf(lines.add(drop, 3), lines.add(drop, 5), lines.add("§eWorm", 4)))
        assertEquals(listOf("RARE DROP! Goblin Omelette x2", "Worm"), lines.all.map { it.text.string })
        lines.expire(5)
        assertEquals(listOf(2), lines.all.map { it.count })
        lines.expire(6)
        assertEquals(true, lines.add(drop, 9))
    }
}
