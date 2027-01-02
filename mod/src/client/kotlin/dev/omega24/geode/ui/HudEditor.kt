package dev.omega24.geode.ui

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Setting
import dev.omega24.geode.hud.Behind
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.EditedHud
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.HudPosition
import dev.omega24.geode.hud.Layout
import dev.omega24.geode.hud.Samples
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.clip
import dev.omega24.geode.hud.short
import dev.omega24.geode.ui.components.ScaledClicks
import dev.omega24.geode.ui.options.OptionList
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import kotlin.math.sign

/**
 * Moves the parts of the real HUD. A part stays where you drop it, or beside what is there already, so one part can
 * never cover another. [parent] comes back after it. The panel is about the [first] one at once.
 */
class HudEditor(private val parent: Screen?, first: HudPart? = null) : CanvasScreen("Move HUD") {
    private var page = EditorPage.SETTINGS
    private val options = OptionList { steps.change(it) }
    private var scroll = 0

    /** Whose color wheel was open: the page goes to a new one, which would not be seen low on it. */
    private var picked: Setting<*>? = null

    /** Whether the arrow keys move something. The panel is away until the mouse moves, or it would lie on that. */
    private var isNudged = false

    /** In place of the title, until you choose or drag again. */
    private var note: String? = null

    /** What was just dropped, and the frames until it is clear whether its new place has room for it. */
    private var landed = emptyList<HudPart>()
    private var frames = 0
    private val steps: EditorSteps = EditorSteps {
        val own = hand.chosen?.let(::settings).orEmpty()
        Hud.movable.flatMap { it.layout.all } + own + own.mapNotNull { it.kind as? Kind.Fold }.flatMap { it.all }
    }

    private val hand = PartsInHand(steps).apply { all = listOfNotNull(first) }
    private val places = PlacePages(steps, this, WIDTH - 2 * PAD)
    private val exact = ExactPlace { place ->
        steps.change {
            hand.chosen
                ?.layout
                ?.stand("$place")
        }
    }

    /** Beside the part that you chose, so you see it change; without room there, where it hides the least of it. */
    private val panelX: Int
        get() {
            val rect = hand.chosen?.let(::seen) ?: return (width - panelWidth) / 2
            return when {
                rect.right() + GAP + WIDTH <= width -> rect.right() + GAP
                rect.left() - GAP - WIDTH >= 0 -> rect.left() - GAP - WIDTH
                rect.left() + rect.right() < width -> width - WIDTH - Hud.MARGIN
                else -> Hud.MARGIN
            }
        }
    private val panelY: Int
        get() {
            val rect = hand.chosen?.let(::seen) ?: return height / 4
            val isBeside = panelX >= rect.right() || panelX + WIDTH <= rect.left()
            val low = height - HEIGHT - Hud.STRIP_HEIGHT - Hud.MARGIN
            return when {
                isBeside -> rect.top().coerceIn(4, maxOf(4, low))
                rect.bottom() + GAP <= low -> rect.bottom() + GAP
                rect.top() - GAP - HEIGHT >= 0 -> rect.top() - GAP - HEIGHT
                else -> height / 4
            }
        }

    /** Those of the kind that you want to see, and what you hold. */
    private val shown get() = parts.filter { EditedHud.only == null || it.kind == EditedHud.only || it in hand.all }

    /** All of them by name, in columns. */
    private val columns get() = shown.sortedBy { it.title }.let { it.chunked(maxOf(1, (it.size + 2) / 3)) }

    /** Each column has room for its longest name, unless the window is too small for that. */
    private fun widths(columns: List<List<HudPart>>): List<Int> {
        val wide = columns.map { column -> column.maxOf { font.width(it.title) } + 8 }
        val room = width - 2 * PAD - 2 * GAP
        return if (wide.sum() <= room) wide else wide.map { room / wide.size }
    }

    private val panelWidth get() =
        if (hand.chosen != null) WIDTH else maxOf(WIDTH, widths(columns).sumOf { it + 2 } - 2 + 2 * PAD)

