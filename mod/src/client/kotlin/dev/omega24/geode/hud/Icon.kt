package dev.omega24.geode.hud

/**
 * A small picture out of single pixels: `#` in the main colour, `+` lighter, `-` darker.
 *
 * shortcut: these stand in until the user's own textures exist, then a sprite is the better way.
 */
class Icon(vararg rows: String) {
    private class Run(val x: Int, val y: Int, val width: Int, val kind: Char)

    val width = rows.maxOf { it.length }
    val height = rows.size

    private val runs =
        rows.flatMapIndexed { y, row ->
            RUN.findAll(row).map { Run(it.range.first, y, it.value.length, it.value[0]) }
        }

    fun draw(canvas: Canvas, x: Int, y: Int, color: Int) {
        for (run in runs) {
            val shade = when (run.kind) {
                '+' -> lighter(color)
                '-' -> darker(color)
                else -> color
            }
            canvas.fill(x + run.x, y + run.y, run.width, 1, shade)
        }
    }

    companion object {
        private val RUN = Regex("""#+|\++|-+""")

        val HEART = Icon(".##.##.", "#++####", "#+#####", "######-", ".####-.", "..##-..", "...-...")
        val SHIELD = Icon("#######", "#++###-", "#+####-", "#+####-", "######-", ".####-.", "..##-..")
        val DROP = Icon("...#...", "..##...", "..+##..", ".+###-.", ".+###-.", ".####-.", "..--...")
        val COIN = Icon("..###..", ".#+++#.", "#+##-##", "#+##-##", "#+##-##", ".#---#.", "..###..")
        val BITS = Icon("...#...", "..#+#..", ".#++##.", "#++###-", ".####-.", "..##-..", "...-...")
        val GEM = Icon(".#####.", "#+++##-", "#++###-", ".#+##-.", ".####-.", "..##-..", "...-...")
        val SUN = Icon("#..##..#", "........", "..####..", "#.####.#", "#.####.#", "..####..", "........", "#..##..#")
        val MOON = Icon("...###..", "....###.", ".....###", ".....###", ".....###", "#...###.", ".#####..", "..###...")
    }
}
