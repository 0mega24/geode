package dev.omega24.geode.game

import com.mojang.blaze3d.platform.NativeImage
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap
import net.minecraft.util.ARGB

/** The [pixels] of a trim whose [grays] are to be other colors. It looks at each of them once, for all colors together. */
class TrimPaint(val pixels: Pixels, grays: List<Int>) {
    class Pixels(val wide: Int, val high: Int, val all: IntArray) {
        constructor(picture: NativeImage) : this(picture.width, picture.height, picture.pixels)
    }

    private val places = Int2IntOpenHashMap().apply {
        defaultReturnValue(-1)
        grays.forEachIndexed { i, gray -> put(ARGB.opaque(gray), i) }
    }

    /** Which of the grays the picture has. */
    val isThere: List<Boolean>

    /** One that has other colors too keeps all of them. */
    val isGray = grays.isNotEmpty() && pixels.all.all { ARGB.alpha(it) == 0 || places.get(ARGB.opaque(it)) >= 0 }

    init {
        val isSeen = BooleanArray(grays.size)
        for (pixel in pixels.all) {
            val place = if (ARGB.alpha(pixel) == 0) -1 else places.get(ARGB.opaque(pixel))
            if (place >= 0) isSeen[place] = true
        }
        isThere = isSeen.toList()
    }

    /** The picture once for each of [all], side by side. Each has a color for every gray. */
    fun inColors(all: List<List<Int>>): NativeImage {
        val wide = pixels.wide
        val shades = all.map { it.toIntArray() }
        val out = NativeImage(wide * all.size, pixels.high, false)
        for ((i, pixel) in pixels.all.withIndex()) {
            val alpha = ARGB.alpha(pixel)
            val place = if (alpha == 0) -1 else places.get(ARGB.opaque(pixel))
            for (step in shades.indices) {
                val color = if (place < 0) pixel else ARGB.color(alpha, shades[step].getOrElse(place) { pixel })
                out.setPixel(step * wide + i % wide, i / wide, color)
            }
        }
        return out
    }
}
