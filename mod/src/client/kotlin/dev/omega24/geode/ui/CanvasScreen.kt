package dev.omega24.geode.ui

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

/** A screen that draws as the HUD does, on the same dark ground as the menus of the game. */
abstract class CanvasScreen(title: String, protected val clicks: Clicks = Clicks()) :
    Screen(Component.literal(title)),
    Clickable by clicks {
    protected abstract fun Canvas.draw()

    override fun isPauseScreen() = false

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        extractTransparentBackground(graphics)
        clicks.draw(mouseX, mouseY) { Canvas(graphics, font, minecraft.window.guiScale, 0f).draw() }
    }

    /** Whether a click there counts; rows that were scrolled away do not. */
    protected open fun reaches(x: Int, y: Int) = true

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean): Boolean {
        if (super.mouseClicked(event, isDouble)) return true
        val x = event.x().toInt()
        val y = event.y().toInt()
        return reaches(x, y) && clicks.click(x, y)
    }
}
