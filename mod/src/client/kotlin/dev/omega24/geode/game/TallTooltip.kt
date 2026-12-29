package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.engine.Relay
import dev.omega24.geode.hud.Hud
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.Minecraft
import kotlin.math.roundToInt

/**
 * How large a tooltip is and where it starts. One that does not fit above the strip gets smaller, down to half; when
 * that is not enough it starts at its top, and the mouse wheel moves it.
 */
object TallTooltip {
    private var percent: () -> Int = { 100 }
    private var canScroll: () -> Boolean = { false }
    private var isOwned = false
    private val isOn get() = isOwned && Boards.place.inSkyBlock

    /** With the part of a pixel: a touchpad sends steps smaller than one. */
    private var offset = 0f
    private var height = 0

    /** Whether the wheel can move one in this frame, and whether there was one in the last whole frame. */
    private var isTall = false
    private var wasTall = false

    /** Tests hear here where a tooltip starts and ends, and how much room there is, all in its own pixels. */
    var seen: ((top: Int, bottom: Int, room: Int) -> Unit)? = null

    fun own(scope: Scope, percent: () -> Int, canScroll: () -> Boolean) {
        this.percent = percent
        this.canScroll = canScroll
        isOwned = true
        scope.onStop { isOwned = false }
    }

    internal fun start() =
        Relay.of(ScreenEvents.AFTER_INIT).register { _, _, _, _ ->
            offset = 0f
            isTall = false
            wasTall = false
        }

    /** The strip stays free. */
    fun room(screenHeight: Int) = if (isOn && Hud.hasStrip) screenHeight - Hud.STRIP_HEIGHT else screenHeight

    fun size(room: Int, height: Int): Float {
        if (!isOn) return 1f
        val scale = Minecraft.getInstance().window.guiScale
        return dots(scale, percent(), room, height) / scale.toFloat()
    }

    /** Screen pixels for each pixel of the tooltip: only whole ones keep the letters sharp. */
    fun dots(guiScale: Int, percent: Int, room: Int, height: Int): Int {
        val least = (guiScale + 1) / 2
        val wanted = (guiScale * percent / 100f).roundToInt().coerceAtLeast(least)
        return (wanted downTo least).firstOrNull { (height + 2 * EDGE) * it <= room * guiScale } ?: least
    }

    fun place(room: Int, height: Int, y: Int) = top(room, height, y).also { seen?.invoke(it, it + height, room) }

    private fun top(room: Int, height: Int, y: Int): Int {
        if (!isOn) return y
        if (height + 2 * EDGE <= room) return maxOf(y, EDGE)
        if (!canScroll()) return y
        // Another height is another item.
        if (height != this.height) offset = 0f
        this.height = height
        offset = offset.coerceIn((room - height - 2 * EDGE).toFloat(), 0f)
        isTall = true
        return EDGE + offset.roundToInt()
    }

    /** Called once a frame: nobody says that a tooltip is gone. */
    fun frame() {
        wasTall = isTall
        isTall = false
    }

    /** Returns true when the wheel belongs to the tooltip, also at its end: the menu below must not move then. */
    fun wheel(by: Double): Boolean {
        if (!wasTall) return false
        val sensitivity = Minecraft
            .getInstance()
            .options
            .mouseWheelSensitivity()
            .get()
        offset += (by * sensitivity * STEP).toFloat()
        return true
    }

    private const val STEP = 20
    private const val EDGE = 6
}
