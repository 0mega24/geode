package dev.omega24.geode.ui

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Setting
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Layout
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent

/**
 * Moves the parts of the real HUD. A part is dropped into a column and joins what stands there, so one part can
 * never cover another. [parent] comes back after it.
 */
class HudEditor(private val parent: Screen?) : CanvasScreen("Move HUD") {
    private var chosen: HudPart? = null
    private var choosesIslands = false

    /** Shows where it stands in place of its settings. */
    private var isPlacing = false
    private val options = OptionList(clicks)
    private var scroll = 0

    /** How far the part was dragged; null while the mouse is up. */
    private var dragged: Pair<Double, Double>? = null

    /** In place of the title, until you choose or drag again. */
    private var note: String? = null

    /** The part that was just dropped, and the frames until it is clear whether its new place has room for it. */
    private var landed: HudPart? = null
    private var frames = 0

    /** Each step holds the settings as they were before it. */
    private val steps = ArrayDeque<List<Pair<Setting<*>, String>>>()

    /** Beside the part that you chose, so you see it change; without room there, in the middle. */
    private val panelX: Int
        get() {
            val rect = chosen?.let(::rect) ?: return (width - WIDTH) / 2
            return when {
                rect.right() + GAP + WIDTH <= width -> rect.right() + GAP
                rect.left() - GAP - WIDTH >= 0 -> rect.left() - GAP - WIDTH
                else -> (width - WIDTH) / 2
            }
        }
    private val panelY: Int
        get() {
            val rect = chosen?.let(::rect) ?: return height / 4
            val isBeside = panelX >= rect.right() || panelX + WIDTH <= rect.left()
            return if (isBeside) rect.top().coerceIn(4, maxOf(4, height - HEIGHT - 22)) else height / 4
        }

    private fun settings(part: HudPart) = Modules.all().firstOrNull { it.module.id == Hud.owner(part) }

    override fun onClose() = minecraft.gui.setScreen(parent)

    override fun removed() {
        Hud.lifted = null
        Hud.panel = null
        super.removed()
    }

    private fun rect(part: HudPart): ScreenRectangle? = Hud.drawn[part]

    override fun Canvas.draw() {
        checkLanding()
        val part = chosen
        val drag = dragged
        Hud.lifted = if (part != null && drag != null) Triple(part, drag.first.toInt(), drag.second.toInt()) else null
        for (one in Hud.movable) outline(one)
        // The panel would lie where you want to go.
        if (part != null && drag != null) {
            Hud.panel = null
            return target(part, drag)
        }
        val top = panelY
        Hud.panel = ScreenRectangle(panelX, top, WIDTH, HEIGHT) to part
        at(panelX.toFloat(), top.toFloat()) { tile(WIDTH, HEIGHT, Theme.panel) }
        spot(panelX, top, WIDTH, HEIGHT) {}
        if (part == null) {
            all(top)
        } else {
            val info = settings(part)?.takeIf { it.settings.isNotEmpty() }
            text(note ?: part.title, panelX + PAD, top + 10, Theme.title)
            if (info != null) {
                val x = panelX + WIDTH - PAD
                button("Settings", x - 104, top + 6, 54, 14, !isPlacing) { isPlacing = false }
                button("Place", x - 48, top + 6, 48, 14, isPlacing) { isPlacing = true }
            }
            when {
                info != null && !isPlacing -> settings(info, top + 26)
                choosesIslands -> islands(part.layout, top + 28)
                else -> choices(part.layout, top + 28)
            }
        }
        buttons(part, top + HEIGHT - 20)
    }

    private fun Canvas.settings(info: Modules.Info, top: Int) {
        val room = HEIGHT - 26 - 24
        val width = WIDTH - 2 * PAD - 4
        val height = options.height(info.settings, width)
        scroll = scroll.coerceIn(0, maxOf(0, height - room))
        val x = panelX + PAD
        options.draw(this, info.module.id, info.settings, x, top - scroll, width, top - 1..top + room + 1)
        // How far down you are, when it is longer than the panel.
        if (height > room) {
            fill(x + width + 3, top, 1, room, Theme.meter)
            fill(x + width + 3, top + scroll * room / height, 1, room * room / height, Theme.quiet)
        }
    }

