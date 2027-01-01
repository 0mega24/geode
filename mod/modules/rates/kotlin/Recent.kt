package dev.omega24.geode.module.rates

/** What you got last. The same thing again within a moment is one line, which adds up. */
class Recent {
    class Drop(val name: String, var count: Double, var time: Long)

    private val drops = ArrayDeque<Drop>()

    /** What a compactor took, a [count] below zero, is no drop. */
    fun add(name: String, count: Double, now: Long) {
        if (count <= 0) return
        val old = drops.firstOrNull { it.name == name && now - it.time < TOGETHER }
        val drop = old?.also(drops::remove) ?: Drop(name, 0.0, now)
        drop.count += count
        drop.time = now
        drops.addFirst(drop)
        if (drops.size > MOST) drops.removeLast()
    }

    /** The newest first, without what [isGone] from the session. */
    fun last(count: Int, isGone: (String) -> Boolean) = drops.filterNot { isGone(it.name) }.take(count)

    fun clear() = drops.clear()

    private companion object {
        const val TOGETHER = 10_000L
        const val MOST = 200
    }
}
