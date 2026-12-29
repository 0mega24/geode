package dev.omega24.geode.module.tooltips

import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Icon
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.MovingShape
import dev.omega24.geode.hud.Shape
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.util.ARGB
import kotlin.math.abs

/** Draws a [Layout]. */
class Card(private val layout: Layout, private val frame: Frame, kind: Rarity?) {
    private val font = Minecraft.getInstance().font
    private val unit = layout.unit
    private val pad = layout.pad
    private val rarity = kind?.color
    private val pictures = HashMap<Piece, ItemPicture>()
    private val shapes = HashMap<Piece, Shape>()
    private var glow: Shape? = null
    private var dots: MovingShape? = null
    private val ground = Paint.ground
    private val shine = kind
        ?.takeIf { frame.shines && it >= Rarity.MYTHIC && frame.look.rarity != "off" }
        ?.let { Shine(it.color, layout.width / unit, layout.height / unit, pad / unit, CUT) }
    val width get() = layout.width
    val height get() = layout.height
    val texts get() = layout.texts

    /** [key] is another one for another slot. Returns how far it is scrolled, and how far it can be. */
    fun draw(graphics: GuiGraphicsExtractor, x: Int, y: Int, key: Any?): Pair<Int, Int> {
        val canvas = Canvas(graphics, font, frame.guiScale, 0f)
        val pages = layout.pages
        val most = when {
            !layout.isTall || frame.look.scroll == "off" -> 0
            pages.isNotEmpty() -> pages.size - 1
            else -> layout.content - layout.view
        }
        val at = TallTooltip.scroll(key, most, if (pages.isEmpty()) NOTCH * unit else 1)
        val from = pages.getOrNull(at) ?: at
        // A page ends where the next one starts, so that no row shows by half.
        val end = pages.getOrNull(at + 1) ?: minOf(from + layout.view, layout.content)
        graphics.nextStratum()
        graphics.pose().pushMatrix()
        graphics.pose().scale(1f / frame.guiScale)
        graphics.pose().translate(x.toFloat(), y.toFloat())
        canvas.at(0f, 0f, unit.toFloat()) {
            canvas.ground()
            shine?.shape(Shine.now())?.draw(graphics)
        }
        if (layout.isTall) graphics.enableScissor(0, pad, width, pad + end - from)
        for ((i, row) in layout.rows.withIndex()) {
            val top = layout.tops[i]
            if (top + row.reach <= from || top >= end) continue
            canvas.at(pad.toFloat(), (pad + top - from).toFloat()) { row.pieces.forEach { canvas.piece(it) } }
        }
        if (layout.isTall) {
            graphics.disableScissor()
            canvas.scrolled(from, at, most)
        }
        layout.hint?.let { canvas.at(pad.toFloat(), 0f) { canvas.ink(it, 0, footY(), layout.small) } }
        graphics.pose().popMatrix()
        return at to most
    }

    private fun footY() = height - pad - (Piece.LETTER - 1) * layout.small

    private fun Canvas.piece(piece: Piece) {
        when (piece) {
            is Piece.Text -> {
                ink(piece.ink, piece.x, piece.y, piece.size)
            }

            is Piece.Other -> {
                at(0f, piece.y.toFloat(), piece.size.toFloat()) { text(piece.text, 0, 0) }
            }

            is Piece.Sign -> {
                scaled(piece, piece.size) { piece.icon.draw(this, 0, 0, piece.color) }
            }

            is Piece.Picture -> {
                item(piece, piece.thing, piece.x, piece.y, piece.width / ITEM)
            }

            is Piece.Slot -> {
                scaled(piece, piece.size) { slot(piece) }
            }

            is Piece.Dots -> {
                val shape = shapes.getOrPut(piece) {
                    Shape(piece.width, piece.height, piece.count).apply {
                        for (i in 0 until piece.count) {
                            fill(i * Piece.STEP * piece.height, 0, piece.height, piece.height, quiet(DOT))
                        }
                    }
                }
                at(piece.x.toFloat(), piece.y.toFloat()) { shape.draw(graphics) }
            }

            is Piece.Divider -> {
                val moving = shine?.takeIf { frame.line == "dots" }
                val shape = if (moving == null) {
                    shapes.getOrPut(piece) { divider(piece) }
                } else {
                    val dots = dots ?: MovingShape(piece.width, piece.height, count(piece)).also { dots = it }
                    dots.next().apply { dots(piece) { moving.wave(it, Shine.now()) } }
                }
                shape.draw(graphics)
            }

            is Piece.Bar -> {
                fill(piece.x, piece.y, piece.width, piece.height, quiet(TRACK))
                fill(piece.x, piece.y, piece.full, piece.height, Theme.green)
            }
        }
    }

