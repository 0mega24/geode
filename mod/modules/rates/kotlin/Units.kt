package dev.omega24.geode.module.rates

import dev.omega24.geode.data.Catalog
import dev.omega24.geode.data.NpcPrices
import dev.omega24.geode.game.Tally

/** What you got, counted as the thing itself, as its enchanted form, or in coins. */
class Units(private val catalog: Catalog?) {
    /** Names with their totals, the largest first. What has no other form stays as it is. */
    fun read(items: Tally, unit: String): List<Pair<String, Double>> {
        val names = items.names()
        if (unit == "received") return names.map { it to items.total(it) }
        if (unit == "coins") {
            return names
                .map { it to items.total(it) * NpcPrices.of(it) }
                .filter { it.second > 0 }
                .sortedByDescending { it.second }
        }
        val sums = LinkedHashMap<String, Double>()
        for (name in names) {
            val (form, count) = form(name, items.total(name), unit)
            sums.merge(form, count, Double::plus)
        }
        return sums.entries.map { it.key to it.value }.sortedByDescending { it.second }
    }

    /** `Enchanted Diamond`, 2 is `Diamond`, 320. */
    fun raw(name: String, count: Double) = form(name, count, "raw")

    private fun form(name: String, count: Double, unit: String): Pair<String, Double> {
        val id = catalog?.idOf(name) ?: return name to count
        val raw = catalog.raw(id)
        val total = count * raw.count
        val pressed = if (unit == "enchanted") catalog.pressed(raw.id) else null
        val wanted = pressed?.id ?: raw.id
        if (wanted == id) return name to count
        return (catalog.items[wanted]?.name ?: return name to count) to total / (pressed?.count ?: 1)
    }
}
