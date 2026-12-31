package dev.omega24.geode

import dev.omega24.geode.game.ActionBar
import dev.omega24.geode.game.ActionBar.NowAndMax
import dev.omega24.geode.game.ManaGuess
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The lines are recorded ones: with a drill in the hand, mana is missing. */
class ManaGuessTest {
    private val drill = ActionBar.read("§65,635/5,260\uE010     §29,280/25k Drill Fuel     §a300\uE008")

    private fun mana(now: Int) = ActionBar.read("§65,635/5,260\uE010     §a300\uE008     §b$now/448\uE003")

    @Test
    fun `mana goes on while Hypixel leaves it out, and the real one wins`() {
        val guess = ManaGuess()
        guess.read(mana(200), 0)
        guess.read(mana(218), 1000)
        for (time in 1500L..5000L step 50) {
            if (time % 500 == 0L) guess.read(drill, time)
            guess.tick(time)
        }
        // Four seconds of 18 each.
        assertEquals(290f, guess.amount!!.now.toFloat(), 2f)
        assertTrue(guess.isGuess)
        guess.read(ActionBar.read("§b-20 Mana (§6Maniac Miner§b)"), 5000)
        guess.read(ActionBar.read("§b-20 Mana (§6Maniac Miner§b)"), 5500)
        guess.tick(5500)
        assertEquals(279f, guess.amount!!.now.toFloat(), 2f)
        guess.read(mana(300), 6000)
        assertEquals(NowAndMax(300, 448), guess.amount)
        assertFalse(guess.isGuess)
    }
}