    private fun Canvas.outline(part: HudPart) {
        val rect = rect(part) ?: return
        val isChosen = part === chosen
        val drag = dragged?.takeIf { isChosen }
        val x = rect.left() - 2 + (drag?.first?.toInt() ?: 0)
        val y = rect.top() - 2 + (drag?.second?.toInt() ?: 0)
        val width = rect.width() + 4
        val height = rect.height() + 4
        val color = if (isChosen) Theme.title else Theme.quiet
        for (i in 0 until width step 4) {
            fill(x + i, y, 2, 1, color)
            fill(x + i, y + height - 1, 2, 1, color)
        }
        for (i in 0 until height step 4) {
            fill(x, y + i, 1, 2, color)
            fill(x + width - 1, y + i, 1, 2, color)
        }
        if (isChosen) {
            for (cornerX in listOf(x - 1, x + width - 2)) {
                for (cornerY in listOf(y - 1, y + height - 2)) fill(cornerX, cornerY, 3, 3, Theme.text)
            }
        }
        spot(x, y, width, height) {
            chosen = part
            note = null
            choosesIslands = false
            scroll = 0
        }
        // All names at once would lie over the other parts, and the panel has the name of the chosen one.
        if (isChosen || !over(x, y, width, height)) return
        // The name goes where the screen has room: beside it, or on top at the right edge.
        val name = font.width(part.title) + 4
        val isRight = x + width + name > this@HudEditor.width
        val nameX = if (isRight) x + width - name else x + width
        val nameY = if (isRight) (y - 10).coerceAtLeast(0) else y
        fill(nameX, nameY, name, 10, Theme.strip)
        text(part.title, nameX + 2, nameY + 1, color)
    }

    /** All parts, also those that have nothing to show at this moment. */
    private fun Canvas.all(top: Int) {
        at(panelX + PAD.toFloat(), top + 6f, 2f) { text("Move HUD", 0, 0) }
        val parts = Hud.movable.sortedBy { it.title }
        val width = (WIDTH - 2 * PAD - 4) / 3
        parts.forEachIndexed { i, part ->
            val isHidden = part.layout.hidden.value == Layout.NOWHERE
            button(
                if (isHidden) "§8${part.title}" else part.title,
                panelX + PAD + i % 3 * (width + 2),
                top + 28 + i / 3 * 16,
                width,
                14,
            ) {
                chosen = part
                note = null
            }
        }
        text("Click a part to change it.", panelX + PAD, top + HEIGHT - 32, Theme.quiet)
    }

    private fun Canvas.choices(layout: Layout, top: Int) {
        var y = top

        fun row(name: String, vararg choices: Triple<String, Boolean, () -> Unit>) {
            text(name, panelX + PAD, y + 3, Theme.quiet)
            val room = WIDTH - 2 * PAD - NAMES
            val width = (room - (choices.size - 1) * 2) / choices.size
            choices.forEachIndexed { i, (text, isChosen, click) ->
                button(text, panelX + PAD + NAMES + i * (width + 2), y, width, 14, isChosen, click)
            }
            y += 16
        }

        fun pick(setting: Setting<*>, text: String, value: String) =
            Triple(text, setting.shown == value, { change { setting.set(value) } })
        layout.card?.let { row("Look", pick(it, "Card", "on"), pick(it, "Text only", "off")) }
        layout.size.let {
            row("Size", pick(it, "Small", "small"), pick(it, "Normal", "normal"), pick(it, "Large", "large"))
        }
        layout.column?.let { row("Column", pick(it, "Left", "left"), pick(it, "Right", "right")) }
        layout.menus?.let { row("In menus", pick(it, "Stays", "on"), pick(it, "Goes away", "off")) }
        val hidden = layout.hidden.value
        row(
            "Show in",
            Triple("Everywhere", hidden.isEmpty(), { change { layout.hidden.set("") } }),
            Triple("Choose", hidden.isNotEmpty() && hidden != Layout.NOWHERE, { choosesIslands = true }),
        )
        val help = if (layout.column != null) "Drag it up or down, or to the other side." else "It has a fixed place."
        text(help, panelX + PAD, y + 2, Theme.quiet)
    }

    private fun Canvas.islands(layout: Layout, top: Int) {
        val gone = layout.hiddenIn()
        val width = (WIDTH - 2 * PAD - 4) / 3
        ISLANDS.forEachIndexed { i, island ->
            val isHere = layout.hidden.value != Layout.NOWHERE && island !in gone
            button(island, panelX + PAD + i % 3 * (width + 2), top + i / 3 * 14, width, 13, isHere) {
                val new = if (layout.hidden.value == Layout.NOWHERE) {
                    ISLANDS - island
                } else if (isHere) {
                    gone + island
                } else {
                    gone - island
                }
                change { layout.hidden.set(new.joinToString(", ")) }
            }
        }
    }

    private fun Canvas.buttons(part: HudPart?, y: Int) {
        val width = (WIDTH - 2 * PAD - 4) / 3
        val isHidden = part?.layout?.hidden?.value == Layout.NOWHERE
        if (part != null) {
            button(if (isHidden) "Show" else "Hide", panelX + PAD, y, width, 14) {
                change { part.layout.hidden.set(if (isHidden) "" else Layout.NOWHERE) }
            }
        }
        button("Undo", panelX + PAD + width + 2, y, width, 14) {
            undo()
        }
        button(if (part == null) "Done" else "Back", panelX + PAD + 2 * (width + 2), y, width, 14) {
            if (choosesIslands) {
                choosesIslands = false
            } else if (part != null) {
                chosen = null
            } else {
                onClose()
            }
        }
    }

