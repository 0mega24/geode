package dev.omega24.geode.ui

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Setting
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.HudPosition
import dev.omega24.geode.hud.HudPositions
import dev.omega24.geode.hud.Layout
import dev.omega24.geode.hud.MenuTheme
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.short
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.util.ARGB
import kotlin.math.ceil

/**
 * Moves the parts of the real HUD. A part stays where you drop it, or beside what is there already, so one part can
 * never cover another. [parent] comes back after it.
 */
class HudEditor(private val parent: Screen?) : CanvasScreen("Move HUD") {
    private var chosen: HudPart? = null
    private var choosesIslands = false

    /** Shows where it stands in place of its settings. */
    private var isPlacing = false
    private val options = OptionList()
    private var scroll = 0

    /** Where the mouse took hold of the chosen part; null when it did not. */
    private var grip: Grip? = null

    /** How far the part was dragged; null while the mouse is up. */
    private var dragged: Pair<Double, Double>? = null

    /** Whether a part goes to lines that are near. */
    private var snaps = true

    /** The part that the arrow keys move. The panel is away until the mouse moves, or it would lie on the part. */
    private var nudged: HudPart? = null

    /** In place of the title, until you choose or drag again. */
    private var note: String? = null

    /** The part that was just dropped, and the frames until it is clear whether its new place has room for it. */
    private var landed: HudPart? = null
    private var frames = 0

    /** Each step holds the settings as they were before it. */
    private val steps = ArrayDeque<List<Pair<Setting<*>, String>>>()

    /** Beside the part that you chose, so you see it change; without room there, where it hides the least of it. */
    private val panelX: Int
        get() {
            val rect = chosen?.let(::rect) ?: return (width - panelWidth) / 2
            return when {
                rect.right() + GAP + WIDTH <= width -> rect.right() + GAP
                rect.left() - GAP - WIDTH >= 0 -> rect.left() - GAP - WIDTH
                rect.left() + rect.right() < width -> width - WIDTH - Hud.MARGIN
                else -> Hud.MARGIN
            }
        }
    private val panelY: Int
        get() {
            val rect = chosen?.let(::rect) ?: return height / 4
            val isBeside = panelX >= rect.right() || panelX + WIDTH <= rect.left()
            val low = height - HEIGHT - Hud.STRIP_HEIGHT - Hud.MARGIN
            return when {
                isBeside -> rect.top().coerceIn(4, maxOf(4, low))
                rect.bottom() + GAP <= low -> rect.bottom() + GAP
                rect.top() - GAP - HEIGHT >= 0 -> rect.top() - GAP - HEIGHT
                else -> height / 4
            }
        }

    /** All parts by name, in columns. */
    private val columns get() = parts.sortedBy { it.title }.let { it.chunked(maxOf(1, (it.size + 2) / 3)) }

    /** Each column has room for its longest name, unless the window is too small for that. */
    private fun widths(columns: List<List<HudPart>>): List<Int> {
        val wide = columns.map { column -> column.maxOf { font.width(it.title) } + 8 }
        val room = width - 2 * PAD - 2 * GAP
        return if (wide.sum() <= room) wide else wide.map { room / wide.size }
    }

    private val panelWidth get() =
        if (chosen != null) WIDTH else maxOf(WIDTH, widths(columns).sumOf { it + 2 } - 2 + 2 * PAD)

    override fun onClose() = minecraft.gui.setScreen(parent)

    /** You look at the HUD and at the world behind it here, so nothing is darker. */
    override fun extractTransparentBackground(graphics: GuiGraphicsExtractor) = Unit

    override fun removed() {
        Hud.lifted = null
        Hud.panel = null
        Hud.sample = { false }
        super.removed()
    }

    override fun init() {
        // An empty part has a frame too, or you could not take hold of it.
        Hud.sample = { it === chosen || it.layout.free != null }
    }

    /** The strip is as wide as the screen and does not say so. */
    private fun rect(part: HudPart): ScreenRectangle? = Hud.drawn[part]?.let {
        if (part.zone == Zone.STRIP) ScreenRectangle(0, it.top(), width, it.height()) else it
    }

