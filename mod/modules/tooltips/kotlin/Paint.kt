package dev.omega24.geode.module.tooltips

import dev.omega24.geode.hud.Icon
import dev.omega24.geode.hud.Theme
import net.minecraft.client.StringSplitter
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FontDescription
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import net.minecraft.resources.Identifier
import net.minecraft.util.ARGB
import net.minecraft.util.FormattedCharSequence
import java.util.Optional

/** Coded texts with what the codes of the game can not say: exact colours and our own signs. */
object Paint {
    /** Its letters are only room; see [Signs.inline]. */
    private val SIGNS = FontDescription.Resource(Identifier.fromNamespaceAndPath("geode", "signs"))
    private val EXACT = Regex("§x((?:§[0-9a-f]){6})([^§]*)")
    private val HEX = Regex("#[0-9A-Fa-f]{6}(?![0-9A-Za-z])")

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
        val out = Component.empty()
        val part = StringBuilder()
        var style = Style.EMPTY

        fun add() {
            if (part.isNotEmpty()) out.append(Component.literal("$part").withStyle(style))
            part.clear()
        }
        given.accept { _, new, letter ->
            if (new != style) add()
            style = new
            part.appendCodePoint(letter)
            true
        }
        add()
        return out
    }

    /** Our signs get their font, and the code of a colour the colour that it names, as near as it can be read. */
    private fun special(coded: String, text: Component): Component {
        val isPlain = '#' !in coded && coded.none(Signs::isOurs)
        if (isPlain && text.siblings.none { isDark(it.style) }) return text
        val out = Component.empty()
        text.visit(
            { given, piece ->
                val style = if (isDark(given)) given.withColor(readable(given.color!!.value)) else given
                var from = 0

                fun add(to: Int, with: Style) {
                    if (to > from) out.append(Component.literal(piece.substring(from, to)).withStyle(with))
                    from = to
                }
                while (from < piece.length) {
                    val hex = HEX.matchAt(piece, from)
                    val next = (from + 1 until piece.length)
                        .firstOrNull { Signs.isOurs(piece[it]) || HEX.matchesAt(piece, it) } ?: piece.length
                    when {
                        hex != null -> {
                            add(
                                from + hex.value.length,
                                style.withColor(readable(hex.value.drop(1).toInt(16))),
                            )
                        }

                        Signs.isOurs(piece[from]) -> {
                            add(from + 1, style.withFont(SIGNS))
                        }

                        else -> {
                            add(next, style)
                        }
                    }
                }
                Optional.empty<Unit>()
            },
            Style.EMPTY,
        )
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
        text.visit(
            { style, piece ->
                if (style.font == SIGNS) {
                    val color = style.color?.let { ARGB.opaque(it.value) } ?: Theme.text
                    Signs.icon(piece[0])?.let { out += Mark(x.toInt(), it, color) }
                }
                x += measure.stringWidth(FormattedText.of(piece, style))
                Optional.empty<Unit>()
            },
            Style.EMPTY,
        )
        return out
    }

    /** The colour that [coded] starts with. */
    fun first(coded: String) =
        Theme
            .paint(coded)
            .siblings
            .firstOrNull()
            ?.style
            ?.color
            ?.let { ARGB.opaque(it.value) } ?: Theme.text

    /** [rgb], or as near to it as letters on a card can be. */
    fun readable(rgb: Int) = Theme.readable(ARGB.opaque(rgb)) and 0xFFFFFF

    /** Nearer to the gray of what is not important; you still see which colour it is. */
    fun pale(text: Component, share: Float): Component {
        val out = Component.empty()
        text.visit(
            { style, piece ->
                val color = style.color?.let { ARGB.opaque(it.value) } ?: Theme.text
                val quiet = ARGB.srgbLerp(share, color, Theme.dark) and 0xFFFFFF
                out.append(Component.literal(piece).withStyle(style.withColor(quiet)))
                Optional.empty<Unit>()
            },
            Style.EMPTY,
        )
        return out
    }
}

/** Text of a card. It is made once, but for letters that change their colour. */
class Ink(private val coded: String, given: Component? = null, private val chroma: Chroma = Chroma.ALL) {
    private val isMoving = given == null && Chroma.CODE in coded
    private var step = -1
    private var now: Component = given ?: if (isMoving) chroma.paint(coded, 0) else Paint.text(coded)
    val text: Component = now
    private var marks: List<Paint.Mark>? = null

    fun now(): Component {
        if (!isMoving) return now
        val step = chroma.step()
        if (step != this.step) {
            this.step = step
            now = chroma.paint(coded, step)
        }
        return now
    }

    fun marks(measure: StringSplitter): List<Paint.Mark> = marks ?: Paint.marks(text, measure).also { marks = it }

    /** The same in rows; [parts] are what stands in each. */
    fun rows(parts: List<FormattedText>): List<Ink> {
        // All of it moves, so each row does.
        if (isMoving && coded.startsWith(Chroma.CODE) && coded.lastIndexOf('§') == 0) {
            return parts.map { Ink(Chroma.CODE + it.string, null, chroma) }
        }
        return parts.map { part ->
            val out = Component.empty()
            part.visit(
                { style, piece ->
                    out.append(Component.literal(piece).withStyle(style))
                    Optional.empty<Unit>()
                },
                Style.EMPTY,
            )
            Ink("", out)
        }
    }

    companion object {
        /** A space at which no row ends. */
        const val BOUND = '\uF7FF'
    }
}
