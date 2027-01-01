package dev.omega24.geode.module.tooltips

import dev.omega24.geode.game.RomanLevels
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Icon
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.components.Ink
import dev.omega24.geode.ui.components.LayoutBuilder
import dev.omega24.geode.ui.components.pieces
import dev.omega24.geode.ui.components.textOf
import net.minecraft.client.StringSplitter
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FontDescription
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import net.minecraft.resources.Identifier
import net.minecraft.util.ARGB
import net.minecraft.util.FormattedCharSequence

/** Coded texts with what the codes of the game can not say: exact colours and our own signs. */
object Paint {
    /** Its letters are only room; see [Signs.inline]. */
    private val SIGNS = FontDescription.Resource(Identifier.fromNamespaceAndPath("geode", "signs"))
    private val EXACT = Regex("§x((?:§[0-9a-f]){6})([^§]*)")

    /** The number of a colour, and one of our signs. */
    private val SPECIAL = Regex("#[0-9A-Fa-f]{6}(?![0-9A-Za-z])|[\uF700-\uF7FF]")

    /** A sign and the space before its word. */
    private val LOOSE = Regex("""((?:^|[ \d%\uF7FF])(?:§.)*[^\x00-\u00FF](?:§.)*) (?=\S)""")

    /** A number and the space before the sign of what it counts. */
    private val NUMBER = Regex("""(\d%?(?:§.)*) (?=(?:§.)*[^\x00-\u00FF])""")

    /** A code for any colour. Everything that takes codes out of a text takes this one out too. */
    fun code(rgb: Int) = "§x" + "%06x".format(rgb and 0xFFFFFF).map { "§$it" }.joinToString("")

    fun text(given: String): Component {
        val coded = given.replace(NUMBER, "$1${Ink.BOUND}").replace(LOOSE, "$1${Ink.BOUND}")
        if ("§x" !in coded) return special(coded, Theme.paint(coded))
        val out = Component.empty()
        var from = 0
        for (found in EXACT.findAll(coded)) {
            if (found.range.first > from) out.append(Theme.paint(coded.substring(from, found.range.first)))
            val rgb = found.groupValues[1].replace("§", "").toInt(16)
            out.append(Component.literal(found.groupValues[2]).withStyle(Style.EMPTY.withColor(rgb)))
            from = found.range.last + 1
        }
        if (from < coded.length) out.append(Theme.paint(coded.substring(from)))
        return special(coded, out)
    }

    /** What another mod wrote, which only comes as single letters. */
    fun text(given: FormattedCharSequence): Component {
        val pieces = mutableListOf<Pair<String, Style>>()
        given.accept { _, style, letter ->
            val last = pieces.lastOrNull()?.takeIf { it.second == style }?.also { pieces.removeLast() }
            pieces += last?.first.orEmpty() + Character.toString(letter) to style
            true
        }
        return textOf(pieces)
    }

    /** Our signs get their font, and the code of a colour the colour that it names, as near as it can be read. */
    private fun special(coded: String, text: Component): Component {
        val isPlain = '#' !in coded && coded.none(Signs::isOurs)
        if (isPlain && text.siblings.none { isDark(it.style) }) return text
        return textOf(text.pieces().flatMap { (piece, style) -> special(piece, style) })
    }

    private fun special(piece: String, given: Style): List<Pair<String, Style>> {
        val style = if (isDark(given)) given.withColor(readable(given.color!!.value)) else given
        val out = mutableListOf<Pair<String, Style>>()
        var from = 0
        for (found in SPECIAL.findAll(piece)) {
            if (found.range.first > from) out += piece.substring(from, found.range.first) to style
            val hex = found.value.removePrefix("#")
            val isHex = hex != found.value
            out += found.value to if (isHex) style.withColor(readable(hex.toInt(16))) else style.withFont(SIGNS)
            from = found.range.last + 1
        }
        if (from < piece.length) out += piece.substring(from) to style
        return out
    }

    /** The black and the dark blue of the game can not be read on a card. */
    private fun isDark(style: Style) = style.color?.let { !Theme.canRead(it.value) } == true

    /** A sign that is drawn with a text, at [x] in the pixels of its letters. */
    class Mark(val x: Int, val icon: Icon, val color: Int)

    /** Our signs in [text]. */
    fun marks(text: Component, measure: StringSplitter): List<Mark> {
        val out = mutableListOf<Mark>()
        var x = 0f
        for ((piece, style) in text.pieces()) {
            val icon = if (style.font == SIGNS) Signs.icon(piece[0]) else null
            if (icon != null) out += Mark(x.toInt(), icon, color(style))
            x += measure.stringWidth(FormattedText.of(piece, style))
        }
        return out
    }

    /** The colour that [coded] starts with. */
    fun first(coded: String) = color(
        Theme
            .paint(coded)
            .siblings
            .firstOrNull()
            ?.style ?: Style.EMPTY,
    )

    private fun color(style: Style) = style.color?.let { ARGB.opaque(it.value) } ?: Theme.text

    /** [rgb], or as near to it as letters on a card can be. */
    fun readable(rgb: Int) = Theme.readable(ARGB.opaque(rgb)) and 0xFFFFFF

    /** Nearer to the gray of what is not important; you still see which colour it is. */
    fun pale(text: Component, share: Float) = textOf(
        text.pieces().map { (piece, style) ->
            piece to style.withColor(ARGB.srgbLerp(share, color(style), Theme.dark) and 0xFFFFFF)
        },
    )

    /** Gray that is [share] of the way to the ground. */
    fun quiet(share: Float) = ARGB.srgbLerp(share, ARGB.opaque(Theme.dark), Theme.ground)
}

/** The text of a card for [coded], which stays as it is unless a rainbow runs through it. */
fun ink(coded: String, chroma: Chroma = Chroma.ALL): Ink = RomanLevels.inNumbers(coded).let { text ->
    if (Chroma.CODE in text) MovingInk(text, chroma) else SignedInk(Paint.text(text))
}

/** A text with our signs in it. */
open class SignedInk(text: Component) : Ink(text) {
    private var marks: List<Paint.Mark>? = null

    override fun draw(canvas: Canvas) {
        canvas.text(now(), 0, 0)
        val marks = marks ?: Paint.marks(text, canvas.font.splitter).also { marks = it }
        for (mark in marks) mark.icon.draw(canvas, mark.x + (LayoutBuilder.LOW - mark.icon.width) / 2, 0, mark.color)
    }

    open fun now() = text

    override fun row(text: Component): Ink = SignedInk(text)
}

/** Letters that change their colour. */
private class MovingInk(private val coded: String, private val chroma: Chroma) : SignedInk(chroma.paint(coded, 0)) {
    private var step = 0
    private var now = text

    override fun now(): Component {
        val step = chroma.step()
        if (step != this.step) now = chroma.paint(coded, step)
        this.step = step
        return now
    }

    /** Where all of it moves, each row does. */
    override fun row(text: Component): Ink {
        val isAll = coded.startsWith(Chroma.CODE) && coded.lastIndexOf('§') == 0
        return if (isAll) MovingInk(Chroma.CODE + text.string, chroma) else super.row(text)
    }
}
