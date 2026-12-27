package dev.omega24.geode

import dev.omega24.geode.game.Tally
import dev.omega24.geode.module.alerts.Triggers
import dev.omega24.geode.module.rates.Collected
import dev.omega24.geode.module.rates.Run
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
            listOf("§fRuby §7100 §8> §7150 §8an hour §a+50%", "§fCoal §7900 §8> §7- §8an hour"),
            Run.compare(old, new).take(2),
        )
        val back = Run.read("1", old.json())
        assertEquals(listOf("Old", 900.0, hour), listOf(back.name, back.totals["Coal"]?.amount, back.busy))
    }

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
}
