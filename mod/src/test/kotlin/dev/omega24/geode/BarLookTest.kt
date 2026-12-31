package dev.omega24.geode

import dev.omega24.geode.hud.BarText
import dev.omega24.geode.module.bars.BarLook
import dev.omega24.geode.module.bars.Counting
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BarLookTest {
    @AfterEach
    fun reset() = BarText.reset()

    /** The directions are those of StatusBar of Skyblocker (LGPL-3.0). */
    @TestFactory
    fun `a quarter of a bar starts where it fills from`() = table(
        BarText.Fill.LEFT gives (0 to 0f),
        BarText.Fill.RIGHT gives (75 to 0.75f),
        BarText.Fill.MIDDLE gives (37 to 0.375f),
    ) {
        BarText.fill = it
        val part = BarLook.Part(0.25f, 0)
        BarText.start(100, part.size(100)) to part.start
    }

    @TestFactory
    fun `mana is written with its maximum`() = table(
        BarText.Between.SLASH gives "312/848",
        BarText.Between.SPACED gives "312 / 848",
        BarText.Between.LINE gives "312 | 848",
        BarText.Between.NONE gives "312",
    ) {
        BarText.between = it
        BarText.write("312", "848")
    }

    /** It only goes down, ends at the amount, and jumps there when it is off. */
    @Test
    fun `a number counts to its amount`() {
        var isSmooth = true
        val number = Counting { isSmooth }
        number.step(1_705)
        val seen = generateSequence { if (number.step(1_234)) number.value(1_234) else null }.take(100).toList()
        assertTrue(seen.size in 5..40, "$seen")
        assertEquals(seen.sortedDescending(), seen)
        assertEquals(1_234, seen.last())
        isSmooth = false
        number.step(900)
        assertEquals(900, number.value(900))
    }
}
