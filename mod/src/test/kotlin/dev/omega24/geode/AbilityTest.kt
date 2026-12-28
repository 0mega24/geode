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
        // For a moment it still says that nothing was used.
        Ability.tab(" Maniac Miner: Available", now)
        assertEquals(113, Ability.seconds(now))
        Ability.tab(" Maniac Miner: 88s", now)
        assertEquals(88, Ability.seconds(now))
        Ability.heard("Maniac Miner is now available!", tool, now)
        assertEquals(0, Ability.seconds(now))
        Ability.tab(" Pickobulus: Available", now)
        assertEquals("Pickobulus" to 0, Ability.name to Ability.seconds(now))
    }

    /** A recorded sword, and a gauntlet with three abilities. */
    @Test
    fun `other items tell their wait by the mana they cost`() {
        val sword = listOf("Ability: Speed Boost RIGHT CLICK", "Mana Cost: 49", "Cooldown: 5s")
        Ability.used("-49 Mana (Speed Boost)", sword, 0)
        assertEquals(5, Ability.seconds(0, "Speed Boost"))
        // The line is still there when the wait is over: no new use.
        Ability.used("-49 Mana (Speed Boost)", sword, 5_000)
        assertEquals(0, Ability.seconds(5_000, "Speed Boost"))
        Ability.used("", sword, 5_500)
        Ability.used("-49 Mana (Speed Boost)", sword, 6_000)
        assertEquals(5, Ability.seconds(6_000, "Speed Boost"))
        val gauntlet = listOf("Ability: Reduced To Atoms", "Cooldown: 2s", "Ability: Kinetic", "Cooldown: 1s") +
            listOf("Ability: Pickobulus RIGHT CLICK", "Cooldown: 50s")
        Ability.heard("You used your Pickobulus Pickaxe Ability!", gauntlet, 0)
        assertEquals(50, Ability.seconds(0))
    }
}