    /** In the colour of the rarity, but calmer than the border. */
    private fun divider(piece: Piece.Divider): Shape {
        val color = ARGB.srgbLerp(CALM, rarity?.let(ARGB::opaque) ?: ARGB.opaque(Theme.dark), ground)
        val (width, height) = piece.width to piece.height
        if (frame.line == "dots") return Shape(width, height, count(piece)).apply { dots(piece) { color } }
        return Shape(width, height, height).apply {
            for (row in 0 until height) {
                // Each row away from the middle is shorter, so both ends are a point.
                val cut = if (frame.line == "bar") 0 else width * abs(row - height / 2) / (height + 1)
                fill(cut, row, width - 2 * cut, 1, color)
            }
        }
    }

    private fun count(piece: Piece.Divider) = (piece.width - piece.height) / (2 * piece.height) + 1

    /** [color] gets how far a dot is from the middle, from 0 to 1. */
    private inline fun Shape.dots(piece: Piece.Divider, color: (Float) -> Int) {
        val (step, count) = 2 * piece.height to count(piece)
        val start = (piece.width - (count - 1) * step - piece.height) / 2
        for (i in 0 until count) {
            // From the middle to both ends they fade out.
            val far = abs(2 * i - (count - 1)) / count.toFloat()
            val alpha = ((1 - far * far) * 255).toInt()
            fill(start + i * step, 0, piece.height, piece.height, ARGB.color(alpha, color(far)))
        }
    }

    /** Gray that is [share] of the way to the ground. */
    private fun quiet(share: Float) = ARGB.srgbLerp(share, ARGB.opaque(Theme.dark), ground)

    private inline fun Canvas.scaled(piece: Piece, size: Int, draw: () -> Unit) =
        at(piece.x.toFloat(), piece.y.toFloat(), size.toFloat(), draw)

    private fun Canvas.item(piece: Piece, thing: Thing, x: Int, y: Int, scale: Float) {
        val stack = thing.stack() ?: return
        val picture = pictures.getOrPut(piece, ::ItemPicture)
        at(x.toFloat(), y.toFloat(), scale) { picture.draw(graphics, stack, 0, 0) }
    }

    private fun Canvas.ink(ink: Ink, x: Int, y: Int, size: Int) =
        at(x.toFloat(), y.toFloat(), size.toFloat()) {
            val marks = ink.marks(font.splitter)
            text(ink.now(), 0, 0)
            for (mark in marks) mark.icon.draw(this, mark.x + (ICON - mark.icon.width) / 2, 0, mark.color)
        }

    private fun Canvas.slot(piece: Piece.Slot) {
        val side = piece.side
        val (edge, inside) = when (piece.state) {
            Piece.Slot.State.FILLED -> edge(piece.coded) to edge(piece.coded.substringAfter('['))
            Piece.Slot.State.OPEN -> quiet(LOCKED) to Theme.accent
            Piece.Slot.State.LOCKED -> quiet(LOCKED) to quiet(LOCKED)
        }
        tile(side, side, Theme.slot, edge, cut = 1)
        // No quality has a frame that is open at its sides: here is room for a gem.
        if (piece.state == Piece.Slot.State.OPEN) corners(side)
        if (piece.gem != null) return item(piece, piece.gem, 2, 2, 1f)
        val sign = Reader.plain(piece.coded)[1]
        val icon = Signs.slot(sign)
        val size = piece.grown
        val (wide, high) = if (icon == null) font.width("$sign") - 1 to Piece.LETTER - 1 else icon.width to icon.height
        at((side - wide * size) / 2f, (side - high * size) / 2f, size.toFloat()) {
            if (icon == null) text("$sign", 0, 0, inside) else icon.draw(this, 0, 0, inside)
        }
    }

