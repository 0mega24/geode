package dev.omega24.geode.module.itemlook

import dev.omega24.geode.game.DrawnName
import dev.omega24.geode.game.NameLetter
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.clip
import dev.omega24.geode.hud.short
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.components.TextCursorUtils
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import net.minecraft.util.Util
import kotlin.math.abs
import kotlin.math.floor

/**
 * A name as it will look, large, in which you write and mark letters. After CustomizeNameWidget of Skyblocker (LGPL-3.0).
 * The keys are those of every field of the game. [edited] hears of new letters, and [renew] of what you did with the keys or marked.
 */
class NameField(private val edited: () -> Unit, private val renew: () -> Unit) :
    EditBox(Minecraft.getInstance().font, WIDTH, HIGH, Component.literal("Name")) {
    var letters = emptyList<NameLetter>()
        private set
    private var drawn = DrawnName(letters)

    /** What is marked lies between the cursor and this, counted as the game does. */
    private var other = 0
    private var isHeld = false

    init {
        setMaxLength(LONGEST)
        setResponder { if (it != plain()) type(it) }
    }

    private fun type(text: String) {
        write(letters.written(text, count(cursorPosition, text.length)))
        renew()
    }

    private fun plain() = letters.joinToString("") { it.text }

    /** Letters between two places of the text; one letter can be two of its places. */
    private fun count(from: Int, to: Int) = value.codePointCount(from, to)

    private val chosen get() = count(0, minOf(cursorPosition, other)) until count(0, maxOf(cursorPosition, other))
    val markedCount get() = chosen.count()

    /** The letters that a button changes: the marked ones, or all. */
    val range get() = if (chosen.isEmpty()) letters.indices else chosen

    fun show(new: List<NameLetter>) {
        letters = new
        drawn = DrawnName(new)
        value = plain()
    }

    private fun write(new: List<NameLetter>) {
        letters = new
        drawn = DrawnName(new)
        edited()
    }

    fun change(new: List<NameLetter>.(marked: IntRange) -> List<NameLetter>) {
        if (letters.isNotEmpty()) write(letters.new(range))
    }

    override fun setHighlightPos(position: Int) {
        super.setHighlightPos(position)
        other = position.coerceIn(0, value.length)
    }

    override fun moveCursorTo(position: Int, isMarking: Boolean) {
        val before = cursorPosition to other
        super.moveCursorTo(position, isMarking)
        if (before != cursorPosition to other) renew()
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val format = KEYS[event.shortcutKey().toChar()]?.takeIf { isFocused && event.hasControlDownWithQuirk() }
            ?: return super.keyPressed(event)
        change { toggled(it, format) }
        renew()
        return true
    }

    fun release() {
        isHeld = false
    }

    /** [HIGH] pixels high. The [hint] stands there while it is empty. */
    fun draw(canvas: Canvas, clicks: Clickable, width: Int, hint: String) = with(canvas) {
        tile(width, HIGH, Theme.slot, Theme.cardEdge, cut = 1)
        val room = width - 2 * Space.EDGE
        val ends = letters.indices.runningFold(0) { x, i -> x + font.width(letters[i].component()) }
        val scale = (floor(room * PARTS / ends.last().coerceAtLeast(1).toFloat()) / PARTS).coerceIn(1f, LARGE)
        val cursor = ends[count(0, cursorPosition)]
        val left = Space.EDGE - (cursor * scale - room).coerceAtLeast(0f)
        if (isHeld) moveCursorTo(nearest(ends, (clicks.mouseX - left) / scale), true)
        clicks.spot(0, 0, width, HIGH) {
            minecraft().gui.screen()?.focused = this@NameField
            moveCursorTo(nearest(ends, (clicks.mouseX - left) / scale), false)
            isHeld = true
        }
        val top = (HIGH - font.lineHeight * scale) / 2 + 1
        graphics.clip(ScreenRectangle(1, 1, width - 2, HIGH - 2)) {
            if (letters.isEmpty()) {
                text(
                    font.short(hint, room),
                    Space.EDGE,
                    (HIGH - font.lineHeight) / 2 + 1,
                    Theme.quiet,
                )
            }
            at(left, top, scale) { line(ends, cursor) }
        }
    }

    private fun Canvas.line(ends: List<Int>, cursor: Int) {
        val from = ends[count(0, other)]
        if (from != cursor) fill(minOf(from, cursor), -1, abs(from - cursor), font.lineHeight + 1, Theme.cooldown)
        text(drawn.now(), 0, 0)
        if (isFocused &&
            TextCursorUtils.isCursorVisible(Util.getMillis())
        ) {
            fill(cursor, -1, 1, font.lineHeight + 1, Theme.text)
        }
    }

    /** The place in the text that is nearest to [x]. */
    private fun nearest(ends: List<Int>, x: Float) =
        value.offsetByCodePoints(0, ends.indices.minBy { abs(ends[it] - x) })

    private fun minecraft() = Minecraft.getInstance()

    companion object {
        const val HIGH = 26
        private const val WIDTH = 218
        private const val LARGE = 2f

        /** The letters get smaller in steps, or their pixels would not be as large as each other. */
        private const val PARTS = 4
        private const val LONGEST = 256

        /** With Ctrl, as everywhere. */
        private val KEYS = mapOf(
            'b' to ChatFormatting.BOLD,
            'i' to ChatFormatting.ITALIC,
            'u' to ChatFormatting.UNDERLINE,
        )
    }
}
