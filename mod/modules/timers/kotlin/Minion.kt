package dev.omega24.geode.module.timers

import dev.omega24.geode.core.readCount
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.FilledMenu
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.game.roman
import dev.omega24.geode.game.skyId

/**
 * A minion as its menu showed it [at] that time. How much it makes differs by kind, and `Resources Generated` counts
 * more than what lands in it, so [rate] comes from two looks at its storage.
 */
data class Minion(
    /** Such as `COW_GENERATOR_10`. */
    val id: String,
    val name: String,
    /** Seconds between two actions; it works at every second one. */
    val action: Double,
    /** Slots that it has, and how many stacks are in them. */
    val slots: Int,
    val stacks: Double,
    /** The same stacks before a compactor made them small. */
    val made: Double,
    val isFull: Boolean,
    val isCompact: Boolean,
    /** A hopper sells what does not fit. */
    val isSold: Boolean,
    val at: Long,
    /** Stacks made by one action. */
    val rate: Double = GUESS,
) {
    /** With what the look before this one, [old], tells about the time between them. */
    fun after(old: Minion?): Minion {
        if (old == null) return this
        val actions = (at - old.at) / 1000.0 / old.action
        val seen = (made - old.made) / actions
        return when {
            // Too short, so it is you who takes things out. Fewer than before: somebody else did.
            actions < ENOUGH || seen <= 0 -> copy(rate = old.rate)

            // It may have been full for long.
            isFull -> copy(rate = maxOf(old.rate, seen))

            else -> copy(rate = seen)
        }
    }

    /** When this [part] of it is full; null if it sells the rest. */
    fun fullAt(part: Double): Long? {
        if (isSold) return null
        val left = (slots * part - stacks).coerceAtLeast(0.0) * if (isCompact) COMPACT else 1.0
        return at + (left / rate * action * 1000).toLong()
    }

    /** The next tier, such as `COW_GENERATOR_11`. */
    val next get() = id.substringBeforeLast('_') + "_" + (id.substringAfterLast('_').toInt() + 1)

    companion object {
        /** One item: some make half of it, those with two kinds of loot as much. */
        private const val GUESS = 1.0 / 64
        private const val ENOUGH = 20
        private const val COMPACT = 160.0
        private val ID = Regex("""[A-Z_]+_GENERATOR_\d+""")
        private val ACTION by HypixelValues.pattern("minions.action_time")
        private val STORAGE by HypixelValues.pattern("minions.storage")
        private const val ITSELF = 4
        private const val HOPPER = 28
        private val UPGRADES = listOf(37, 46)
        private val INSIDE = listOf(21..25, 30..34, 39..43).flatten()

        fun read(menu: FilledMenu, now: Long): Minion? {
            val itself = menu.slots.getOrNull(ITSELF)?.takeIf { ID.matches(it.skyId) } ?: return null
            if (menu.title != itself.plainName || roman(menu.title.substringAfterLast(' ')) == null) return null

            fun find(line: Regex) = itself.lore
                .firstNotNullOfOrNull { line.find(it) }
                ?.groupValues
                ?.get(1)
            val inside = INSIDE.map(menu.slots::get).filter { it.skyId.isNotEmpty() }
            val stacks = inside.map { it.count.toDouble() / it.maxStackSize to it.skyId.startsWith("ENCHANTED_") }
            val slots = (find(STORAGE)?.let(::readCount) ?: return null).toInt() / 64
            return Minion(
                id = itself.skyId,
                name = menu.title,
                action = (find(ACTION) ?: return null).toDouble(),
                slots = slots,
                stacks = stacks.sumOf { it.first },
                made = stacks.sumOf { (size, isSmall) -> if (isSmall) size * COMPACT else size },
                isFull = inside.size >= slots,
                isCompact = UPGRADES.any { "Compactor" in menu.slots[it].plainName },
                isSold = "Hopper" in menu.slots[HOPPER].plainName,
                at = now,
            )
        }
    }
}