    override fun onClose() = minecraft.gui.setScreen(parent)

    /** You look at the HUD and at the world behind it here, so nothing is darker. */
    override fun extractTransparentBackground(graphics: GuiGraphicsExtractor) {
        if (EditorKeys.isBlurred) extractBlurredBackground(graphics)
        graphics.ground(EditorKeys.ground)
    }

    override fun removed() {
        EditedHud.lifted = null
        EditedHud.panel = null
        EditedHud.sample = { false }
        EditedHud.only = null
        Behind.isEdited = false
        super.removed()
    }

    override fun init() {
        // An empty part has a frame too, or you could not take hold of it.
        Behind.isEdited = true
        EditedHud.sample = { it === hand.chosen || it.layout.free != null || Samples.card(it) != null }
    }

    override fun Canvas.draw() {
        checkLanding()
        if (EditorKeys.hasGrid) grid(Hud.area(this@HudEditor.width, this@HudEditor.height))
        val part = hand.chosen
        val target = hand.target()
        EditedHud.lifted = target?.let(hand::lifted)
        val isAway = target != null || hand.isPulling || (part != null && isNudged)
        for (one in shown) outline(one)
        // The panel would lie where you want to go.
        if (isAway) {
            EditedHud.panel = null
            target?.let { guides(it) }
            return
        }
        val top = panelY
        EditedHud.panel = ScreenRectangle(panelX, top, panelWidth, HEIGHT) to part
        at(panelX.toFloat(), top.toFloat()) { tile(panelWidth, HEIGHT, Theme.ground) }
        spot(panelX, top, panelWidth, HEIGHT) {}
        val area = Hud.area(this@HudEditor.width, this@HudEditor.height)
        val own = ScreenRectangle(panelX, top, panelWidth, HEIGHT)
        with(EditorKeys) { draw(area, own, Hud.taken.values.map(::framed)) }
        when {
            part == null -> all(top)
            hand.all.size > 1 -> several(top)
            else -> one(part, top)
        }
        buttons(part, top + HEIGHT - BUTTONS)
    }

    private fun Canvas.several(top: Int) {
        text(note ?: "${hand.all.size} parts", panelX + PAD, top + 10, Theme.title)
        SEVERAL.forEachIndexed { i, line -> text(line, panelX + PAD, top + 28 + i * 11, Theme.quiet) }
        hand.all.chunked(2).forEachIndexed { i, two ->
            two.forEachIndexed { k, part ->
                val room = WIDTH / 2 - PAD
                if (i < NAMED) text(font.short(part.title, room - 4), panelX + PAD + k * room, top + 56 + i * 11)
            }
        }
    }

    private fun Canvas.one(part: HudPart, top: Int) {
        val info = settings(part)
        val pages = EditorPage.of(part, info != null)
        val now = page.takeIf { it.tab in pages } ?: EditorPage.PLACE
        var x = panelX + WIDTH - PAD
        for (one in pages.reversed()) {
            val width = font.width(one.title) + 10
            x -= width
            button(one.title, x, top + 6, width, 14, now.tab == one) {
                page = one
                scroll = 0
            }
            x -= 2
        }
        text(
            font.short(note ?: now.title.takeIf { now.parent != null } ?: part.title, x - panelX - PAD),
            panelX + PAD,
            top + 10,
            Theme.title,
        )
        when (now) {
            EditorPage.SETTINGS -> {
                settings(info.orEmpty(), top + 26)
            }

            EditorPage.STYLE -> {
                settings(part.layout.style, top + 26)
            }

            EditorPage.EXACT -> {
                exact(part, top + 27)
            }

            EditorPage.PLACE, EditorPage.SHOWS, EditorPage.COPY, EditorPage.ISLANDS -> {
                with(places) { draw(now, part, panelX + PAD, top + 27) { page = it } }
            }
        }
    }

    private fun Canvas.exact(part: HudPart, top: Int) {
        val rect = seen(part) ?: return
        val area = Hud.area(this@HudEditor.width, this@HudEditor.height)
        val now = ExactPlace.Standing(rect, area, part.layout.free ?: HudPosition.of(rect, area))
        with(exact) { draw(this@HudEditor, panelX + PAD, top, now) }
    }