    override fun Canvas.draw() {
        checkLanding()
        val part = chosen
        val drag = dragged
        val target = if (part != null && drag != null) target(part, drag) else null
        val from = part?.let(::rect)
        Hud.lifted = if (target != null && from != null) {
            Triple(part, target.snap.x - from.left(), target.snap.y - from.top())
        } else {
            null
        }
        for (one in parts) outline(one)
        // The panel would lie where you want to go.
        if (target != null || (part != null && part === nudged)) {
            Hud.panel = null
            target?.let { guides(it) }
            return
        }
        val top = panelY
        Hud.panel = ScreenRectangle(panelX, top, panelWidth, HEIGHT) to part
        at(panelX.toFloat(), top.toFloat()) { tile(panelWidth, HEIGHT, Theme.panel) }
        spot(panelX, top, panelWidth, HEIGHT) {}
        if (part == null) {
            all(top)
        } else {
            val info = settings(part)
            text(note ?: part.title, panelX + PAD, top + 10, Theme.title)
            if (info != null) {
                val x = panelX + WIDTH - PAD
                button("Settings", x - 88, top + 6, 50, 14, !isPlacing) { isPlacing = false }
                button("Place", x - 36, top + 6, 36, 14, isPlacing) { isPlacing = true }
            }
            when {
                info != null && !isPlacing -> settings(info, top + 26)
                choosesIslands -> islands(part.layout, top + 28)
                else -> choices(part, top + 28)
            }
        }
        buttons(part, top + HEIGHT - 20)
    }

    private fun Canvas.settings(settings: List<Setting<*>>, top: Int) {
        val room = HEIGHT - 26 - 24
        val width = WIDTH - 2 * PAD - 4
        val height = options.height(settings, width)
        scroll = scroll.coerceIn(0, maxOf(0, height - room))
        val x = panelX + PAD
        options.keep(settings)
        options.draw(this, clicks, settings, x, top - scroll, width, top - 1..top + room + 1)
        // How far down you are, when it is longer than the panel.
        if (height > room) {
            fill(x + width + 3, top, 1, room, Theme.meter)
            fill(x + width + 3, top + scroll * room / height, 1, room * room / height, Theme.quiet)
        }
    }

    private fun Canvas.outline(part: HudPart) {
        val rect = rect(part) ?: return
        val isChosen = part === chosen
        val lifted = Hud.lifted?.takeIf { it.first === part }
        val x = rect.left() - 2 + (lifted?.second ?: 0)
        val y = rect.top() - 2 + (lifted?.third ?: 0)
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
            nudged = null
        }
        // Nothing of an empty part is there but its frame, so that has the name.
        if (!part.visible) {
            val name = font.short(part.title, rect.width())
            return text(name, x + 2 + (rect.width() - font.width(name)) / 2, y + (height - 8) / 2, color)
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
        val columns = columns
        // With all modules on there are many, and a line of text follows them.
        val rows = columns.firstOrNull()?.size ?: 1
        val step = minOf(16, (HEIGHT - 32 - 28) / rows)
        var x = panelX + PAD
        for ((column, width) in columns.zip(widths(columns))) {
            column.forEachIndexed { i, part ->
                val name = font.short(part.title, width - 4)
                val isHidden = part.layout.hidden.value == Layout.NOWHERE
                button(if (isHidden) "§8$name" else name, x, top + 29 + i * step, width, step - 2) {
                    chosen = part
                    note = null
                }
            }
            x += width + 2
        }
        text("Click a part to change it.", panelX + PAD, top + 29 + rows * step, Theme.quiet)
    }

