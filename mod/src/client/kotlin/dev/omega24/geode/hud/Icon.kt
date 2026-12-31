package dev.omega24.geode.hud

import dev.omega24.geode.game.GeodeTextures
import net.minecraft.client.renderer.RenderPipelines

/**
 * A small picture out of single pixels: `#` in the main colour, `+` lighter, `-` darker.
 *
 * These stand in until the texture pack has a sprite with the name, see [GeodeTextures].
 */
class Icon(vararg rows: String) {
    private class PixelRun(val x: Int, val y: Int, val width: Int, val kind: Char)

    val width = rows.maxOf { it.length }
    val height = rows.size

    private val runs =
        rows.flatMapIndexed { y, row ->
            RUN.findAll(row).map { PixelRun(it.range.first, y, it.value.length, it.value[0]) }
        }

    private var shape: Shape? = null
    private var color = 0
    private var name = ""

    fun draw(canvas: Canvas, x: Int, y: Int, color: Int) {
        GeodeTextures.sign(name)?.let {
            return canvas.graphics.blitSprite(RenderPipelines.GUI_TEXTURED, it, x, y, width, height, color)
        }
        val ready = shape?.takeIf { color == this.color } ?: shape(color).also {
            shape = it
            this.color = color
        }
        canvas.at(x.toFloat(), y.toFloat()) { ready.draw(canvas.graphics) }
    }

    private fun shape(color: Int) = Shape(width, height, runs.size).also {
        for (run in runs) {
            val shade = when (run.kind) {
                '+' -> lighter(color)
                '-' -> darker(color)
                else -> color
            }
            it.fill(run.x, run.y, run.width, 1, shade)
        }
    }

    companion object {
        private val RUN = Regex("""#+|\++|-+""")

        val HEART = Icon(".##.##.", "#++####", "#+#####", "######-", ".####-.", "..##-..", "...-...")
        val SHIELD = Icon("#######", "#++###-", "#+####-", "#+####-", "######-", ".####-.", "..##-..")
        val STAR = Icon("...+...", "..+#+..", "+++###-", ".+###-.", "..###..", ".##-##.", ".#...-.")
        val BUBBLE = Icon("..###..", ".#...#.", "#.++..#", "#.+...#", "#.....#", ".#...#.", "..###..")
        val CLOCK = Icon("..###..", ".#.+.#.", "#..+..#", "#..++.#", "#.....#", ".#...#.", "..###..")
        val WAVES = Icon(".......", ".##..##", "#..##..", ".......", ".##..##", "#..##..", ".......")
        val BOLT = Icon("...##..", "..##...", ".##....", ".#####.", "...##..", "..##...", ".##....")
        val COIN = Icon("..###..", ".#+++#.", "#+##-##", "#+##-##", "#+##-##", ".#---#.", "..###..")
        val BITS = Icon("...#...", "..#+#..", ".#++##.", "#++###-", ".####-.", "..##-..", "...-...")
        val GEM = Icon(".#####.", "#+++##-", "#++###-", ".#+##-.", ".####-.", "..##-..", "...-...")
        val SUN = Icon("#..##..#", "........", "..####..", "#.####.#", "#.####.#", "..####..", "........", "#..##..#")
        val MOON = Icon("...###..", "....###.", ".....###", ".....###", ".....###", "#...###.", ".#####..", "..###...")

        init {
            // The names of the sprites; textures/blank_sheets.py reads them here.
            mapOf(
                "heart" to HEART,
                "shield" to SHIELD,
                "star" to STAR,
                "bubble" to BUBBLE,
                "waves" to WAVES,
                "bolt" to BOLT,
                "coin" to COIN,
                "bits" to BITS,
                "gem" to GEM,
                "clock" to CLOCK,
                "sun" to SUN,
                "moon" to MOON,
            ).forEach { (name, icon) -> icon.name = name }
        }
    }
}
