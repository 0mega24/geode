package dev.omega24.geode.hud

import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.util.ARGB
import net.minecraft.util.FormattedCharSequence

/** What a part draws with. */
class Canvas(
    val graphics: GuiGraphicsExtractor,
    val font: Font,
    val guiScale: Int,
    /** Time since the last frame. */
    val frameSeconds: Float,
) {
    /** Whatever is drawn without a word about its look has this one. */
    var look = Style.menu

    /** As long as what goes over all of the screen; less in a small picture of it. */
    var screenWidth = graphics.guiWidth()

    /** The same for all that moves: more when you want it fast, and enough for all of the way when it is off. */
    val seconds get() = frameSeconds * look.speed

    /** The part as it looks now, with its ground. */
    fun part(part: HudPart) {
        val before = look
        look = part.look
        val beyond = part.beyond
        if (beyond > 0) tile(part.fullWidth, part.fullHeight)
        at(beyond.toFloat(), beyond.toFloat()) { with(part) { draw() } }
        look = before
    }

    /** The made-up values of an empty part. */
    internal fun sample(part: HudPart, rows: CardRows) {
        val before = look
        look = part.look
        if (part.card) tile(rows.width + 2 * Space.EDGE, rows.height + 2 * Space.EDGE)
        rows.draw(this, Space.EDGE, Space.EDGE)
        look = before
    }

    fun fill(x: Int, y: Int, width: Int, height: Int, color: Int) = graphics.fill(x, y, x + width, y + height, color)

    fun text(text: Component, x: Int, y: Int, color: Int = look.ink) =
        Texts.draw(graphics, font, text, x, y, color, look.hasShadow)

    fun text(text: FormattedCharSequence, x: Int, y: Int, color: Int = look.ink) =
        Texts.draw(graphics, font, text, x, y, color, look.hasShadow)

    fun text(text: String, x: Int, y: Int, color: Int = look.ink) =
        Texts.draw(graphics, font, text, x, y, color, look.hasShadow)

    fun textRight(text: String, right: Int, y: Int, color: Int = look.ink) = text(
        text,
        right - font.width(text),
        y,
        color,
    )

    fun textRight(text: Component, right: Int, y: Int, color: Int = look.ink) = text(
        text,
        right - font.width(text),
        y,
        color,
    )

    inline fun at(x: Float, y: Float, scale: Float = 1f, draw: () -> Unit) {
        graphics.pose().pushMatrix()
        graphics.pose().translate(x, y)
        graphics.pose().scale(scale, scale)
        draw()
        graphics.pose().popMatrix()
    }

    /** A flat area with its corners taken off, such as a slot. */
    fun spot(x: Int, y: Int, width: Int, height: Int, color: Int) = graphics.spot(x, y, width, height, color)

    /** The one tile: flat, with a thin edge. Its corners are cut in [cut] steps. */
    fun tile(
        width: Int,
        height: Int,
        fill: Int = look.fill(look.ground),
        edge: Int = if (look.hasEdge) Theme.cardEdge else fill,
        lowEdge: Int = edge,
        cut: Int = look.corners,
    ) {
        val key = Tile(width, height, fill, edge, lowEdge, cut, look.fade.takeIf { edge == Theme.cardEdge })
        tiles.getOrPut(key) { key.shape() }.draw(graphics)
        if (tiles.size > MOST_TILES) tiles.clear()
    }

    private data class Tile(
        val width: Int,
        val height: Int,
        val fill: Int,
        val edge: Int,
        val lowEdge: Int,
        val cut: Int,
        val fade: Int?,
    ) {
        private val most get() = 6 * cut + 7 + if (fade == null) 0 else 2 * (width + height) / FADE_STEP + 4

        /** A piece of the border. One that fades is made of short pieces, from the top left to the bottom right. */
        private fun Shape.border(x: Int, y: Int, width: Int, height: Int, color: Int) {
            if (fade == null) return fill(x, y, width, height, color)
            for (at in 0 until maxOf(width, height) step FADE_STEP) {
                val (right, down) = if (width > height) at to 0 else 0 to at
                val share = (x + right + y + down).toFloat() / (this@Tile.width + this@Tile.height)
                val mixed = ARGB.srgbLerp(share, Theme.accent, fade)
                fill(x + right, y + down, minOf(FADE_STEP, width - right), minOf(FADE_STEP, height - down), mixed)
            }
        }

        fun shape() = Shape(width, height, most).apply {
            for (y in 1 until cut) {
                val x = cut - y
                fill(x + 1, y, width - 2 * x - 2, 1, fill)
                fill(x + 1, height - 1 - y, width - 2 * x - 2, 1, fill)
                border(x, y, 1, 1, edge)
                border(width - 1 - x, y, 1, 1, edge)
                border(x, height - 1 - y, 1, 1, lowEdge)
                border(width - 1 - x, height - 1 - y, 1, 1, lowEdge)
            }
            val top = maxOf(cut, 1)
            fill(1, top, width - 2, height - 2 * top, fill)
            border(cut, 0, width - 2 * cut, 1, edge)
            border(cut, height - 1, width - 2 * cut, 1, lowEdge)
            val half = height / 2
            for (x in intArrayOf(0, width - 1)) {
                border(x, top, 1, half - top, edge)
                border(x, half, 1, height - half - top, lowEdge)
            }
        }
    }

    /** A line that is filled up to [share]. It is in screen pixels, so its ends are only a little round. */
    fun meter(
        x: Int,
        y: Int,
        width: Int,
        share: Float,
        color: Int,
        hasGround: Boolean = true,
        thick: Int = 2,
    ) {
        at(x.toFloat(), y.toFloat(), 1f / guiScale) {
            if (hasGround) spot(0, 0, width * guiScale, thick * guiScale, Theme.meter)
            val full = (width * guiScale * share).toInt()
            if (full > 2) spot(0, 0, full, thick * guiScale, color)
        }
    }

    private companion object {
        /** Tiles that grow or follow a theme leave many sizes behind. */
        const val MOST_TILES = 200

        /** How long a piece of a border is that fades. */
        private const val FADE_STEP = 4
        val tiles = HashMap<Tile, Shape>()
    }
}
