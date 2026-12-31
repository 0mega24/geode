package dev.omega24.geode.module.sounds

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting

/** Reads `entity.phantom, block.anvil.land 30%`: without a number a sound is silent. A name also stands for its parts. */
class Loudness(text: String) {
    private val rules = text.split(',').mapNotNull { LINE.matchEntire(it.trim()) }.map { rule ->
        val (name, percent) = rule.destructured
        name to (percent.toIntOrNull() ?: 0).coerceAtMost(200) / 100f
    }

    /** The longest name that fits wins, so one part can stay loud while the rest is silent. */
    fun of(name: String) = rules
        .filter { (rule) -> name == rule || name.startsWith("$rule.") }
        .maxByOrNull { (rule) -> rule.length }
        ?.second
        ?: 1f

    companion object {
        private val NAME = Regex("[a-z_0-9.:]+")
        val ROWS = ListSetting("Add a sound", Kind.Number(0..200, 10, "%"), "0%", fits = NAME::matches)
        private val LINE = Regex("""(?:minecraft:)?([a-z_0-9.]+)(?:\s+(\d+)%?)?""")
    }
}