    private fun Canvas.settings(settings: List<Setting<*>>, top: Int) {
        val room = HEIGHT - BUTTONS - 27 - Space.EDGE
        val width = WIDTH - 2 * PAD - Space.APART - 1
        val height = options.height(settings, width)
        if (options.picks !== picked) {
            picked = options.picks
            picked?.let { scroll = options.height(settings.takeWhile { one -> one !== it }, width) }
        }
        scroll = scroll.coerceIn(0, maxOf(0, height - room))
        val x = panelX + PAD
        options.keep(settings)
        val seen = ScreenRectangle(panelX, top - 1, WIDTH, room + 2)
        graphics.clip(seen) {
            val cut = ScaledClicks(clicks, seen, 0f, 0f, 1f) { _, _ -> }
            with(options) { draw(cut, settings, x, top - scroll, width) }
        }
        // How far down you are, when it is longer than the panel.
        if (height > room) {
            fill(x + width + Space.APART, top + 1, 1, room, Theme.meter)
            fill(x + width + Space.APART, top + 1 + scroll * room / height, 1, room * room / height, Theme.quiet)
        }
    }

    /** The hotbar stands at the edge of the window, and its frame stays inside. */
    private fun Canvas.outline(part: HudPart) {
        val rect = seen(part) ?: return
        val isChosen = part in hand.all
        val lifted = EditedHud.liftedWith(part)
        val left = rect.left() + (lifted?.x ?: 0)
        val top = rect.top() + (lifted?.y ?: 0)
        val x = maxOf(left - Space.NEAR, 0)
        val y = maxOf(top - Space.NEAR, 0)
        val width = minOf(left + rect.width() + Space.NEAR, this@HudEditor.width) - x
        val height = minOf(top + rect.height() + Space.NEAR, this@HudEditor.height) - y
        val color = if (isChosen) Theme.title else Theme.quiet
        dashes(x, y, width, height, color)
        if (isChosen && hand.all.size == 1 && part.zone != Zone.STRIP) grips(x, y, width, height)
        spot(x, y, width, height) {
            val isMore = minecraft.hasControlDown() && hand.chosen?.zone != Zone.STRIP && part.zone != Zone.STRIP
            if (isMore) {
                choose(hand.with(part))
            } else if (part !in hand.all) {
                choose(listOf(part))
            }
        }
        // Nothing of an empty part is there but its frame, so that has the name.
        if (!part.visible && Samples.card(part) == null) {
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

    private fun Canvas.dashes(x: Int, y: Int, width: Int, height: Int, color: Int) {
        for (i in 0 until width step 4) {
            val dash = minOf(2, width - i)
            fill(x + i, y, dash, 1, color)
            fill(x + i, y + height - 1, dash, 1, color)
        }
        for (i in 0 until height step 4) {
            val dash = minOf(2, height - i)
            fill(x, y + i, 1, dash, color)
            fill(x + width - 1, y + i, 1, dash, color)
        }
    }

    /** At the corners of the one that you chose. */
    private fun Canvas.grips(x: Int, y: Int, width: Int, height: Int) {
        for (cornerX in listOf(maxOf(x - 1, 0), minOf(x + width - 2, this@HudEditor.width - 3))) {
            for (cornerY in listOf(maxOf(y - 1, 0), minOf(y + height - 2, this@HudEditor.height - 3))) {
                fill(cornerX, cornerY, 3, 3, Theme.text)
            }
        }
    }

    private fun choose(parts: List<HudPart>) {
        hand.all = parts
        note = null
        page.parent?.let { page = it }
        scroll = 0
        isNudged = false
    }

    /** All parts, also those that have nothing to show at this moment. */
    private fun Canvas.all(top: Int) {
        val columns = columns
        // With all modules on there are many, and a line of text follows them.
        val rows = columns.firstOrNull()?.size ?: 1
        val step = minOf(16, (HEIGHT - 32 - 28) / rows)
        val low = HEIGHT - BUTTONS - PAD - font.lineHeight + 1 - rows * step
        val first = top + if (low > FIRST + PAD) FIRST else low
        at(panelX + PAD.toFloat(), first - TITLE, 2f) { text("Move HUD", 0, 0) }
        var x = panelX + PAD
        for ((column, width) in columns.zip(widths(columns))) {
            column.forEachIndexed { i, part ->
                val name = font.short(part.title, width - 4)
                val isHidden = part.layout.hidden.value == Layout.NOWHERE
                button(if (isHidden) "§8$name" else name, x, first + i * step, width, step - 2) {
                    choose(listOf(part))
                }
            }
            x += width + 2
        }
        text(WHAT_NOW, panelX + PAD, first + rows * step, Theme.quiet)
    }

    private fun Canvas.buttons(part: HudPart?, y: Int) {
        val width = (panelWidth - 2 * PAD - 8) / 5

        fun button(i: Int, text: String, click: () -> Unit) =
            button(text, panelX + PAD + i * (width + 2), y, width, 14, click = click)
        if (part == null) {
            if (EditorKeys.canSnap) {
                button(0, if (EditorKeys.hasLines) "Snap: on" else "Snap: off") { EditorKeys.press(EditorKeys.LINES) }
            }
            button(1, "Reset all") { reset(Hud.movable) }
        } else if (part.zone != Zone.STRIP) {
            val isHidden = part.layout.hidden.value == Layout.NOWHERE
            button(0, if (isHidden) "Show" else "Hide") {
                steps.change { hand.all.forEach { it.layout.hidden.set(if (isHidden) "" else Layout.NOWHERE) } }
            }
            button(1, "Reset") { reset(hand.all) }
        }
        button(2, "Undo") { undo() }
        button(3, "Redo") { redo() }
        button(4, if (part == null) "Done" else "Back") {
            val above = page.parent
            if (above != null) {
                page = above
            } else if (part != null) {
                choose(emptyList())
            } else {
                onClose()
            }
        }
    }

    private fun reset(parts: List<HudPart>) = steps.change {
        parts.flatMap { it.layout.all }.forEach { it.set("reset") }
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        // What you type belongs to the field.
        if (focused is EditBox) {
            if (steps.change { options.keyPressed(event) }) return true
            if (!event.isEscape && !event.isConfirmation) return super.keyPressed(event)
            focused = null
            return true
        }
        return steps.change { options.keyPressed(event) || nudge(event) } || press(event) || super.keyPressed(event)
    }

    private fun press(event: KeyEvent): Boolean {
        val letter = event.shortcutKey().toChar().lowercaseChar()
        val hasControl = minecraft.hasControlDown()
        val isPlus = letter == '+' || letter == '=' || event.key() == InputConstants.KEY_ADD
        val isMinus = letter == '-' || event.key() == NUMPAD_MINUS
        when {
            hasControl && letter == 'z' -> if (minecraft.hasShiftDown()) redo() else undo()
            hasControl && letter == 'y' -> redo()
            hasControl -> return false
            isPlus -> hand.resize(hand.all, 1)
            isMinus -> hand.resize(hand.all, -1)
            else -> return EditorKeys.press(letter)
        }
        return true
    }

    private fun nudge(event: KeyEvent): Boolean {
        if (!hand.canMove) return false
        val (x, y) = when {
            event.isLeft -> -1 to 0
            event.isRight -> 1 to 0
            event.isUp -> 0 to -1
            event.isDown -> 0 to 1
            else -> return false
        }
        isNudged = true
        hand.nudge(x, y, if (minecraft.hasShiftDown()) 10 else 1)
        return true
    }

    override fun mouseMoved(x: Double, y: Double) {
        isNudged = false
        steps.pause()
        super.mouseMoved(x, y)
    }

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean): Boolean {
        val (x, y) = event.x().toInt() to event.y().toInt()
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT && openSettings(x, y)) return true
        steps.pause()
        // All until the mouse is up again is one step.
        steps.begin()
        val isOnPanel = EditedHud.panel?.first?.containsPoint(x, y) == true
        if (!isOnPanel && event.button() == InputConstants.MOUSE_BUTTON_LEFT && hand.takesCorner(event)) return true
        if (focused is EditBox && !options.isWriting) focused = null
        val isDone = options.mouseClicked(event) || super.mouseClicked(event, isDouble)
        hand.take(event, isOnPanel)
        return isDone
    }