    private fun Canvas.corners(side: Int) {
        val long = side / 3
        for (far in listOf(0, side - 1)) {
            for (start in listOf(1, side - 1 - long)) {
                fill(start, far, long, 1, Theme.accent)
                fill(far, start, 1, long, Theme.accent)
            }
        }
    }

    private fun edge(coded: String) =
        Theme
            .paint(coded)
            .siblings
            .firstOrNull()
            ?.style
            ?.color
            ?.let { ARGB.opaque(it.value) } ?: Theme.text

    private fun Canvas.ground() {
        val (wide, high) = width / unit to height / unit
        val color = rarity?.let(ARGB::opaque)
        // The edge of the theme is glass; what is below must not show through a tooltip.
        val edge = ARGB.srgbLerp(ARGB.alpha(Theme.cardEdge) / 255f, ground, ARGB.opaque(Theme.cardEdge))
        tile(wide, high, ground, color.takeIf { frame.look.rarity == "border" } ?: edge)
        if (color == null) return
        when (frame.look.rarity) {
            "gradient" -> {
                val shape = glow ?: Shape(wide, high, high).also { glow = it }.apply {
                    for (row in 1 until high - 1) {
                        val cut = maxOf(1, CUT - row, CUT - (high - 1 - row))
                        fill(cut, row, wide - 2 * cut, 1, ARGB.color(GLOW * (high - row) / high, color))
                    }
                }
                shape.draw(graphics)
            }

            "bar" -> {
                fill(1, CUT, 2, high - 2 * CUT, color)
            }
        }
    }

    /** Says that there is more, and where. */
    private fun Canvas.scrolled(from: Int, at: Int, most: Int) {
        when (frame.look.scroll) {
            "bar" -> {
                bar(from)
            }

            "fade" -> {
                fade(from > 0, at < most)
                if (from > 0) arrow(UP, pad)
                if (at < most) arrow(DOWN, pad + layout.view - DOWN.height * unit)
            }

            Look.SOFT_BAR -> {
                fade(from > 0, at < most)
                bar(from)
            }

            "pages" -> {
                val text = Ink("§7${at + 1}§8/${layout.pages.size}")
                ink(text, width - pad - font.width(text.text) * layout.small, footY(), layout.small)
            }
        }
    }

    private fun Canvas.bar(from: Int) {
        val view = layout.view
        val x = width - pad / 2 - unit
        val long = maxOf(view * view / layout.content, 4 * unit)
        fill(x, pad, unit, view, Theme.meter)
        fill(x, pad + (view - long) * from / maxOf(1, layout.content - view), unit, long, Theme.accent)
    }

    /** Where the text is cut off it goes into the ground. */
    private fun Canvas.fade(isAbove: Boolean, isBelow: Boolean) {
        val (top, end, high) = Triple(pad, pad + layout.view, FADE * unit)
        if (isAbove) graphics.fillGradient(unit, top, width - unit, top + high, ground, ARGB.color(0, ground))
        if (isBelow) graphics.fillGradient(unit, end - high, width - unit, end, ARGB.color(0, ground), ground)
    }

    private fun Canvas.arrow(icon: Icon, y: Int) =
        at((width - icon.width * unit) / 2f, y.toFloat(), unit.toFloat()) { icon.draw(this, 0, 0, Theme.accent) }

    private companion object {
        const val ITEM = 16f
        const val ICON = 7
        const val FADE = 14
        const val CUT = 3
        const val NOTCH = 20
        const val GLOW = 0x60
        const val DOT = 0.45f
        const val CALM = 0.35f
        const val TRACK = 0.6f
        const val LOCKED = 0.45f
        val UP = Icon("...#...", "..###..", ".#####.", "#######")
        val DOWN = Icon("#######", ".#####.", "..###..", "...#...")
    }
}
