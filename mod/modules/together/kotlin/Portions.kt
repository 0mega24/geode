package dev.omega24.geode.module.together

import dev.omega24.geode.data.Amount

/** What a gain is worth for a goal: 160 Mithril are one Enchanted Mithril. What is less than one waits for the next. */
class Portions(private val raw: (String) -> Amount) {
    private val rest = HashMap<String, Long>()

    /** For each of the [wanted] items that [item] goes into, how many more there are. */
    fun of(item: String, amount: Long, wanted: Set<String>): Map<String, Long> {
        val own = raw(item)
        return wanted
            .associateWith(raw)
            .filterValues { it.id == own.id }
            .mapValues { (id, one) ->
                val all = (rest[id] ?: 0) + amount * own.count
                rest[id] = all % one.count
                all / one.count
            }.filterValues { it > 0 }
    }
}
