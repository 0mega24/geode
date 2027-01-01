package dev.omega24.geode.hud

import net.minecraft.util.ARGB
import kotlin.math.roundToInt

/** What shows your items gets a color for a moment, and shakes when [shakes], after a change of your health or mana. */
class Pulse(private val shakes: Boolean) {
    /** What matters more comes last. */
    enum class Change(val color: () -> Int) {
        MANA({ BarText.mana }),
        HEALING({ Theme.green }),
        DAMAGE({ Theme.red }),
    }

    private val sway = Spring(0f)
    private var light = 0f
    private var change = Change.MANA

    /** What it shows now, if anything. */
    val shown get() = change.takeIf { light > 0 }

    /**
     * How far it is to the right now, in whole pixels of the screen: what stands between two of them is drawn anew in
     * each frame.
     */
    var right = 0f
        private set

    /** [share] is how much of all your health or mana it was. */
    fun start(change: Change, share: Float) {
        if (light > OVER && change < this.change) return
        this.change = change
        light = 1f
        if (shakes && change == Change.DAMAGE) sway.speed = PUSH * (1 + share.coerceAtMost(1f))
    }

    fun step(seconds: Float, guiScale: Int) {
        light = (light - seconds / FADE).coerceAtLeast(0f)
        right = (sway.step(0f, seconds) * guiScale).roundToInt() / guiScale.toFloat()
    }

    /** Over what shows the items, which starts at 0,0. */
    fun draw(canvas: Canvas, width: Int, height: Int) {
        if (light <= 0) return
        val edge = ARGB.color((BORDER * light).toInt(), change.color())
        canvas.fill(0, 0, width, height, ARGB.color((GROUND * light).toInt(), edge))
        canvas.fill(0, 0, width, 1, edge)
        canvas.fill(0, height - 1, width, 1, edge)
        canvas.fill(0, 1, 1, height - 2, edge)
        canvas.fill(width - 1, 1, 1, height - 2, edge)
    }

    private companion object {
        /** In seconds. */
        const val FADE = 0.7f

        /** From here on what matters less may take its place. */
        const val OVER = 0.4f
        const val PUSH = 90f
        const val BORDER = 255f
        const val GROUND = 80f
    }
}
