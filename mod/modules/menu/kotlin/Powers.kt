package dev.omega24.geode.module.menu

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.plainName
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.LineText
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.details
import dev.omega24.geode.ui.components.line
import dev.omega24.geode.ui.components.oneOf
import net.minecraft.world.item.ItemStack

/** The powers of your accessories as a list, and beside it what the one under the mouse gives. */
class Powers private constructor(screen: GeodeMenu, slots: List<Int>, override val away: List<Int>) :
    PagePlan(screen) {
        private class Power(val slot: Int, val stack: ItemStack) {
            val entry = Entry.of(stack)
        }

        private val powers = slots.map { Power(it, screen.stack(it)) }
        private var shown = powers.indexOfFirst { it.entry.state == MenuItemState.CHOSEN }.coerceAtLeast(0)
        override val tip get() = if (pointed() >= 0) ItemStack.EMPTY else super.tip

        private fun pointed() = powers.indexOfFirst { it.slot == screen.hovered?.index }

        override fun StyledComponents.content() = groups(headline("Power"), grid(powers.map { line(it) }, COLUMNS))

        override val side: StyledComponents.() -> Box = {
            oneOf(powers.map { details(it.stack, it.entry.title, it.entry.details) }) {
                pointed().takeIf { it >= 0 }?.let { shown = it }
                shown
            }
        }

        /** The one you have is a pane of glass, which tells nothing. */
        private fun StyledComponents.line(power: Power) = line(
            if (Outfits.isPane(power.stack)) ItemStack.EMPTY else power.stack,
            LineText(power.entry.title),
            power.entry.state,
            Press(slot = power.slot),
        )

        companion object {
            private const val COLUMNS = 2
            private val MENU by HypixelValues.pattern("menus.powers")

            fun of(screen: GeodeMenu): Powers? {
                if (!MENU.matches(screen.name)) return null
                val all = (0 until screen.size).filter { slot ->
                    val stack = screen.stack(slot)
                    !stack.isEmpty && !GeodeMenu.isFiller(stack) && stack.plainName != "Close"
                }
                val (powers, buttons) = all.partition { it < screen.size - 9 }
                return if (powers.isEmpty()) null else Powers(screen, powers, buttons)
            }
        }
    }
