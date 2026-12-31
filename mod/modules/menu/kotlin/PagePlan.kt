package dev.omega24.geode.module.menu

import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.MenuPage
import dev.omega24.geode.ui.components.PageButton
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.Rail as PageRail

/** A menu of the server as a page of the shared parts, which fits in every window: it can scroll. */
abstract class PagePlan(screen: GeodeMenu) : Plan(screen) {
    /** The slots that stand on the rail, because nothing else has a place for them. */
    protected abstract val away: List<Int>

    /** Our own buttons below them. */
    protected open val extra: List<PageButton> get() = emptyList()

    protected abstract fun StyledComponents.content(): Box

    private val page by lazy {
        val theirs = away.map { PageButton(screen.stack(it), screen.stack(it).plainName, slot = it) }
        MenuPage(PageRail(buttons = theirs + extra), WIDTHS) { content() }
    }

    override val isWhole get() = true
    override val card get() = page.card
    override val edge get() = page.left
    override val hole get() = page.hole
    override val width get() = card.width()
    override val height get() = card.height()

    override fun place(move: (Int, Int, Int) -> Unit) {
        arrange()
        for ((slot, at) in page.slots) {
            val (x, y) = at.left() - card.left() to at.top() - card.top()
            tiles += Tile(x, y, x, y, at.width(), at.height())
            move(slot, x, y)
        }
    }

    private fun arrange() = page.arrange(screen.text, screen.width, screen.height, screen.guiScale)

    override fun Canvas.draw() {
        if (arrange()) screen.arrange()
        at(-screen.left.toFloat(), -screen.top.toFloat()) { page.draw(this, screen) }
    }

    override fun scroll(by: Int) = page.wheel(-by.toDouble())

    /** The server changed something while you were further down. */
    fun follow(other: PagePlan) = page.follow(other.page)

    /** The buttons of the chest that are not in [used]. */
    protected fun buttons(used: Collection<Int>) = (0 until screen.size).filter { slot ->
        val stack = screen.stack(slot)
        slot !in used && !stack.isEmpty && !Outfits.isPane(stack) && !GeodeMenu.isFiller(stack)
    }

    private companion object {
        val WIDTHS = 160..500
    }
}
