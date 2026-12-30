package dev.omega24.geode.module.tooltips

import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Icon
import dev.omega24.geode.hud.Shape
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.kit.Ink
import dev.omega24.geode.ui.kit.Kit
import dev.omega24.geode.ui.kit.draw
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.util.ARGB

/** Draws a [Layout]. */
class Card(private val layout: Layout, private val frame: Frame) {
    private val options = frame.options
    private val font = Minecraft.getInstance().font
    private val unit = layout.unit
    private val pad = layout.pad
    private val color = frame.rarity?.color?.let(ARGB::opaque)
    private val ground = Theme.ground
    private val glow by lazy { color?.let { glow(width / unit, height / unit, it) } }
    val width get() = layout.width
    val height get() = layout.height
    val texts get() = layout.texts

    /** [key] is another one for another slot. Returns how far it is scrolled, and how far it can be. */
    fun draw(graphics: GuiGraphicsExtractor, x: Int, y: Int, key: Any?): Pair<Int, Int> {
        val canvas = Canvas(graphics, font, frame.screen.guiScale, 0f)
        val pages = layout.pages
        val most = when {
            !layout.isTall || options.scrollStyle == "off" -> 0
            pages.isNotEmpty() -> pages.size - 1
            else -> layout.content - layout.view
        }
        val at = TallTooltip.scroll(key, most, if (pages.isEmpty()) NOTCH * unit else 1)
        val from = pages.getOrNull(at) ?: at
        val end = pages.getOrNull(at + 1) ?: minOf(from + layout.view, layout.content) // No row shows by half.
        graphics.nextStratum()
        graphics.pose().pushMatrix()
        graphics.pose().scale(1f / frame.screen.guiScale)
        graphics.pose().translate(x.toFloat(), y.toFloat())
        canvas.at(0f, 0f, unit.toFloat()) {
            canvas.ground(width / unit, height / unit)
            layout.shine?.shape(Shine.now())?.draw(graphics)
        }
        if (layout.isTall) graphics.enableScissor(0, pad, width, pad + end - from)
        canvas.at(pad.toFloat(), (pad - from).toFloat()) {
            for (mark in layout.marks) if (mark.bottom > from && mark.y < end) canvas.draw(mark)
        }
        if (layout.isTall) {
            graphics.disableScissor()
            canvas.scrolled(from, at, most)
        }
        layout.hint?.let { canvas.foot(it, pad) }
        graphics.pose().popMatrix()
        return at to most
    }

    private fun Canvas.foot(ink: Ink, x: Int) =
        at(x.toFloat(), (height - pad - Kit.LOW * layout.small).toFloat(), layout.small.toFloat()) { ink.draw(this) }

    /** The edge of the theme is glass; what is below must not show through a tooltip. */
    private fun Canvas.ground(wide: Int, high: Int) {
        val edge = ARGB.srgbLerp(ARGB.alpha(Theme.cardEdge) / 255f, ground, ARGB.opaque(Theme.cardEdge))
        tile(wide, high, ground, color.takeIf { options.rarityStyle == "border" } ?: edge)
        if (color == null) return
        when (options.rarityStyle) {
            "gradient" -> glow?.draw(graphics)
            "bar" -> fill(1, Layout.CUT, 2, high - 2 * Layout.CUT, color)
        }
    }

    /** From the top down it fades out, inside of the border. */
    private fun glow(wide: Int, high: Int, color: Int) = Shape(wide, high, high).apply {
        for (row in 1 until high - 1) {
            val cut = maxOf(1, Layout.CUT - row, Layout.CUT - (high - 1 - row))
            fill(cut, row, wide - 2 * cut, 1, ARGB.color(GLOW * (high - row) / high, color))
        }
    }

    /** Says that there is more, and where. */
    private fun Canvas.scrolled(from: Int, at: Int, most: Int) {
        val style = options.scrollStyle
        if (style == "fade" || style == Design.SOFT_BAR) fade(from > 0, at < most)
        if (style == "bar" || style == Design.SOFT_BAR) bar(from)
        if (style == "fade" && from > 0) arrow(UP, pad)
        if (style == "fade" && at < most) arrow(DOWN, pad + layout.view - DOWN.height * unit)
        if (style == "pages") {
            val text = ink("§7${at + 1}§8/${layout.pages.size}")
            foot(text, width - pad - font.width(text.text) * layout.small)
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
        const val FADE = 14
        const val NOTCH = 20
        const val GLOW = 0x60
        val UP = Icon("...#...", "..###..", ".#####.", "#######")
        val DOWN = Icon("#######", ".#####.", "..###..", "...#...")
    }
}
