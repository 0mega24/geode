package dev.omega24.geode

import dev.omega24.geode.game.Ability
import kotlin.test.Test
import kotlin.test.assertEquals

class AbilityTest {
    /** Lines from a recording of the Dwarven Mines. */
    @Test
    fun `the wait follows the chat and the tab list puts it right`() {
        val tool = listOf("Fuel: 9,269/25k", "Ability: Maniac Miner RIGHT CLICK", "Cooldown: 115s")
        var now = 1_000_000L
        Ability.heard("You used your Maniac Miner Pickaxe Ability!", tool, now)
        assertEquals("Maniac Miner" to 115, Ability.name to Ability.seconds(now))
        now += 2_000
        // The tab list is a bit late, and that is no reason to jump.
        Ability.tab(" Maniac Miner: 115s", now)
        assertEquals(113, Ability.seconds(now))
        Ability.tab(" Maniac Miner: 88s", now)
        assertEquals(88, Ability.seconds(now))
        Ability.heard("Maniac Miner is now available!", tool, now)
        assertEquals(0, Ability.seconds(now))
        Ability.tab(" Pickobulus: Available", now)
        assertEquals("Pickobulus" to 0, Ability.name to Ability.seconds(now))
    }
}
