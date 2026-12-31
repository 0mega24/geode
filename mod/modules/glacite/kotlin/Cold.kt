package dev.omega24.geode.module.glacite

import dev.omega24.geode.data.HypixelValues

/**
 * How cold you are, from 0 to 100, as the sidebar says it. After MiningApi of SkyHanni (LGPL-2.1): at a campfire the
 * chat is first, and the sidebar comes once more with the old cold.
 */
class Cold(private val now: () -> Long) {
    var degrees = 0
        private set
    private var warmedAt = Long.MIN_VALUE
    private var isTold = false

    /** The lines of the sidebar without colours. True once, when you get as cold as [limit]. */
    fun read(sidebar: List<String>, limit: Int): Boolean {
        val line = sidebar.firstNotNullOfOrNull { LINE.now.find(it) }
        if (line == null) {
            degrees = 0
            return false
        }
        if (warmedAt != Long.MIN_VALUE && now() - warmedAt < OLD_LINE) return false
        degrees = line.groupValues[1].toInt()
        val isNews = degrees >= limit && !isTold
        isTold = degrees >= limit
        return isNews
    }

    fun hear(chat: String) {
        if (WARM.now.containsMatchIn(chat)) warm()
    }

    fun warm() {
        clear()
        warmedAt = now()
        isTold = false
    }

    /** In a new world, until its sidebar is there. You can come in cold. */
    fun clear() {
        degrees = 0
    }

    private companion object {
        val LINE = HypixelValues.pattern("sidebar.cold")
        val WARM = HypixelValues.pattern("mining.warm")
        const val OLD_LINE = 1000L
    }
}
