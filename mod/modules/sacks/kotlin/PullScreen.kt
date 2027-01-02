package dev.omega24.geode.module.sacks

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.grouped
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
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.CanvasScreen
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.MenuPage
import dev.omega24.geode.ui.components.PageFit
import dev.omega24.geode.ui.components.PageFoot
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StillParts
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.Tip
import dev.omega24.geode.ui.components.button
import dev.omega24.geode.ui.components.exact
import dev.omega24.geode.ui.components.field
import dev.omega24.geode.ui.components.picture
import dev.omega24.geode.ui.components.plate
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

/** An item that you may want out of the sacks. A [wanted] of 0 is one without a number to reach. */
internal class Wish(val id: String, val wanted: Long) {
    val stack = SkyItems.stack(id)
    val name = SkyItems.name(id)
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
internal class PullScreen(search: String) :
    CanvasScreen("Pull from sacks"),
    CoversHud,
    StandsFor {
    override val command = "/sacks"
    override val spare get() = page.spare

    private enum class From(val title: String) {
        GOAL("My goal"),
        RECIPE("Recipe"),
        FAVOURITES("Favorites"),
        SEARCH("Search"),
    }

    private enum class Take(val title: String) {
        FILL("Fill missing"),
        STACK("One stack"),
        ALL("Fill inventory"),
        TYPED("Type amount"),
    }

    private var from = when {
        search.isNotEmpty() -> From.SEARCH
        Goals.now != null -> From.GOAL
        Favourites.all.isNotEmpty() -> From.FAVOURITES
        else -> From.SEARCH
    }
    private var take = Take.FILL
    private var wishes = emptyList<Wish>()
    private var ticks = 0
    private val words = box("Search") { restart() }
    private val amount = box("Amount") { page.renew() }

    /** What a right click on a card marks. */
    private val marks = HashMap<Press, String>()
    private val scope = Scope("pull") { log.error("The sacks screen did not hear about new items", it) }
    private val page = MenuPage(
        PageFoot(hasSpare = true),
        WIDTH..WIDTH,
        still = StillParts(top = { head() }, foot = { foot() }),
        fit = PageFit(isFull = true, most = HEIGHT),
    ) {
        if (wishes.isEmpty()) text("§7${nothing()}") else grid(wishes.map { card(it) }, COLUMNS)
    }

    private fun box(name: String, changed: () -> Unit) =
        EditBox(Minecraft.getInstance().font, 0, 0, WIDTH, 9, Component.literal(name)).apply {
            setBordered(false)
            setResponder { changed() }
        }

    init {
        words.value = search
    }

    override fun init() {
        scope.stop()
        with(scope) { StorageContents.changed.listen { read() } }
        read()
    }

    override fun setInitialFocus() {
        focused = if (take == Take.TYPED) amount else words.takeIf { from == From.SEARCH }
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
        focused = words.takeIf { from == From.SEARCH }
        restart()
    }

    private fun restart() {
        page.restart()
        read()
    }

    private fun read() {
        wishes = when (from) {
            From.GOAL -> Wish.goal(Goals.now)
            From.RECIPE -> Wish.goal(Goals.looked)
            From.FAVOURITES -> Favourites.all.map { Wish(it, 0) }
            From.SEARCH -> found()
        }
        marks.clear()
        page.renew()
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

    override fun Canvas.draw() = page.draw(this, this@PullScreen)

    private fun StyledComponents.head(): Box {
        val goal = when (from) {
            From.GOAL -> Goals.now
            From.RECIPE -> Goals.looked
            From.FAVOURITES, From.SEARCH -> null
        }
        val ways = From.entries.map { one -> button(one.title, one == from) { choose(one) } }
        val parts = listOfNotNull(
            headline("Pull from sacks", goal?.let { "§7$it" }.orEmpty()),
            pictured(row("§7Fill for"), flow(ways)),
            if (from == From.SEARCH) field(words, "Item name") else null,
        )
        return groups(*parts.toTypedArray())
    }

    private fun StyledComponents.foot(): Box {
        val ways = Take.entries.map { one ->
            button(one.title, one == take) {
                take = one
                focused = amount.takeIf { one == Take.TYPED }
                page.renew()
            }
        }
        val below = if (take == Take.TYPED) {
            field(amount, "e.g. 2x64")
        } else {
            text("§7Click sends /gfs. Right-click pins it to the HUD.")
        }
        return groups(flow(ways), below)
    }

    private fun nothing() = when (from) {
        From.GOAL -> "No goals yet: /geode goals add 80 Flawless Ruby"
        From.RECIPE -> "View a recipe first: C on an item, or /geode craft Divan's Drill"
        From.FAVOURITES -> "Right-click a search result to pin it."
        From.SEARCH -> "Nothing found. Open a sack once to load it."
    }

    private fun StyledComponents.card(wish: Wish): Box {
        val count = count(wish)
        val isDone = wish.wanted > 0 && wish.here >= wish.wanted
        val color = if (wish.id in Favourites.all) {
            "§e"
        } else if (count > 0) {
            "§f"
        } else {
            "§8"
        }
        val reached = if (isDone) {
            "§a"
        } else if (wish.wanted > 0) {
            "§e"
        } else {
            "§7"
        }
        val goal = if (wish.wanted > 0) "/${short(wish.wanted.toDouble())}" else ""
        val have = "$reached${short(wish.here.toDouble())}$goal"
        val stored = when {
            isDone -> "done"
            wish.stored == 0L -> "none left"
            else -> "${Sacks.sign(wish.id)}${short(wish.stored.toDouble())} in sacks"
        }
        val tip = Tip { graphics, beside -> beside.say(graphics, exact(wish, count)) }
        val press = Press(tip) {
            wish.pull(count)
            read()
        }
        marks[press] = wish.id
        val lines = rows(row(color + wish.name), ends(row(have), row("§7$stored")))
        return plate(pictured(picture(wish.stack), lines), press = press, around = Space.NEAR)
    }

    /** All numbers of its card, which are short there. */
    private fun exact(wish: Wish, count: Long) = listOfNotNull(
        if (wish.wanted > 0) exact(wish.here, wish.wanted, wish.name) else exact(wish.here, wish.name),
        "§7${grouped(wish.stored)} in sacks",
        if (count > 0) "§eClick to take ${grouped(count)}" else null,
    ).map(Theme::paint)

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean): Boolean {
        if (event.button() != InputConstants.MOUSE_BUTTON_RIGHT) return super.mouseClicked(event, isDouble)
        Favourites.turn(marks[page.pointed?.press ?: return false] ?: return false)
        read()
        return true
    }

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double) = page.wheel(amount)

    override fun keyPressed(event: KeyEvent): Boolean {
        // Enter in a box means "I am done with typing".
        if (event.isConfirmation && focused is EditBox) {
            focused = null
            return true
        }
        return super.keyPressed(event)
    }

    private companion object {
        /** In pixels of the game. */
        const val WIDTH = 420
        const val HEIGHT = 200
        const val COLUMNS = 3
        const val MOST = 60
    }
}
