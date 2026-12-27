package dev.omega24.geode.ui

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Theme
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents

/** A screen that draws as the HUD does. It notes what can be clicked while it draws, so the two always agree. */
abstract class CanvasScreen(title: String) : Screen(Component.literal(title)) {
    protected class Spot(val x: Int, val y: Int, val width: Int, val height: Int, val click: () -> Unit) {
        fun has(mouseX: Int, mouseY: Int) = mouseX in x until x + width && mouseY in y until y + height
    }

    private val spots = mutableListOf<Spot>()
    protected var mouseX = 0
        private set
    protected var mouseY = 0
        private set

    protected abstract fun Canvas.draw()

    override fun isPauseScreen() = false

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        spots.clear()
        this.mouseX = mouseX
        this.mouseY = mouseY
        Canvas(graphics, font, minecraft.window.guiScale, 0f).draw()
    }

    protected fun over(x: Int, y: Int, width: Int, height: Int) =
        mouseX in x until x + width && mouseY in y until y + height

    protected fun spot(x: Int, y: Int, width: Int, height: Int, click: () -> Unit) {
        spots += Spot(x, y, width, height, click)
    }

    protected fun Canvas.button(
        text: String,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        chosen: Boolean = false,
        click: () -> Unit,
    ) {
        val bright = chosen || over(x, y, width, height)
        at(x.toFloat(), y.toFloat()) {
            tile(
                width,
                height,
                if (chosen) Theme.cardEdge else Theme.slot,
                if (bright) Theme.selectedTop else Theme.cardEdge,
                cut = 1,
            )
            text(text, (width - font.width(text) + 1) / 2, (height - 8) / 2, if (bright) Theme.text else Theme.quiet)
        }
        spot(x, y, width, height, click)
    }

    /** Whether a click at this height counts for [spot]; rows that were scrolled away do not. */
    protected open fun reaches(spot: Spot, y: Int) = true

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean): Boolean {
        if (super.mouseClicked(event, isDouble)) return true
        val x = event.x().toInt()
        val y = event.y().toInt()
        // What was drawn last lies on top.
        val spot = spots.lastOrNull { it.has(x, y) }?.takeIf { reaches(it, y) } ?: return false
        minecraft.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f))
        spot.click()
        return true
    }
}
