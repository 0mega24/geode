package dev.omega24.geode

import dev.omega24.geode.game.Ability
import dev.omega24.geode.game.ActionBar
import dev.omega24.geode.game.ActionBar.NowAndMax
import dev.omega24.geode.game.ManaGuess
import dev.omega24.geode.module.bars.HealthNow
import org.junit.jupiter.api.TestFactory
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

    @Test
    fun `a click takes the mana at once, and only once`() {
        val guess = ManaGuess()
        guess.read(mana(200), 0)
        guess.click(50, 100)
        assertEquals(NowAndMax(150, 448), guess.amount)
        guess.click(200, 150)
        assertEquals(NowAndMax(150, 448), guess.amount)
        guess.read(ActionBar.read("§b-50 Mana (§6Instant Transmission§b)"), 200)
        guess.tick(1500)
        assertEquals(150f, guess.amount!!.now.toFloat(), 15f)
        // It did not work after all. That is no refill, so later it does not fill faster.
        guess.read(mana(200), 2000)
        guess.click(20, 2100)
        guess.read(mana(200), 2500)
        guess.tick(4500)
        assertEquals(218f, guess.amount!!.now.toFloat(), 2f)
    }

    @TestFactory
    fun `the tool says what a right click takes`() = table(
        listOf("Ability: Instant Transmission  RIGHT CLICK", "Teleport 8 blocks", "Mana Cost: 50") gives 50,
        listOf("Ability: Swing  LEFT CLICK", "Mana Cost: 50") gives null,
        listOf("Ability: Hop  RIGHT CLICK", "Hop.", "Ability: Swing  LEFT CLICK", "Mana Cost: 50") gives null,
        listOf("Mana Cost: 50") gives null,
        rule = Ability::cost,
    )

    private class Then(val rift: Boolean, val inGame: Float, val most: Float, val bar: NowAndMax? = null)

    @TestFactory
    fun `health goes by the action bar, and in the Rift by the hearts of the game`() = table(
        Case("logged in to the Rift", listOf(Then(true, 14f, 20f)), NowAndMax(14, 20)),
        Case("half a heart counts", listOf(Then(true, 13.2f, 20f)), NowAndMax(14, 20)),
        Case("not known yet", listOf(Then(false, 40f, 40f)), null),
        Case("a hit after the action bar", listOf(HUB, Then(false, 30f, 40f)), NowAndMax(3000, 4000)),
        Case("from the hub to the Rift", listOf(HUB, Then(true, 20f, 20f)), NowAndMax(20, 20)),
        Case("out of the Rift", listOf(HUB, Then(true, 20f, 20f), Then(false, 40f, 40f)), null),
    ) { steps ->
        val health = HealthNow()
        for (step in steps) {
            step.bar?.let { health.read(it, step.inGame) }
            health.tick(step.inGame, step.most, step.rift)
        }
        health.amount
    }

    private companion object {
        val HUB = Then(false, 40f, 40f, NowAndMax(4000, 4000))
    }
}
