package dev.omega24.geode.core

/** Time that one module used. [Perf] turns it into averages for each frame and tick. */
class Meter {
    private val current = LongArray(Cost.entries.size)
    private val last = LongArray(Cost.entries.size)

    fun add(cost: Cost, nanos: Long) {
        current[cost.ordinal] += nanos
    }

    /** Nanoseconds in the last full window. */
    fun last(cost: Cost) = last[cost.ordinal]

    internal fun roll() {
        current.copyInto(last)
        current.fill(0)
    }
}

object Perf {
    private const val WINDOW_NANOS = 5_000_000_000
    private var windowStart = System.nanoTime()
    private val counts = LongArray(Cost.entries.size)
    private val lastCounts = LongArray(Cost.entries.size)

    /** Called once for each frame and each tick. */
    fun count(cost: Cost) {
        counts[cost.ordinal]++
        val now = System.nanoTime()
        if (now - windowStart < WINDOW_NANOS) return
        windowStart = now
        counts.copyInto(lastCounts)
        counts.fill(0)
        Modules.scopes().forEach { it.meter.roll() }
    }

    fun millis(scope: Scope, cost: Cost) = scope.meter.last(cost) / 1e6 / lastCounts[cost.ordinal].coerceAtLeast(1)

    fun report(): String =
        Modules
            .scopes()
            .sortedByDescending { it.meter.last(Cost.FRAME) + it.meter.last(Cost.TICK) }
            .joinToString("\n") {
                "%-12s frame %.4f ms  tick %.4f ms".format(it.name, millis(it, Cost.FRAME), millis(it, Cost.TICK))
            }
}