    /** All settings of the part at the mouse, on their own screen; this one comes back after it. */
    private fun openSettings(x: Int, y: Int): Boolean {
        if (EditedHud.panel?.first?.containsPoint(x, y) == true) return false
        val part = shown.lastOrNull { seen(it)?.containsPoint(x, y) == true } ?: return false
        SettingsScreen.show(part)
        minecraft.gui.setScreen(SettingsScreen(this))
        return true
    }

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double): Boolean {
        val isOnPanel = EditedHud.panel?.first?.containsPoint(x.toInt(), y.toInt()) == true
        val part = shown.lastOrNull { !isOnPanel && seen(it)?.containsPoint(x.toInt(), y.toInt()) == true }
        if (part == null) {
            scroll -= (amount * OptionList.LINE).toInt()
        } else {
            hand.resize(if (part in hand.all) hand.all else listOf(part), sign(amount).toInt())
        }
        return true
    }

    override fun mouseDragged(event: MouseButtonEvent, byX: Double, byY: Double): Boolean {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT || !hand.isHeld) return false
        if (hand.chosen?.zone == Zone.STRIP) {
            note = "It cannot be moved"
            page = EditorPage.PLACE
            return true
        }
        note = null
        isNudged = false
        hand.drag(event)
        return true
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        options.mouseReleased()
        val isDrop = hand.isDragged
        val isDone = hand.drop()
        val isChanged = steps.end()
        steps.pause()
        if (!isDrop) return super.mouseReleased(event)
        if (!isDone) note = "No room there"
        if (isDone && isChanged) {
            landed = hand.all
            frames = 3
        }
        return true
    }

    override fun charTyped(event: CharacterEvent) = steps.change { super.charTyped(event) }

    /** What is dropped where the HUD does not show it goes back. */
    private fun checkLanding() {
        if (landed.isEmpty() || --frames > 0) return
        val isThere = landed.all { seen(it) != null }
        landed = emptyList()
        if (isThere) return
        undo()
        note = "No room there"
    }

    private fun undo() {
        isNudged = false
        steps.undo()
    }

    private fun redo() {
        isNudged = false
        steps.redo()
    }

    private companion object {
        const val WIDTH = 248
        const val HEIGHT = 157
        const val PAD = Space.EDGE
        const val GAP = 8

        /** How far down the first name starts when there is room left over, and the title above that. */
        const val FIRST = 29
        const val TITLE = 23f

        /** From the buttons to the lower end of the panel. */
        const val BUTTONS = 20

        /** The game has no name for it. */
        const val NUMPAD_MINUS = 86

        /** So many rows of names have room. */
        const val NAMED = 6
        const val WHAT_NOW = "Click a part to change it."
        val SEVERAL = listOf("Drag one and all go with it. The arrow keys", "and the size keys count for all of them.")
    }
}

/** With the dashes around it. */
private fun framed(rect: ScreenRectangle) = ScreenRectangle(
    rect.left() - Space.NEAR,
    rect.top() - Space.NEAR,
    rect.width() + 2 * Space.NEAR,
    rect.height() + 2 * Space.NEAR,
)

/** What its module has beside the place of its parts. */
private fun settings(part: HudPart) = Modules
    .all()
    .firstOrNull { it.module.id == Hud.owner(part) }
    ?.settings
    ?.filterNot { it.isLayout }
    ?.takeIf { it.isNotEmpty() }

/** Also the strip, which says why it stays. It is below the parts that stand in it, or you could not take those. */
private val parts get() = Hud.drawn.keys.filter { it.zone == Zone.STRIP } + Hud.movable
