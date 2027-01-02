package dev.omega24.geode.module.font

import com.mojang.blaze3d.platform.NativeImage

/**
 * Letters of our own, from branding/font. They are as wide and as high as those of the game, so no line gets longer.
 * What we did not draw, such as é, stays as the game has it.
 */
object Own {
    private const val CELLS = 16

    fun pixels(plain: NativeImage) = over(plain, "/letters.png")

    fun smooth(plain: NativeImage): NativeImage = Smooth.draw(plain).use { over(it, "/letters-smooth.png") }

    private fun over(under: NativeImage, file: String): NativeImage {
        val own = Own::class.java.getResourceAsStream(file)!!.use { NativeImage.read(it) }
        val drawn = own.pixels
        put(drawn, own.width, under.pixels, under.width)
        drawn.forEachIndexed { i, color -> own.setPixel(i % own.width, i / own.width, color) }
        return own
    }

    /** Fills each empty cell of [own] with that of [under], which may have fewer pixels. Both are square. */
    fun put(own: IntArray, width: Int, under: IntArray, underWidth: Int) {
        require(width % underWidth == 0) { "$width is not a multiple of $underWidth" }
        val size = width / CELLS
        val times = width / underWidth
        for (cell in 0 until CELLS * CELLS) {
            val spots = List(size * size) {
                cell % CELLS * size + it % size to cell / CELLS * size + it / size
            }
            if (spots.any { (x, y) -> own[y * width + x] ushr 24 != 0 }) continue
            for ((x, y) in spots) own[y * width + x] = under[y / times * underWidth + x / times]
        }
    }
}