    /** Remembers everything that [run] may touch. */
    private fun change(run: () -> Unit) {
        val before = Hud.movable.flatMap { it.layout.all }.map { it to it.shown }
        run()
        val changed = before.filter { (setting, old) -> setting.shown != old }
        if (changed.isNotEmpty()) steps.addLast(changed)
    }

    override fun keyPressed(event: KeyEvent) = options.keyPressed(event) || super.keyPressed(event)

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean) =
        options.mouseClicked(event) || super.mouseClicked(event, isDouble)

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double): Boolean {
        scroll -= (amount * OptionList.LINE).toInt()
        return true
    }

    override fun mouseDragged(event: MouseButtonEvent, byX: Double, byY: Double): Boolean {
        if (chosen == null || event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false
        val old = dragged
        if (old == null) {
            // Only a drag that starts on the part moves it.
            val rect = rect(chosen!!) ?: return false
            if (!rect.containsPoint(event.x().toInt(), event.y().toInt())) return false
            note = if (chosen!!.layout.column == null) "It cannot be moved" else null
            if (note != null) return true
        }
        dragged = (old?.first ?: 0.0) + byX to (old?.second ?: 0.0) + byY
        return true
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        options.mouseReleased()
        val part = chosen
        val (byX, byY) = dragged ?: return super.mouseReleased(event)
        dragged = null
        val rect = part?.let(::rect) ?: return true
        val before = steps.size
        drop(part, isLeft(rect, byX), rect.top() + byY)
        if (steps.size > before) {
            landed = part
            frames = 3
        }
        return true
    }

    private fun isLeft(rect: ScreenRectangle, byX: Double) = rect.left() + byX + rect.width() / 2 < width / 2

    /** A column that is full does not show what you add to it, so the part goes back. */
    private fun checkLanding() {
        val part = landed ?: return
        if (--frames > 0) return
        landed = null
        if (rect(part) != null) return
        undo()
        note = "No room there"
    }

    private fun undo() = steps.removeLastOrNull()?.forEach { (setting, old) -> setting.set(old) }

    /** A line where the part would stand if you let go now. */
    private fun Canvas.target(part: HudPart, drag: Pair<Double, Double>) {
        val rect = rect(part) ?: return
        val isLeft = isLeft(rect, drag.first)
        val (others, at) = place(part, isLeft, rect.top() + drag.second)
        val before = others.take(at).mapNotNull(::rect).lastOrNull()
        val after = others.drop(at).firstNotNullOfOrNull(::rect)
        val y = when {
            after != null -> after.top() - 3
            before != null -> before.bottom() + 1
            isLeft && part.home != Zone.CORNER -> Hud.LEFT_TOP - 3
            else -> Hud.MARGIN - 3
        }
        val x = if (isLeft) Hud.MARGIN else this@HudEditor.width - Hud.MARGIN - rect.width()
        fill(x, y, rect.width(), 2, Theme.title)
    }

    /** What stands in that column, and before which of them [part] goes: the first whose middle is lower than [top]. */
    private fun place(part: HudPart, isLeft: Boolean, top: Double): Pair<List<HudPart>, Int> {
        val zone = part.layout.zone(part.home, if (isLeft) "left" else "right")
        val others = Hud.movable.filter { it !== part && it.zone == zone }
        val at = others.indexOfFirst { other -> rect(other)?.let { it.top() + it.height() / 2 > top } == true }
        return others to if (at < 0) others.size else at
    }

    private fun drop(part: HudPart, isLeft: Boolean, top: Double) =
        change {
            val (others, at) = place(part, isLeft, top)
            part.layout.column!!.set(if (isLeft) "left" else "right")
            // The corner above the left column is a place of its own.
            if (part.zone == Zone.CORNER) return@change
            val order = others.toMutableList().apply { add(at, part) }
            order.forEachIndexed { i, one -> one.layout.row.set("$i") }
        }

    private companion object {
        const val WIDTH = 232
        const val HEIGHT = 154
        const val PAD = 7
        const val GAP = 8
        const val NAMES = 56

        /** As the tab list calls them. */
        val ISLANDS = listOf(
            "Private Island",
            "Hub",
            "Garden",
            "Gold Mine",
            "Deep Caverns",
            "Dwarven Mines",
            "Crystal Hollows",
            "Mineshaft",
            "The Park",
            "Moonglade Marsh",
            "The Farming Islands",
            "Spider's Den",
            "The End",
            "Crimson Isle",
            "Kuudra",
            "Backwater Bayou",
            "The Rift",
            "Dungeon Hub",
            "Catacombs",
            "Dark Auction",
            "Jerry's Workshop",
        )
    }
}
