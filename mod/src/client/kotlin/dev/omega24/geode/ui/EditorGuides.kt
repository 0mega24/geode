package dev.omega24.geode.ui

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPositions
import dev.omega24.geode.hud.MenuTheme
import dev.omega24.geode.hud.Theme
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.resources.Identifier
import net.minecraft.util.ARGB

private const val GRID_STRENGTH = 60

private const val GAP_STRENGTH = 130

/** Half of the band that shows a gap: a number has room in it. */
private const val HALF = 6
private const val BLOCK = 16

internal fun Canvas.grid(area: ScreenRectangle) {
    val color = ARGB.color(GRID_STRENGTH, Theme.quiet)
    for (x in area.left()..area.right() step HudGrip.GRID) fill(x, area.top(), 1, area.height(), color)
    for (y in area.top()..area.bottom() step HudGrip.GRID) fill(area.left(), y, area.width(), 1, color)
}

/** The lines that hold what you drag, the gaps that are the same, and where it stands when you let go. */
internal fun Canvas.guides(target: HudTarget) {
    target.snap.lineX?.let { fill(it, 0, 1, graphics.guiHeight(), Theme.accent) }
    target.snap.lineY?.let { fill(0, it, graphics.guiWidth(), 1, Theme.accent) }
    target.snap.gaps.forEach { gap(it) }
    val land = target.land ?: return
    at(land.left() - 1f, land.top() - 1f) {
        tile(land.width() + 2, land.height() + 2, ARGB.color(MenuTheme.BREATH, Theme.title), Theme.title, cut = 1)
    }
}

/** A band as wide as the gap, and how many pixels that is. */
private fun Canvas.gap(gap: HudPositions.EqualGap) {
    val size = gap.to - gap.from
    val color = ARGB.color(GAP_STRENGTH, Theme.accent)
    if (gap.isAcross) {
        fill(gap.from, gap.at - HALF, size, 2 * HALF, color)
    } else {
        fill(gap.at - HALF, gap.from, 2 * HALF, size, color)
    }
    val middle = gap.from + size / 2
    val (x, y) = if (gap.isAcross) middle to gap.at else gap.at to middle
    text("$size", x - font.width("$size") / 2, y - 4, Theme.title)
}

/** Snow, a cave or the sky in place of the world, so you see whether you can read the HUD there. */
internal fun GuiGraphicsExtractor.ground(name: String) {
    val block = when (name) {
        EditorKeys.SNOW -> "snow"
        EditorKeys.CAVE -> "deepslate"
        EditorKeys.SKY -> return fillGradient(0, 0, guiWidth(), guiHeight(), Theme.SKY_HIGH, Theme.SKY_LOW)
        else -> return
    }
    val picture = Identifier.withDefaultNamespace("textures/block/$block.png")
    blit(RenderPipelines.GUI_TEXTURED, picture, 0, 0, 0f, 0f, guiWidth(), guiHeight(), BLOCK, BLOCK)
}
