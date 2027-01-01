package dev.omega24.geode

import dev.omega24.geode.module.dim.Safety
import org.junit.jupiter.api.TestFactory

/** Nothing may hide a fight. */
class MenuSafetyTest {
    @TestFactory
    fun `where the world behind a menu may be hidden`() = table(
        Case("the hub", "Hub" to "Purse: 1", true),
        Case("your island", "Private Island" to "", true),
        Case("another server", "" to "", true),
        Case("the place before a dungeon", "Dungeon Hub" to "", true),
        Case("a dungeon", "Catacombs" to "", false),
        Case("Kuudra", "Kuudra" to "", false),
        Case("a mineshaft", "Mineshaft" to "", false),
        Case("a slayer quest that has no boss yet", "Hub" to "Slayer Quest", true),
        Case("a boss of yours", "Hub" to " Slay the boss!", false),
        Case("after the boss", "Hub" to "Boss slain!", true),
    ) { (island, line) -> Safety.isSafe(island, listOf(line)) }
}
