package dev.omega24.geode.module.rates

import dev.omega24.geode.core.grouped
import dev.omega24.geode.game.ProfileFile

/** How many of each mob you killed on this profile, kept over restarts. */
class Slain {
    private val file = ProfileFile("kills.json")
    private val new = HashMap<String, Int>()

    fun add(name: String) {
        new.merge(name, 1, Int::plus)
    }

    fun save() {
        if (new.isEmpty()) return
        file.change { for ((name, count) in new) addProperty(name, (get(name)?.asInt ?: 0) + count) }
        new.clear()
    }

    fun list(part: String): String {
        save()
        val all = file.json
            .entrySet()
            .map { it.key to it.value.asInt }
            .filter { it.first.contains(part, ignoreCase = true) }
        if (all.isEmpty()) return "§7None yet"
        return all
            .sortedByDescending { it.second }
            .take(MOST)
            .joinToString("\n") { (name, count) -> "§f$name §7${grouped(count)}" }
    }

    private companion object {
        const val MOST = 12
    }
}
