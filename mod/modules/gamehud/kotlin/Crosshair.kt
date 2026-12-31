package dev.omega24.geode.module.gamehud

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.debug.DebugScreenEntries
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.resources.Identifier
import net.minecraft.world.level.GameType
import kotlin.math.roundToInt

/** The crosshair in another shape, color or size, or also while you look at yourself from behind. */
internal class Crosshair {
    var shape = ""

    /** Null for that of the game, which is the opposite of what is behind it. */
    var color: Int? = null
    var percent = 100
    var inThird = false
    val isOfGame get() = shape !in SHAPES && color == null && percent == 100 && !inThird

    /** In whole pixels of the screen, so each side is as long as the other. */
    fun draw(graphics: GuiGraphicsExtractor, ofGame: Runnable) {
        val game = Minecraft.getInstance()
        val camera = game.options.cameraType
        val isThere = camera.isFirstPerson || (inThird && !camera.isMirrored)
        if (!isThere || game.gameMode?.playerMode == GameType.SPECTATOR ||
            game.debugEntries.isCurrentlyEnabled(DebugScreenEntries.THREE_DIMENSIONAL_CROSSHAIR)
        ) {
            return ofGame.run()
        }
        graphics.nextStratum()
        val scale = game.window.guiScale
        val pose = graphics.pose()
        pose.pushMatrix()
        pose.scale(1f / scale, 1f / scale)
        val x = graphics.guiWidth() * scale / 2
        val y = graphics.guiHeight() * scale / 2
        val thick = scale.coerceAtLeast(1)
        val low = thick / 2
        val arm = (ARM * scale * percent / 100f).roundToInt()
        val gap = if (shape == OPEN) (arm / 2).coerceAtLeast(1) else 0
        when (shape) {
            CROSS, OPEN -> {
                graphics.area(x - low - arm, y - low, arm - gap, thick)
                graphics.area(x - low + thick + gap, y - low, arm - gap, thick)
                graphics.area(x - low, y - low - arm, thick, arm - gap)
                graphics.area(x - low, y - low + thick + gap, thick, arm - gap)
                if (shape == CROSS) graphics.area(x - low, y - low, thick, thick)
            }

            DOT -> {
                val size = (2 * scale * percent / 100f).roundToInt().coerceAtLeast(1)
                graphics.area(x - size / 2, y - size / 2, size, size)
            }

            else -> {
                val size = (PICTURE * scale * percent / 100f).roundToInt()
                val pipeline = if (color == null) RenderPipelines.CROSSHAIR else RenderPipelines.GUI_TEXTURED
                graphics.blitSprite(pipeline, SPRITE, x - size / 2, y - size / 2, size, size, color ?: -1)
            }
        }
        pose.popMatrix()
    }

    private fun GuiGraphicsExtractor.area(x: Int, y: Int, width: Int, height: Int) {
        val color = color
        if (color != null) return fill(x, y, x + width, y + height, color)
        fill(RenderPipelines.GUI_INVERT, x, y, x + width, y + height, -1)
    }

    companion object {
        private const val CROSS = "cross"
        private const val OPEN = "open cross"
        private const val DOT = "dot"
        val SHAPES = listOf(CROSS, OPEN, DOT)
        private const val ARM = 4
        private const val PICTURE = 15
        private val SPRITE = Identifier.withDefaultNamespace("hud/crosshair")
    }
}
