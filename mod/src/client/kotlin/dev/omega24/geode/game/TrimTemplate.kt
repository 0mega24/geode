package dev.omega24.geode.game

import com.mojang.blaze3d.platform.NativeImage
import net.minecraft.util.ARGB
import java.nio.file.Path

/**
 * A trim to start from: each part of the body with a line around each of its sides, in a gray of its own. In these grays
 * a trim takes the color that you pick, as those of the game do.
 */
object TrimTemplate {
    const val NAME = "Template"

    /** A part of the body on the picture, as the game cuts it: from a corner, and how many pixels it measures. */
    private class BodyPart(val x: Int, val y: Int, val wide: Int, val high: Int, val deep: Int, val gray: Int)

    private val UPPER = listOf(
        BodyPart(0, 0, 8, 8, 8, 0xE0),
        BodyPart(16, 16, 8, 12, 4, 0xC0),
        BodyPart(40, 16, 4, 12, 4, 0xA0),
        BodyPart(0, 16, 4, 12, 4, 0x80),
    )
    private val LEGS = listOf(BodyPart(16, 16, 8, 12, 4, 0xC0), BodyPart(0, 16, 4, 12, 4, 0xA0))

    fun write(folder: Path) {
        paint(UPPER).use { it.writeToFile(folder.resolve("$NAME.png")) }
        paint(LEGS).use { it.writeToFile(folder.resolve("${NAME}_legs.png")) }
    }

    private fun paint(parts: List<BodyPart>) = NativeImage(WIDE, WIDE / 2, true).apply {
        for (part in parts) sides(part).forEach { outline(it, ARGB.color(part.gray, part.gray, part.gray)) }
    }

    private fun NativeImage.outline(side: List<Int>, color: Int) {
        val (x, y, wide, high) = side
        for (i in 0 until wide * high) {
            val (right, down) = i % wide to i / wide
            val isEdge = right == 0 || down == 0 || right == wide - 1 || down == high - 1
            if (isEdge) setPixel(x + right, y + down, color)
        }
    }

    /** The top and the bottom stand above the four sides. */
    private fun sides(part: BodyPart) = with(part) {
        listOf(
            listOf(x + deep, y, wide, deep),
            listOf(x + deep + wide, y, wide, deep),
            listOf(x, y + deep, deep, high),
            listOf(x + deep, y + deep, wide, high),
            listOf(x + deep + wide, y + deep, deep, high),
            listOf(x + 2 * deep + wide, y + deep, wide, high),
        )
    }

    private const val WIDE = 64
}
