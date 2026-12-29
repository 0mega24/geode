package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.engine.Relay
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents

/** A tooltip that is taller than the screen starts at its top, and the mouse wheel moves it. */
object TallTooltip {
    private var isWanted: () -> Boolean = { false }
    private var offset = 0
    private var height = 0

    /** Tests hear here where a tooltip starts and ends, and how much room there is, all in its own pixels. */
    var seen: ((top: Int, bottom: Int, room: Int) -> Unit)? = null

    fun own(scope: Scope, isWanted: () -> Boolean) {
        this.isWanted = isWanted
        scope.onStop { this.isWanted = { false } }
    }

    internal fun start() =
        Relay.of(ScreenEvents.AFTER_INIT).register { _, screen, _, _ ->
            offset = 0
            ScreenMouseEvents.afterMouseScroll(screen).register { _, _, _, _, wheel, isUsed ->
                offset += (wheel * STEP).toInt()
                isUsed
            }
        }

    fun place(screenHeight: Int, height: Int, y: Int) =
        top(screenHeight, height, y).also { seen?.invoke(it, it + height, screenHeight) }

    private fun top(screenHeight: Int, height: Int, y: Int): Int {
        if (!isWanted() || height + 2 * EDGE <= screenHeight) return y
        // Another height is another item.
        if (height != this.height) offset = 0
        this.height = height
        offset = offset.coerceIn(screenHeight - height - 2 * EDGE, 0)
        return EDGE + offset
    }

    private const val STEP = 20
    private const val EDGE = 6
}