    private fun Canvas.choices(part: HudPart, top: Int) {
        val layout = part.layout
        var y = top
        if (part.zone == Zone.STRIP) {
            WHY_FIXED.forEachIndexed { i, line -> text(line, panelX + PAD, top + i * 11, Theme.quiet) }
            return
        }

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
            Triple(text, setting.now() == value, { change { setting.set(value) } })
        // In the strip it has the ground of that.
        val card = layout.card.takeIf { layout.free != null || !part.inStrip }
        card?.let { row("Look", pick(it, "Card", "on"), pick(it, "Text only", "off")) }
        layout.size.let {
            row("Size", pick(it, "Small", "small"), pick(it, "Normal", "normal"), pick(it, "Large", "large"))
        }
        layout.way?.let { way ->
            row(
                "No room",
                *way.kind.choices
                    .map { pick(way, it.replaceFirstChar(Char::uppercase), it) }
                    .toTypedArray(),
            )
        }
        layout.least?.let { row("Smallest", pick(it, "Three quarters", "small"), pick(it, "As its size", "size")) }
        if (layout.free != null) {
            val name = if (layout.column != null) "Back to its column" else "Back to its usual place"
            row("Place", Triple(name, false, { change { layout.place.set("") } }))
        } else {
            layout.column?.let {
                val up = Triple("Up", false, { step(part, -1) })
                val down = Triple("Down", false, { step(part, 1) })
                row("Column", pick(it, "Left", "left"), pick(it, "Right", "right"), up, down)
            }
        }
        layout.menus?.let { row("In menus", pick(it, "Stays", "on"), pick(it, "Goes away", "off")) }
        val hidden = layout.hidden.value
        row(
            "Show in",
            Triple("Everywhere", hidden.isEmpty(), { change { layout.hidden.set("") } }),
            Triple("Choose", hidden.isNotEmpty() && hidden != Layout.NOWHERE, { choosesIslands = true }),
        )
        text("Drag it anywhere, or use the arrow keys.", panelX + PAD, y + 2, Theme.quiet)
    }

    private fun Canvas.islands(layout: Layout, top: Int) {
        val gone = layout.hiddenIn()
        val width = (WIDTH - 2 * PAD - 4) / 3
        Layout.ISLANDS.forEachIndexed { i, island ->
            val isHere = layout.hidden.value != Layout.NOWHERE && island !in gone
            button(island, panelX + PAD + i % 3 * (width + 2), top + i / 3 * 14, width, 13, isHere) {
                val new = if (layout.hidden.value == Layout.NOWHERE) {
                    Layout.ISLANDS - island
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
        val width = (panelWidth - 2 * PAD - 6) / 4

        fun button(i: Int, text: String, click: () -> Unit) =
            button(text, panelX + PAD + i * (width + 2), y, width, 14, click = click)
        if (part == null) {
            button(0, if (snaps) "Snap: on" else "Snap: off") { snaps = !snaps }
            button(1, "Reset all") { reset(Hud.movable) }
        } else if (part.zone != Zone.STRIP) {
            val isHidden = part.layout.hidden.value == Layout.NOWHERE
            button(0, if (isHidden) "Show" else "Hide") {
                change { part.layout.hidden.set(if (isHidden) "" else Layout.NOWHERE) }
            }
            button(1, "Reset") { reset(listOf(part)) }
        }
        button(2, "Undo") { undo() }
        button(3, if (part == null) "Done" else "Back") {
            if (choosesIslands) {
                choosesIslands = false
            } else if (part != null) {
                chosen = null
            } else {
                onClose()
            }
        }
    }

    private fun reset(parts: List<HudPart>) = change {
        parts.flatMap { it.layout.all }.forEach { it.set("reset") }
    }

    /** Remembers everything that [run] may touch. */
    private fun change(run: () -> Unit) {
        val before = Hud.movable.flatMap { it.layout.all }.map { it to it.shown }
        run()
        val changed = before.filter { (setting, old) -> setting.shown != old }
        if (changed.isNotEmpty()) steps.addLast(changed)
    }

    override fun keyPressed(event: KeyEvent) = options.keyPressed(event) || nudge(event) || super.keyPressed(event)

    /** One pixel, with Shift ten; it stops at the edge and before another part. */
    private fun nudge(event: KeyEvent): Boolean {
        val part = chosen?.takeIf { it.zone != Zone.STRIP && dragged == null } ?: return false
        val (x, y) = when {
            event.isLeft -> -1 to 0
            event.isRight -> 1 to 0
            event.isUp -> 0 to -1
            event.isDown -> 0 to 1
            else -> return false
        }
        val rect = rect(part) ?: return true
        val limit = Hud.limit(width, height)
        val others = others(part)
        val to = ((if (minecraft.hasShiftDown()) 10 else 1) downTo 1)
            .map { ScreenRectangle(rect.left() + x * it, rect.top() + y * it, rect.width(), rect.height()) }
            // A part in the strip has to come out of it first.
            .firstOrNull { (limit.encompasses(it) && others.none(it::overlaps)) }
            ?: HudPositions.beside(rect, others, limit)?.takeIf { !limit.encompasses(rect) }
        if (to != null) {
            val before = steps.size
            put(part, to.sized(placedSize(part, rect)))
            // All steps of one part in a row are one for Undo.
            if (nudged === part && steps.size > before && before > 0) steps.removeLast()
        }
        nudged = part
        return true
    }

    override fun mouseMoved(x: Double, y: Double) {
        nudged = null
        super.mouseMoved(x, y)
    }

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean): Boolean {
        val (x, y) = event.x().toInt() to event.y().toInt()
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && openSettings(x, y)) return true
        val isOnPanel = Hud.panel?.first?.containsPoint(x, y) == true
        val isDone = options.mouseClicked(event) || super.mouseClicked(event, isDouble)
        // Only a drag that starts on the part moves it.
        grip = chosen?.takeIf { !isOnPanel }?.let { part ->
            rect(part)?.takeIf { it.containsPoint(x, y) }?.let { Grip(event.x(), event.y(), it, others(part)) }
        }
        return isDone
    }

    /** All settings of the part at the mouse, on their own screen; this one comes back after it. */
    private fun openSettings(x: Int, y: Int): Boolean {
        if (Hud.panel?.first?.containsPoint(x, y) == true) return false
        val part = parts.lastOrNull { rect(it)?.containsPoint(x, y) == true } ?: return false
        SettingsScreen.show(part)
        minecraft.gui.setScreen(SettingsScreen(this))
        return true
    }

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double): Boolean {
        scroll -= (amount * OptionList.LINE).toInt()
        return true
    }

