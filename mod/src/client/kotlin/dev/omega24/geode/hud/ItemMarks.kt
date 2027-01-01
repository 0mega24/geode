package dev.omega24.geode.hud

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.resources.Identifier
import net.minecraft.util.ARGB

/** One picture is one draw call; the three rectangles of [Spots] made the item grid three times as slow. */
private val SLOTS =
    mapOf(18 to "slot_18", 16 to "slot_16").mapValues { Identifier.fromNamespaceAndPath("geode", it.value) }

fun GuiGraphicsExtractor.spot(x: Int, y: Int, width: Int, height: Int, color: Int) {
    val picture = if (height == 16) SLOTS[width] else null
    if (picture != null) return blitSprite(RenderPipelines.GUI_TEXTURED, picture, x, y, width, height, color)
    val isThin = width == 1 || height == 1
    if (isThin) return fill(x, y, x + width, y + height, color)
    pose().pushMatrix()
    pose().translate(x.toFloat(), y.toFloat())
    Spots.draw(this, width, height, color)
    pose().popMatrix()
}

/** A line around an item and a breath of the same colour over it. */
fun GuiGraphicsExtractor.frame(x: Int, y: Int, size: Int, color: Int, fill: Int) {
    fill(x, y, x + size, y + size, ARGB.color(fill, color))
    fill(x, y, x + size, y + 1, color)
    fill(x, y + size - 1, x + size, y + size, color)
    fill(x, y + 1, x + 1, y + size - 1, color)
    fill(x + size - 1, y + 1, x + size, y + size - 1, color)
}

/**
 * A small sign on an item, from the 9x9 picture `textures/gui/sprites/<name>.png`. One dot of it is [share] of a
 * game pixel, in whole screen pixels, so it stays sharp.
 */
fun GuiGraphicsExtractor.mark(name: String, x: Int, y: Int, share: Float) {
    val scale = Minecraft.getInstance().window.guiScale
    pose().pushMatrix()
    pose().translate(x.toFloat(), y.toFloat())
    pose().scale((scale * share).toInt().coerceAtLeast(1).toFloat() / scale)
    blitSprite(RenderPipelines.GUI_TEXTURED, Identifier.fromNamespaceAndPath("geode", name), 0, 0, 9, 9)
    pose().popMatrix()
}
