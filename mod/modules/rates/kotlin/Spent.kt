package dev.omega24.geode.module.rates

/** Where the time of this session went: each second counts for the area you are in, or for the menu that is open. */
class Spent {
    private val seconds = HashMap<String, Int>()

    fun add(place: String) {
        if (place.isNotEmpty()) seconds.merge(place, 1, Int::plus)
    }

    fun clear() = seconds.clear()

    fun list(): String {
        val all = seconds.values.sum()
        if (all == 0) return "§7Nothing yet"
        return seconds.entries.sortedByDescending { it.value }.take(MOST).joinToString("\n") { (place, count) ->
            "§f$place §7${count / 60}m ${count % 60}s §8${count * 100 / all}%"
        }
    }

    companion object {
        const val MENUS = "Menus"
        private const val MOST = 10
    }
}