    override fun mouseDragged(event: MouseButtonEvent, byX: Double, byY: Double): Boolean {
        val part = chosen
        val from = grip
        if (part == null || from == null || event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false
        if (dragged == null) {
            note = if (part.zone == Zone.STRIP) "It cannot be moved" else null
            if (note != null) {
                isPlacing = true
                return true
            }
            nudged = null
        }
        dragged = event.x() - from.x to event.y() - from.y
        return true
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        options.mouseReleased()
        val part = chosen
        val drag = dragged ?: return super.mouseReleased(event)
        dragged = null
        val land = part?.let { target(it, drag) ?: return true }?.land
        if (part == null || land == null) {
            note = "No room there"
            return true
        }
        val before = steps.size
        put(part, land)
        if (steps.size > before) {
            landed = part
            frames = 3
        }
        return true
    }

    /** What is dropped where the HUD does not show it goes back. */
    private fun checkLanding() {
        val part = landed ?: return
        if (--frames > 0) return
        landed = null
        if (rect(part) != null) return
        undo()
        note = "No room there"
    }

    private fun undo() {
        nudged = null
        steps.removeLastOrNull()?.forEach { (setting, old) -> setting.set(old) }
    }

    /**
     * Where the mouse took a part, and where that and all [others] stood then. A column can change while you drag, and
     * makes room for what you drop.
     */
    private class Grip(val x: Double, val y: Double, val rect: ScreenRectangle, val others: List<ScreenRectangle>)

    /**
     * Where a dragged part is, with the lines that hold it, and where it stands when you let go; null without room.
     * Where its own size has no room it stays as small as it is.
     */
    private class Target(val snap: HudPositions.Snap, val land: ScreenRectangle?)

    private fun target(part: HudPart, drag: Pair<Double, Double>): Target? {
        val rect = rect(part) ?: return null
        val from = grip ?: return null
        val size = placedSize(part, rect)
        val area = Hud.area(width, height)
        val x = within(from.rect.left() + drag.first.toInt(), rect.width(), size.width(), area.right())
        val y = within(from.rect.top() + drag.second.toInt(), rect.height(), size.height(), area.bottom())
        val others = from.others
        val snap = if (snaps && !minecraft.hasAltDown()) {
            HudPositions.snap(ScreenRectangle(x, y, size.width(), size.height()), others, area)
        } else {
            HudPositions.Snap(x, y, null, null)
        }
        val at = ScreenRectangle(snap.x, snap.y, size.width(), size.height())
        val limit = Hud.limit(width, height)
        return Target(
            snap,
            HudPositions.beside(at, others, limit) ?: HudPositions.beside(at.sized(rect), others, limit),
        )
    }

    private fun Canvas.guides(target: Target) {
        target.snap.lineX?.let { fill(it, 0, 1, this@HudEditor.height, Theme.accent) }
        target.snap.lineY?.let { fill(0, it, this@HudEditor.width, 1, Theme.accent) }
        val land = target.land ?: return
        at(land.left() - 1f, land.top() - 1f) {
            tile(land.width() + 2, land.height() + 2, ARGB.color(MenuTheme.BREATH, Theme.title), Theme.title, cut = 1)
        }
    }

    private fun put(part: HudPart, at: ScreenRectangle) =
        change { part.layout.place.set("${HudPosition.of(at, Hud.area(width, height))}") }

    /** Changes places with the next part of its column that you see. */
    private fun step(part: HudPart, by: Int) = change {
        val column = Hud.movable.filter { it.zone == part.zone && it.layout.free == null }
        val shown = column.filter { it === part || rect(it) != null }
        val next = shown.getOrNull(shown.indexOf(part) + by) ?: return@change
        val order = (column - part).toMutableList()
        order.add(order.indexOf(next) + maxOf(by, 0), part)
        order.forEachIndexed { i, one -> one.layout.row.set("$i") }
    }

    private companion object {
        const val WIDTH = 248
        const val HEIGHT = 154
        const val PAD = Space.EDGE
        const val GAP = 8
        const val NAMES = 56
        val WHY_FIXED = listOf(
            "It is as wide as the screen. The chat,",
            "the menus and the item list stand on it,",
            "so it stays at the bottom.",
        )
    }
}

/** What its module has beside the place of its parts. */
private fun settings(part: HudPart) = Modules
    .all()
    .firstOrNull { it.module.id == Hud.owner(part) }
    ?.settings
    ?.filterNot { it.isLayout }
    ?.takeIf { it.isNotEmpty() }

/** Also the strip, which says why it stays. It is below the parts that stand in it, or you could not take those. */
private val parts get() = Hud.drawn.keys.filter { it.zone == Zone.STRIP } + Hud.movable

/**
 * The size of [part] once you put it somewhere. A full column makes it smaller than that, so with the size that it has
 * there, [seen], it would grow away from where you dropped it.
 */
fun placedSize(part: HudPart, seen: ScreenRectangle): ScreenRectangle {
    if (!part.visible) return seen
    val (form, isPlaced) = part.form to part.isPlaced
    part.form = 0
    part.isPlaced = true
    val scale = part.layout.scale(Minecraft.getInstance().window.guiScale)
    val width = ceil(part.fullWidth * scale).toInt()
    val height = ceil(part.fullHeight * scale).toInt()
    part.form = form
    part.isPlaced = isPlaced
    return ScreenRectangle(seen.left(), seen.top(), width, height)
}

/** Where something starts that you hold at [at]: when it ends before [end] as [seen], it does so with its own [size]. */
private fun within(at: Int, seen: Int, size: Int, end: Int) = if (at + seen <= end) minOf(at, end - size) else at

private fun ScreenRectangle.sized(other: ScreenRectangle) =
    ScreenRectangle(left(), top(), other.width(), other.height())

private fun others(part: HudPart) = Hud.taken
    .filterKeys { it !== part }
    .values
    .toList()
