package dev.omega24.geode.ui

import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.Scope
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.key
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.sounds.SoundEvents

/** Something with buttons. What can be clicked is noted while it is drawn, so the two always agree. */
interface Clickable {
    val mouseX: Int
    val mouseY: Int

    fun over(x: Int, y: Int, width: Int, height: Int) =
        mouseX in x until x + width && mouseY in y until y + height

    fun spot(x: Int, y: Int, width: Int, height: Int, click: () -> Unit)

    /** Where that is on the screen, in pixels of the game. */
    fun place(x: Int, y: Int, width: Int, height: Int) = ScreenRectangle(x, y, width, height)

    /** Goes to where that can be seen, when it is on a page that scrolls. */
    fun reveal(y: Int, height: Int) {
        // What does not scroll is seen already.
    }

    fun Canvas.button(
        text: String,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        chosen: Boolean = false,
        click: () -> Unit,
    ) {
        val isLit = over(x, y, width, height)
        val bright = chosen || isLit
        at(x.toFloat(), y.toFloat()) {
            key(width, height, isLit, chosen)
            text(text, (width - font.width(text) + 1) / 2, (height - 8) / 2, if (bright) Theme.text else Theme.quiet)
        }
        spot(x, y, width, height, click)
    }
}

/** What [clicks] has of a list that scrolls: only from the first to the last of [seen], as no more of it is drawn. */
class SeenClicks(private val clicks: Clickable, val seen: IntRange) : Clickable {
    override val mouseX get() = clicks.mouseX
    override val mouseY get() = clicks.mouseY

    override fun over(x: Int, y: Int, width: Int, height: Int) = mouseY in seen && clicks.over(x, y, width, height)

    override fun spot(x: Int, y: Int, width: Int, height: Int, click: () -> Unit) {
        val top = maxOf(y, seen.first)
        val bottom = minOf(y + height, seen.last + 1)
        if (bottom > top) clicks.spot(x, top, width, bottom - top, click)
    }
}

class Clicks : Clickable {
    private class ClickArea(val x: Int, val y: Int, val width: Int, val height: Int, val click: () -> Unit) {
        fun has(mouseX: Int, mouseY: Int) = mouseX in x until x + width && mouseY in y until y + height
    }

    private val spots = mutableListOf<ClickArea>()
    override var mouseX = 0
        private set
    override var mouseY = 0
        private set

    /** Draws all of it with [run]. What it costs is counted for [screens]. */
    fun draw(mouseX: Int, mouseY: Int, run: () -> Unit) {
        spots.clear()
        this.mouseX = mouseX
        this.mouseY = mouseY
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
