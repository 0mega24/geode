package dev.omega24.geode.module.sacks

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.log
import dev.omega24.geode.data.Calculator
import dev.omega24.geode.data.MissingIngredients
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.Owned
import dev.omega24.geode.game.Sacks
import dev.omega24.geode.game.StandsFor
import dev.omega24.geode.game.StorageContents
import dev.omega24.geode.game.short
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.CanvasScreen
import dev.omega24.geode.ui.OriginalButton
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import kotlin.math.max

/** An item that you may want out of the sacks. A [wanted] of 0 is one without a number to reach. */
internal class Wish(val id: String, val wanted: Long) {
    val stack = SkyItems.stack(id)
    val name = SkyItems.name(id)
    val picture = ItemPicture()
    val here = Owned.carried(id)
    val stored = Sacks.count(id) ?: 0

    /** What is missing; without a number to reach, up to a full stack. */
    val fill get() = (if (wanted > 0) wanted - here else (stack.maxStackSize - here)).coerceIn(0, stored)

    fun pull(count: Long) = Sacks.pull(id, count.coerceAtMost(stored))

    companion object {
        /** The parts of the craft that a goal is, or the item itself. */
        fun goal(goal: Goal?): List<Wish> {
            val catalog = SkyItems.catalog ?: return emptyList()
            val id = goal?.let(Goals::id) ?: return emptyList()
            val amount = goal.amount.coerceAtLeast(1)
            val parts = MissingIngredients(catalog, Owned::carried).plan(id, amount).parts
            // Gems are crafted out of each other, but a goal for a gem means the gem.
            val isStored = (Sacks.count(id) ?: 0) > 0
            return if (parts.isEmpty() || isStored) listOf(Wish(id, amount)) else parts.map { Wish(it.id, it.wanted) }
        }
    }
}

