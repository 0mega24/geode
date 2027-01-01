package dev.omega24.geode.test

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.MenuTheme
import dev.omega24.geode.hud.Space
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.FinishedLayout
import dev.omega24.geode.ui.components.Picture
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.button
import dev.omega24.geode.ui.components.plate
import dev.omega24.geode.ui.components.slot
import dev.omega24.geode.ui.components.slots
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** A fault that a page can have, put on the page of all components on purpose, and how [Measured] has to call it. */
enum class Plant(
    val fault: String,
    val piece: (StyledComponents.(number: String) -> Box)? = null,
    val ground: (Canvas.() -> Unit)? = null,
) {
    GAP("a gap of 3", { below(button("One") {}, button("Two") {}, 3) }),
    TWO_GAPS("lists of the same kind have gaps of 2 and 4", {
        val row = slots(List(3) { slot(ItemStack(Items.COAL)) }, 3)
        groups(row, row, row, text("Below"))
    }),
    TEXT_ON_TEXT("a text lies on a text", { below(row("One text"), row("Another text"), -4) }),
    TEXT_OUT_OF_CARD("a text runs out of its card", { wide("A text for which there is no room at all on this card") }),
    CUT_NUMBER("a text is cut", { row("You have 123,4..") }),
    BOX_ON_BOX("a box lies on a box", { below(button("One") {}, button("Two") {}, -5) }),
    OUT_OF_WINDOW("a box leaves the window", { button("One") {}.let { one -> Box { one.lay(it).moved(-FAR, 0) } } }),
    DASH_OUT_OF_WINDOW("a box leaves the window", ground = {
        at(0f, 0f, 1f / guiScale) { fill(SIDE, graphics.guiHeight() * guiScale - 1, 1, 4, MenuTheme.panel) }
    }),
    TITLE_TWICE("the same text 2 times", { headline("Details of a thing") }),
    BUTTON_TWICE("the same text 2 times", { below(button("The same") {}, button("The same") {}, Space.NEAR) }),
    LISTED_TWICE("the same text 2 times", {
        groups(list("One list", listOf(button("The same") {})), list("Another list", listOf(button("The same") {})))
    }),
    OFTEN_TWICE("the same text 2 times", {
        val same = button("The same") {}
        groups(list("Often used", listOf(same, same)), list("Another list", listOf(button("Another") {})))
    }),
    LINE_TWICE("the same text 2 times", { rows(fact("is in me"), fact("is in me or in it")) }),
    CARD_BELOW_SLOTS(
        "a gap of 6",
        { below(slots(List(3) { slot(ItemStack(Items.COAL)) }, 3), plate(row("A card")), 6) },
    ),
    GROWING("a box jumps when a number grows", { button(it) {} }),
    GROUND_TWICE("a ground lies on itself", ground = { pieces(-1) }),
    LINE_IN_GROUND("a ground has a line in it", ground = { pieces(1) }),
    ;

    private companion object {
        const val FAR = 10_000
        const val SIDE = 50

        /** [next] so many pixels of the game below what you see of [one]. */
        fun StyledComponents.below(one: Box, next: Box, gap: Int): Box {
            val unit = slot(ItemStack.EMPTY).need / Picture.SIDE
            return Box(maxOf(one.need, next.need)) { room ->
                val above = one.lay(room)
                val under = next.lay(room).moved(0, above.low + gap * unit)
                FinishedLayout(above.marks + under.marks, room, under.height, under.low)
            }
        }

        /** A card with a text that is broken into lines, of which the first is always the same. */
        fun StyledComponents.fact(more: String): Box {
            val (all, room) = text("One fact $more") to text("One fact").need
            return plate(Box(room) { all.lay(room) })
        }

        fun StyledComponents.wide(words: String) = row(words.repeat(3)).let { all -> Box { all.lay(all.need) } }

        /** A ground in two pieces, with [gap] pixels of the window between them: the page may be drawn small. */
        fun Canvas.pieces(gap: Int) = at(0f, 0f, 1f / guiScale) {
            val side = SIDE * guiScale
            fill(0, 0, side, side, MenuTheme.panel)
            fill(side + gap, 0, side, side, MenuTheme.panel)
        }
    }
}
