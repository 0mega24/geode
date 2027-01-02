package dev.omega24.geode

import dev.omega24.geode.game.Slayers
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

/** Recorded lines, with another number in them. */
class SlayersTest {
    @Test
    fun `a boss counts once, when its quest is complete`() {
        val lines = listOf(
            "SLAYER BOSS! The ☠ Sven Packmaster III spawned!",
            "  NICE! SLAYER BOSS SLAIN!",
            "   » Talk to Maddox to claim your Wolf Slayer XP!",
            "  SLAYER QUEST COMPLETE!",
            "   Wolf Slayer LVL 7 - Next LVL in 123,456 XP!",
            "   RNG Meter - 123,456 Stored XP",
            "  SLAYER QUEST STARTED!",
            "   » Slay 5,000 Combat XP worth of Wolves.",
            "   Wolf Slayer LVL 7 - Next LVL in 123,456 XP!",
            "  SLAYER QUEST COMPLETE!",
            "  LVL UP! ➜ Zombie Slayer LVL 6",
            "   Zombie Slayer LVL 6 - Next LVL in 123,456 XP!",
        )
        assertEquals(listOf("Sven Packmaster", "Revenant Horror"), lines.mapNotNull(Slayers::slain))
    }

    @TestFactory
    fun `a line in chat tells your level`() = table(
        "   Wolf Slayer LVL 7 - Next LVL in 123,456 XP!" gives ("Wolf Slayer" to 7L),
        "   Zombie Slayer LVL 9 - LVL MAXED OUT!" gives ("Zombie Slayer" to 9L),
        "  LVL UP! ➜ Wolf Slayer LVL 8" gives ("Wolf Slayer" to 8L),
        "[MVP+] Somebody:    Wolf Slayer LVL 9 - LVL MAXED OUT!" gives null,
        "   » Talk to Maddox to claim your Wolf Slayer XP!" gives null,
        rule = Slayers::level,
    )
}
