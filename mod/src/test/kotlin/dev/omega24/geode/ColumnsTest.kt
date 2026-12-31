package dev.omega24.geode

import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.FinishedLayout
import dev.omega24.geode.ui.components.StyledComponents
import org.junit.jupiter.api.TestFactory

/** Columns that cannot give way go below each other, also when the window is too narrow for one of them. */
class ColumnsTest {
    private fun stiff(wide: Int) = Box(wide) { FinishedLayout(emptyList(), wide, HIGH) }

    private fun height(room: Int) =
        with(StyledComponents(TooltipItems.font, 1, 1)) { columns(stiff(40), stiff(60)).lay(room).height }

    @TestFactory
    fun `columns as high as they stand`() = table(
        Case("beside each other", 104, HIGH),
        Case("below each other", 103, 2 * HIGH + 4),
        Case("wider than the window", 50, 2 * HIGH + 4),
    ) { height(it) }

    private companion object {
        const val HIGH = 10
    }
}
