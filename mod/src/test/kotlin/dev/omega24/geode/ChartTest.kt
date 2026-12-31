package dev.omega24.geode

import dev.omega24.geode.ui.components.Spot
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.chart
import net.minecraft.world.item.ItemStack
import org.junit.jupiter.api.TestFactory

/** A chart whose things leave each other no room says that it does not fit, so that the page shows a list instead. */
class ChartTest {
    private fun fits(vararg at: Pair<Int, Int>): Boolean {
        val spots = at.map { (x, y) -> Spot(x, y, ItemStack.EMPTY, "Hub", null, false) {} }
        return StyledComponents(TooltipItems.font, 1, 1).chart(WIDTH, 100, spots).run { least <= need }
    }

    @TestFactory
    fun `things without room for their names do not fit`() = table(
        Case("apart", listOf(100 to 50, 200 to 50), true),
        Case("on one spot in two rows", listOf(100 to 20, 100 to 80), true),
        Case("half a name apart", listOf(100 to 50, 133 to 50), false),
        Case("less than half a name apart", listOf(100 to 50, 120 to 50), false),
        Case("on one spot", listOf(100 to 50, 100 to 50), false),
        Case("at the left edge", listOf(0 to 50), false),
        Case("at the right edge", listOf(WIDTH to 50), false),
    ) { fits(*it.toTypedArray()) }

    private companion object {
        const val WIDTH = 300
    }
}
