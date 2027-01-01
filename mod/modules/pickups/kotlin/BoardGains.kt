package dev.omega24.geode.module.pickups

import dev.omega24.geode.core.readNumber
import dev.omega24.geode.game.short
import kotlin.math.abs

/**
 * What you got or lost of what the sidebar counts, which adds up while it stays. Hypixel itself writes `(+5)` behind the
 * purse only, and only for some of it.
 */
class BoardGains(private val lifetime: () -> Long) {
    private class Count(var now: Double) {
        var change = 0.0
        var time = 0L
    }

    private val all = HashMap<String, Count>()

    /** One line of the sidebar, without colors. The first number of a kind says nothing yet. */
    fun read(line: String, now: Long) {
        val (name, number) = LINE.find(line)?.destructured ?: return
        val value = readNumber(number) ?: return
        val count = all.getOrPut(if (name == PIGGY) PURSE else name) { Count(value) }
        if (value == count.now) return
        if (now - count.time > lifetime()) count.change = 0.0
        count.change += value - count.now
        count.now = value
        count.time = now
    }

    /** Such as `§a+5`, by the name on the sidebar. */
    fun shown(now: Long): Map<String, String> = all
        .filterValues { it.change != 0.0 && now - it.time <= lifetime() }
        .mapValues { (_, count) -> (if (count.change > 0) "§a+" else "§c-") + short(abs(count.change)) }

    /** Another profile or island may show other numbers. */
    fun clear() = all.clear()

    companion object {
        const val PURSE = "Purse"
        private const val PIGGY = "Piggy"
        private val LINE = Regex("""^(Purse|Piggy|Bits|Motes): ([\d,.]+)""")
    }
}
