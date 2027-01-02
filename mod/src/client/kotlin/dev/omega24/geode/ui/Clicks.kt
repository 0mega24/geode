package dev.omega24.geode.ui

import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.Scope
import dev.omega24.geode.hud.Clickable
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.sounds.SoundEvents

class Clicks : Clickable {
    private class ClickArea(val x: Int, val y: Int, val width: Int, val height: Int, val click: () -> Unit) {
        fun has(mouseX: Int, mouseY: Int) = mouseX in x until x + width && mouseY in y until y + height
    }

    private val spots = mutableListOf<ClickArea>()
    override var mouseX = 0
        private set
    override var mouseY = 0
        private set

    /** Draws all of it with [run]; below an open list the mouse is on nothing. What it costs is counted for [screens]. */
    fun draw(mouseX: Int, mouseY: Int, run: () -> Unit) {
        spots.clear()
        val isCovered = DropDown.isOpen && this !== DropDown.clicks
        this.mouseX = if (isCovered) -1 else mouseX
        this.mouseY = if (isCovered) -1 else mouseY
        Perf.run(screens, Cost.FRAME, run)
    }

    override fun spot(x: Int, y: Int, width: Int, height: Int, click: () -> Unit) {
        spots += ClickArea(x, y, width, height, click)
    }

    fun has(x: Int, y: Int) = spots.any { it.has(x, y) }

    /** Whether there was something to click. */
    fun click(x: Int, y: Int): Boolean {
        // What was drawn last lies on top.
        val spot = spots.lastOrNull { it.has(x, y) } ?: return false
        Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f))
        spot.click()
        return true
    }

    companion object {
        /** All screens of Geode; a mistake in one of them stops the game as in any other screen. */
        val screens = Scope("screens")
    }
}
