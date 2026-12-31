package dev.omega24.geode.module.sounds

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting

/**
 * Reads `entity.phantom, block.anvil.land in The Park 30%`: without a number a sound is silent, and without an island it
 * counts everywhere. A name also stands for its parts.
 */
class Loudness(text: String) {
    private class Rule(val name: String, val island: String, val volume: Float)

    private val rules = text.split(',').mapNotNull { LINE.matchEntire(it.trim()) }.map { rule ->
        val (name, island, percent) = rule.destructured
        Rule(name, island, (percent.toIntOrNull() ?: 0).coerceAtMost(200) / 100f)
    }

    /** One for this [island] comes before all others. Then the longest name that fits wins: a part can stay loud. */
    fun of(name: String, island: String) = rules
        .filter { it.island.isEmpty() || it.island.equals(island, ignoreCase = true) }
        .filter { name == it.name || name.startsWith("${it.name}.") }
        .maxWithOrNull(compareBy({ it.island.length }, { it.name.length }))
        ?.volume
        ?: 1f

    companion object {
        private val NAME = Regex("[a-z_0-9.:]+(?: in [A-Z][\\w' ]+)?")
        val ROWS = ListSetting("Add a sound", Kind.Number(0..200, 10, "%"), "0%", fits = NAME::matches)
        private val LINE = Regex("""(?:minecraft:)?([a-z_0-9.]+)(?: in ([A-Z][\w' ]*?))?(?:\s+(\d+)%?)?""")
    }
}
