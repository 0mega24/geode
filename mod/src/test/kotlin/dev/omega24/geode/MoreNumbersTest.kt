package dev.omega24.geode

import dev.omega24.geode.game.ActionBar
import dev.omega24.geode.game.ActionBar.NowAndMax
import dev.omega24.geode.module.bars.MoreNumbers
import kotlin.test.Test
import kotlin.test.assertEquals

class MoreNumbersTest {
    private val numbers = MoreNumbers()

    /** A line without the defense, as while a skill stands there, keeps what was said; another island does not. */
    @Test
    fun `defense makes your health go further`() {
        val health = NowAndMax(1_234, 1_705)
        assertEquals(null, numbers.effective(health))
        numbers.read(ActionBar(defense = 270))
        numbers.read(ActionBar())
        assertEquals(4_566, numbers.effective(health))
        assertEquals(73.0, numbers.reduction!!, 0.05)
        numbers.leave()
        assertEquals(null, numbers.reduction)
    }

    @Test
    fun `the change is that of a second`() {
        val changes = (0 until 80).mapNotNull { numbers.tick(NowAndMax(if (it < 30) 1_705 else 1_234, 1_705)) }
        assertEquals(listOf(-471), changes)
    }
}
