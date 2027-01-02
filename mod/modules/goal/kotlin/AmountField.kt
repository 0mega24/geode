package dev.omega24.geode.module.goal

import dev.omega24.geode.core.readNumber
import dev.omega24.geode.data.Calculator
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.Goals
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.button
import dev.omega24.geode.ui.components.field
import net.minecraft.client.gui.components.EditBox

/** The level or amount of a goal: you write it, or go by one level or round number with - and +. */
internal class AmountField(val box: EditBox) {
    fun show(goal: Goal) {
        box.value = if (goal.amount == 0L) "" else "${goal.amount}"
    }

    /** What stands there; null while that is no number which [goal] can have. */
    fun read(goal: Goal): Long? {
        val new = (Calculator.of(box.value) ?: readNumber(box.value))?.toLong() ?: return null
        return new.takeIf { it > 0 && Goals.canReach(goal.copy(amount = it)) }
    }

    fun StyledComponents.all(goal: Goal): Box {
        fun step(from: (Goal) -> Long) {
            box.value = "${from(goal.copy(amount = read(goal) ?: goal.amount))}"
        }
        val line = toolbar(
            listOf(button("-") { step(Goals::less) }),
            field(box, "e.g. 2x64"),
            listOf(button("+") { step(Goals::more) }),
        )
        return pictured(row(if (goal.kind.isLevel) "§7Level" else "§7Amount"), line)
    }
}
