package dev.omega24.geode.module.menu

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.MenuPage
import dev.omega24.geode.ui.components.PageButton
import dev.omega24.geode.ui.components.PageFoot
import dev.omega24.geode.ui.components.SideCard
import dev.omega24.geode.ui.components.Sides
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.gap
import dev.omega24.geode.ui.components.slot
import dev.omega24.geode.ui.components.slots

/** A menu of the server as a page of the shared parts, which fits in every window: it can scroll. */
abstract class PagePlan(screen: GeodeMenu) : Plan(screen) {
    /** The slots that stand in the foot, because nothing else has a place for them. */
    protected abstract val away: List<Int>

    /** How wide it may be, in pixels of the game. */
    protected open val widths get() = 160..500

    /** Our own buttons behind them. */
    protected open val extra: List<PageButton> get() = emptyList()

    protected abstract fun StyledComponents.content(): Box

    /** What stands on a card of its own beside the content. */
    protected open val side: (StyledComponents.() -> Box)? get() = null

    private val page by lazy {
        MenuPage(
            PageFoot(FootButtons.of(screen, away, extra), hasSpare = true),
            widths,
            Sides(right = side?.let { SideCard(content = it) }),
        ) { content() }
    }

    /** A piece that tells about itself does so instead of the slot around it. */
    override val isSilent get() = page.pointed?.let { it.press.slot == null } == true
    override val isAtFoot get() = page.pointed?.press?.isAtFoot == true
    override val card get() = page.card
    override val edge get() = page.left
    override val hole get() = page.hole
    override val spare get() = page.spare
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

    /** Slots in which the game draws, in rows of [wide]. One that [isGone] is only a place. */
    protected fun StyledComponents.live(all: List<Int>, wide: Int = WIDE, isGone: (Int) -> Boolean = { false }) =
        slots(all.map { if (isGone(it)) gap() else slot(it) { canvas -> screen.drawSlot(canvas, it) } }, wide)

    /** Your own slots, and apart from them those in your hands. */
    protected fun StyledComponents.yours(): Box {
        val all = (screen.size until screen.menu.slots.size).toList()
        return groups(live(all.dropLast(WIDE)), live(all.takeLast(WIDE)))
    }

    /** The chest with its slots where Hypixel has them, but for what is in the foot, and yours below. */
    protected fun StyledComponents.chest(theirs: List<Int>) =
        groups(headline(screen.heading), live(theirs) { it in away || screen.isHidden(it) }, yours())

    /** The buttons of the chest that are not in [used]. */
    protected fun buttons(used: Collection<Int>) =
        (0 until screen.size).filter { it !in used && FootButtons.isButton(screen.stack(it)) }

    protected companion object {
        const val WIDE = 9
    }
}
