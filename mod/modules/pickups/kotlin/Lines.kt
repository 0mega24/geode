package dev.omega24.geode.module.pickups

import dev.omega24.geode.core.grouped
import dev.omega24.geode.game.Gain
import dev.omega24.geode.hud.Theme
import net.minecraft.network.chat.Component
import kotlin.math.abs

/** One line per item, which adds up while it stays. Of more than [most] only the newest show. */
class Lines(private val most: () -> Int, private val lifetime: () -> Long) {
    class Line(val name: String, var count: Int, var time: Long) {
        var text: Component = Component.empty()
        var slide = -20f
    }

    private val all = mutableListOf<Line>()

    /** In the order in which they came. */
    var shown = emptyList<Line>()
        private set

    /** How many lines there is no room for. */
    val more get() = all.size - shown.size

    fun add(gain: Gain, now: Long) {
        // What a compactor took is no loss, but it is no gain any more either.
        val isGain = gain.count > 0 || gain.isTurned
        val old = all.firstOrNull { it.name == gain.name && (it.count > 0) == isGain }
        if (old == null && gain.isTurned) return
        val line = old ?: Line(gain.name, 0, 0).also { all += it }
        line.count += gain.count
        if (gain.isTurned && line.count <= 0) {
            all -= line
        } else {
            // All of one message is equally new.
            line.time = all.maxOf { it.time }.takeIf { now - it < TOGETHER } ?: now
            line.text = Theme.paint("${if (line.count > 0) "§a+" else "§c"}${grouped(line.count)} ${line.name}")
        }
        choose()
    }

    fun expire(now: Long) {
        val isLess = all.removeIf { now - it.time > lifetime() }
        if (isLess || shown.size != minOf(all.size, most())) choose()
    }

    private fun choose() {
        val best = all.sortedWith(compareByDescending<Line> { it.time }.thenByDescending { abs(it.count) }).take(most())
        shown = all.filter { it in best }
    }

    private companion object {
        const val TOGETHER = 50L
    }
}
