package dev.omega24.geode

import dev.omega24.geode.game.Tally
import dev.omega24.geode.module.alerts.Triggers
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

    /** Recorded lines. */
    @Test
    fun `chat raises alerts`() {
        fun read(line: String) = Triggers.CHAT.mapNotNull { it.read(line, line.replace(Regex("§."), "")) }
        assertEquals(listOf("§6Maniac Miner §aready"), read("§6Maniac Miner §ais now available!"))
        assertEquals(listOf("§cPack Enforcer"), read("§c§lMINIBOSS! §cA Pack Enforcer §7spawned!"))
        assertEquals(emptyList(), read("§b[MVP] Stranger§f: Maniac Miner is now available!!"))
    }
}
