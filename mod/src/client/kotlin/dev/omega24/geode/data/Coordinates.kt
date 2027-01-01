package dev.omega24.geode.data

import net.minecraft.core.BlockPos

/** Places as players and mods write them. After SkyHanni (LGPL-2.1) and CoordScanner of waypointer (GPL-3.0). */
object Coordinates {
    private const val BETWEEN = """(?:\.\d+)?[,;/ ]+"""
    private const val END = """(?:\.\d+)?(?![\w-])"""
    private val NAMED =
        Regex(
            """\bx[:= ]*(-?\d{1,5})${BETWEEN}y[:= ]*(-?\d{1,3})${BETWEEN}z[:= ]*(-?\d{1,5})$END""",
            RegexOption.IGNORE_CASE,
        )
    private val BARE = Regex("""(?<![\w.-])(-?\d{1,5})$BETWEEN(-?\d{1,3})$BETWEEN(-?\d{1,5})$END""")
    private val HEIGHTS = -64..320
    private val AROUND = " |-,:;()[]".toCharArray()

    /** `x: 1, y: 2, z: 3`, as Patcher and most other mods write it. */
    fun write(at: BlockPos) = "x: ${at.x}, y: ${at.y}, z: ${at.z}"

    /** What stands behind the numbers, as other mods put the area there and a ping its word. */
    fun note(text: String) = NAMED
        .find(text)
        ?.let { text.substring(it.range.last + 1).trim(*AROUND) }
        ?.takeIf { it.isNotEmpty() && it.length <= 24 }

    /** The place that a message is about. Numbers without letters are one only when they are all of it. */
    fun read(
        text: String,
    ) = place(NAMED.find(text) ?: BARE.matchEntire(text.trim(*AROUND.filter { it != '-' }.toCharArray())))

    /** The place in one line of a list, and what else the line says. */
    fun readLine(line: String): Pair<BlockPos, String>? {
        val found = NAMED.find(line) ?: BARE.find(line) ?: return null
        val at = place(found) ?: return null
        val behind = line.substring(found.range.last + 1).trim(*AROUND)
        return at to behind.ifEmpty { line.substring(0, found.range.first).trim(*AROUND) }
    }

    private fun place(found: MatchResult?): BlockPos? {
        val (x, y, z) = found?.destructured ?: return null
        return BlockPos(x.toInt(), y.toInt(), z.toInt()).takeIf { it.y in HEIGHTS }
    }
}