/** The "Pull from sacks" screen of the look board. One click is one `/gfs`, and nothing follows by itself. */
internal class PullScreen(private val search: String) :
    CanvasScreen("Pull from sacks"),
    CoversHud,
    StandsFor {
    override val command = "/sacks"
    override val spare get() = OriginalButton.beside(left, top)

    private enum class From(val title: String) {
        GOAL("My goal"),
        RECIPE("A recipe"),
        FAVOURITES("Favourites"),
        SEARCH("Search"),
    }

    private enum class Take(val title: String) {
        FILL("Fill what is missing"),
        STACK("One stack"),
        ALL("Fill inventory"),
        TYPED("Type amount"),
    }

    private var from = when {
        search.isNotEmpty() -> From.SEARCH
        Goals.all.isNotEmpty() -> From.GOAL
        Favourites.all.isNotEmpty() -> From.FAVOURITES
        else -> From.SEARCH
    }
    private var take = Take.FILL
    private var wishes = emptyList<Wish>()
    private var scroll = 0
    private var ticks = 0
    private lateinit var words: EditBox
    private lateinit var amount: EditBox
    private val scope = Scope("pull") { log.error("The sacks screen did not hear about new items", it) }

    private val left get() = (width - WIDTH) / 2
    private val top get() = (height - HEIGHT) / 2 - 7
    private val list get() = top + 50

    override fun init() {
        super.init()
        val font = Minecraft.getInstance().font
        val typed = if (::words.isInitialized) words.value else search
        words = EditBox(font, left + 184, top + 6, WIDTH - 191, 16, Component.literal("Search"))
        words.setHint(Component.literal("Name of the item"))
        words.value = typed
        words.setResponder {
            scroll = 0
            read()
        }
        amount = EditBox(font, left + 7, top + HEIGHT - 20, 120, 14, Component.literal("Amount"))
        amount.setHint(Component.literal("such as 2x64"))
        addRenderableWidget(words)
        addRenderableWidget(amount)
        scope.stop()
        with(scope) { StorageContents.changed.listen { read() } }
        choose(from)
    }

    override fun removed() {
        scope.stop()
        super.removed()
    }

    override fun tick() {
        // What you carry changes without a word.
        if (++ticks % 10 == 0) read()
    }

    private fun choose(new: From) {
        from = new
        scroll = 0
        words.visible = from == From.SEARCH
        amount.visible = take == Take.TYPED
        focused = if (words.visible) words else null
        read()
    }

    private fun read() {
        wishes = when (from) {
            From.GOAL -> Wish.goal(Goals.all.firstOrNull())
            From.RECIPE -> Wish.goal(Goals.looked)
            From.FAVOURITES -> Favourites.all.map { Wish(it, 0) }
            From.SEARCH -> found()
        }
        scroll = scroll.coerceIn(0, max(0, (wishes.size + COLUMNS - 1) / COLUMNS - ROWS))
    }

    /** The most first, as that is what you mostly look for. */
    private fun found(): List<Wish> {
        val all = words.value
            .lowercase()
            .split(' ')
            .filter { it.isNotEmpty() }
        return Sacks.all.entries
            .filter { it.value > 0 }
            .sortedByDescending { it.value }
            .map { it.key }
            .filter { id ->
                SkyItems
                    .stack(id)
                    .hoverName.string
                    .lowercase()
                    .let { name -> all.all { it in name } }
            }.take(MOST)
            .map { Wish(it, 0) }
    }

    private fun count(wish: Wish): Long = when (take) {
        Take.FILL -> wish.fill
        Take.STACK -> wish.stack.maxStackSize.toLong()
        Take.ALL -> room(wish)
        Take.TYPED -> typed()
    }.coerceAtMost(if (Sacks.isReady) wish.stored else 0)

    private fun typed() = (Calculator.of(amount.value) ?: amount.value.toDoubleOrNull() ?: 0.0)
        .toLong()
        .coerceAtLeast(0)

    private fun room(wish: Wish): Long {
        val inventory = Minecraft.getInstance().player?.inventory ?: return 0
        return (0 until 36).map(inventory::getItem).count { it.isEmpty }.toLong() * wish.stack.maxStackSize
    }

    override fun Canvas.draw() {
        at(left.toFloat(), top.toFloat()) { tile(WIDTH, HEIGHT, Theme.panel) }
        at(left + 7f, top + 6f, 2f) { text("Pull from sacks", 0, 0) }
        text("Fill for", left + 7, top + 31, Theme.quiet)
        val wide = (WIDTH - 14 - 40 - 3 * GAP) / 4
        From.entries.forEachIndexed { i, one ->
            button(one.title, left + 47 + i * (wide + GAP), top + 27, wide, 17, one == from) { choose(one) }
        }
        wishes.drop(scroll * COLUMNS).take(ROWS * COLUMNS).forEachIndexed { i, wish ->
            wish(wish, left + 7 + i % COLUMNS * (CARD + GAP), list + i / COLUMNS * (CARD_HEIGHT + GAP))
        }
        if (wishes.isEmpty()) text(nothing(), left + 9, list + 6, Theme.quiet)
        val y = list + ROWS * (CARD_HEIGHT + GAP) + 2
        val each = (WIDTH - 14 - 3 * GAP) / 4
        Take.entries.forEachIndexed { i, one ->
            button(one.title, left + 7 + i * (each + GAP), y, each, 17, one == take) {
                take = one
                amount.visible = one == Take.TYPED
                focused = if (amount.visible) amount else null
            }
        }
        val help = if (take == Take.TYPED) "" else "One click sends one /gfs. Right click marks it for the HUD."
        text(help, left + 8, y + 23, Theme.quiet)
        val goal = if (from == From.GOAL) {
            Goals.all.firstOrNull()
        } else if (from == From.RECIPE) {
            Goals.looked
        } else {
            null
        }
        goal?.let {
            val name = font.plainSubstrByWidth("$it", 170)
            textRight(name, left + WIDTH - 8, top + 10, Theme.quiet)
        }
    }

    private fun nothing() = when (from) {
        From.GOAL -> "You have no goal yet: /geode goals add 80 Flawless Ruby"
        From.RECIPE -> "Look at a recipe first: C on an item, or /geode craft Divan's Drill"
        From.FAVOURITES -> "Right click on an item in the search to mark it."
        From.SEARCH -> "Nothing with this name. Geode knows a sack once you have opened it."
    }

    private fun Canvas.wish(wish: Wish, x: Int, y: Int) {
        val count = count(wish)
        val isDone = wish.wanted > 0 && wish.here >= wish.wanted
        val isOver = count > 0 && over(x, y, CARD, CARD_HEIGHT)
        spot(x, y, CARD, CARD_HEIGHT, if (isOver) Theme.cardEdge else Theme.slot)
        wish.picture.draw(graphics, wish.stack, x + 5, y + 5)
        val isMarked = wish.id in Favourites.all
        val color = if (isMarked) {
            Theme.title
        } else if (count > 0) {
            Theme.text
        } else {
            Theme.dark
        }
        text(font.plainSubstrByWidth(wish.name, CARD - 28), x + 25, y + 4, color)
        val have = short(wish.here.toDouble()) + if (wish.wanted > 0) "/${short(wish.wanted.toDouble())}" else ""
        text(
            have,
            x + 25,
            y + 14,
            if (isDone) {
                Theme.green
            } else if (wish.wanted > 0) {
                Theme.title
            } else {
                Theme.quiet
            },
        )
        val stored = when {
            isOver -> "take ${short(count.toDouble())}"
            isDone -> "done"
            wish.stored == 0L -> "none left"
            else -> "${Sacks.sign(wish.id)}${short(wish.stored.toDouble())} in sacks"
        }
        textRight(stored, x + CARD - 5, y + 14, if (isOver) Theme.aqua else Theme.quiet)
        if (count > 0) spot(x, y, CARD, CARD_HEIGHT) { wish.pull(count) }
        if (over(x, y, CARD - 28, CARD_HEIGHT) && font.width(wish.name) > CARD - 28) {
            graphics.setTooltipForNextFrame(font, wish.stack, mouseX, mouseY)
        }
    }

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean): Boolean {
        if (event.button() != RIGHT) return super.mouseClicked(event, isDouble)
        val column = (event.x().toInt() - left - 7).floorDiv(CARD + GAP)
        val row = (event.y().toInt() - list).floorDiv(CARD_HEIGHT + GAP)
        if (column !in 0 until COLUMNS || row !in 0 until ROWS) return false
        wishes.getOrNull((scroll + row) * COLUMNS + column)?.let { Favourites.turn(it.id) }
        read()
        return true
    }

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double): Boolean {
        scroll -= amount.toInt()
        read()
        return true
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        // Enter in a box means "I am done with typing".
        if (event.isConfirmation && focused is EditBox) {
            focused = null
            return true
        }
        return super.keyPressed(event)
    }

    private companion object {
        const val WIDTH = 416
        const val HEIGHT = 190
        const val COLUMNS = 3
        const val ROWS = 3
        const val GAP = 4
        const val CARD = (WIDTH - 14 - (COLUMNS - 1) * GAP) / COLUMNS
        const val CARD_HEIGHT = 27
        const val MOST = 60
        const val RIGHT = 3
    }
}
