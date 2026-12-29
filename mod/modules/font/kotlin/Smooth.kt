package dev.omega24.geode.module.font

import com.mojang.blaze3d.platform.NativeImage
import java.awt.BasicStroke
import java.awt.Color
import java.awt.RenderingHints
import java.awt.geom.Line2D
import java.awt.image.BufferedImage

/**
 * Letters with round edges, drawn from the game's own while it runs, so no picture of Mojang is in our files.
 * Each letter pixel becomes a round pen stroke to its neighbours.
 */
object Smooth {
    /** A letter of 48 pixels is sharp at GUI scale 2, 3 and 4. */
    private const val SIZE = 6
    private const val CELL = 8
    private const val CELLS = 16

    fun draw(plain: NativeImage): NativeImage {
        val pixels = draw(plain.pixels, plain.width, plain.height)
        val new = NativeImage(plain.width * SIZE, plain.height * SIZE, true)
        pixels.forEachIndexed { i, color -> if (color != 0) new.setPixel(i % new.width, i / new.width, color) }
        return new
    }

    fun draw(plain: IntArray, width: Int, height: Int): IntArray {
        require(width == CELL * CELLS && height == width) { "the letters of the game are $width x $height" }
        val new = BufferedImage(width * SIZE, height * SIZE, BufferedImage.TYPE_INT_ARGB)
        val pen = new.createGraphics()
        pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        pen.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        pen.color = Color.WHITE
        pen.stroke = BasicStroke(SIZE.toFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        for (top in 0 until height step CELL) {
            for (left in 0 until width step CELL) {
                fun on(x: Int, y: Int) =
                    x in 0 until CELL && y in 0 until CELL && plain[(top + y) * width + left + x] ushr 24 != 0

                fun middle(at: Int) = (at + 0.5) * SIZE
                // A stroke must not run into the next letter's cell.
                pen.setClip(left * SIZE, top * SIZE, CELL * SIZE, CELL * SIZE)
                for (y in 0 until CELL) {
                    for (x in 0 until CELL) {
                        if (!on(x, y)) continue

                        fun line(toX: Int, toY: Int) = pen.draw(
                            Line2D.Double(middle(left + x), middle(top + y), middle(left + toX), middle(top + toY)),
                        )
                        line(x, y)
                        if (on(x + 1, y)) line(x + 1, y)
                        if (on(x, y + 1)) line(x, y + 1)
                        for (side in listOf(-1, 1)) {
                            if (on(x + side, y + 1) && !on(x + side, y) && !on(x, y + 1)) line(x + side, y + 1)
                        }
                    }
                }
            }
        }
        pen.dispose()
        return new.getRGB(0, 0, new.width, new.height, null, 0, new.width)
    }
}
