package dev.omega24.geode.module.chat

import dev.omega24.geode.core.Dates
import dev.omega24.geode.data.Values

/**
 * The lines about one treasure chest as one line: a head, an empty line, `REWARDS`, a line for each thing and a
 * divider. Only the head begins one: a skill level up has the same `REWARDS`. The lines that belong to it are after
 * PowderMiningChatFilter of SkyHanni (LGPL-2.1) and recorded chat.
 */
class Loot(private val now: () -> Long = Dates::now) {
    private class Thing(val name: String, val color: Char, var count: Long) {
        /** White is for what each chest has, pink for powder and essence; all above has a colour of its own. */
        val isRare get() = color !in "7fd"
    }

    private val things = LinkedHashMap<String, Thing>()
    private var chests = 0
    private var doubled = 0
    private var isOpen = false
    private var hasThings = false
    private var last = 0L

    /** Whether there is a line of these chests in the chat, and whether that misses something. */
    private var isTold = false
    private var isNew = false

    /** Lines of chests whose divider never came. */
    private val late = ArrayDeque<Compact.Chest>()

    /** Null when the line is not about a chest. With [adds] the line goes on with the chests before. */
    fun read(coded: String, adds: Boolean): Compact.Result? {
        val plain = coded.replace(CODE, "")
        if (FOUND in plain) return Compact.Hide
        val passed = now() - last
        if (passed > SOON) isOpen = false
        // The next one begins, although the one before has no end.
        if (hasThings && HEAD in plain) isOpen = false
        when {
            HEAD in plain -> {
                if (!isOpen) {
                    if (!adds || passed > PAUSE) clear()
                    chests++
                    hasThings = false
                }
                isOpen = true
            }

            // It may come before or after the divider.
            DOUBLED in plain -> {
                if (passed > SOON) return null
                doubled++
                if (!isOpen) return tell()
            }

            !isOpen -> {
                return null
            }

            DIVIDER in plain -> {
                isOpen = false
                return if (isNew) tell() else Compact.Hide
            }

            plain.isBlank() || REWARDS in plain -> {
                return Compact.Hide
            }

            else -> {
                val (name, count) = THING.find(plain)?.destructured ?: run {
                    isOpen = false
                    return null
                }
                val color = COLOR
                    .findAll(coded.substringBefore(name))
                    .lastOrNull()
                    ?.groupValues
                    ?.get(1) ?: "f"
                things.getOrPut(name) { Thing(name, color[0], 0) }.count += count.replace(",", "").toLongOrNull() ?: 1
                hasThings = true
                isNew = true
            }
        }
        last = now()
        return Compact.Hide
    }

    /**
     * The line of a chest that ended without a divider, so that no reward is hidden and never told; null when there is
     * none. Asked again until then. With [isOver] nothing more can come, as in another world.
     */
    fun late(isOver: Boolean = false): Compact.Chest? {
        if (isOver || now() - last > SOON) isOpen = false
        return late.removeFirstOrNull() ?: if (isNew && !isOpen) tell() else null
    }

    private fun tell() = Compact.Chest(line(), isAgain = isTold).also {
        isTold = true
        isNew = false
    }

    private fun clear() {
        if (isNew) late += tell()
        isTold = false
        things.clear()
        chests = 0
        doubled = 0
    }

    private fun line(): String {
        val list = things.values.sortedByDescending { it.isRare }.joinToString("§8, ") {
            val color = if (it.isRare) it.color else '7'
            "§$color" + (if (it.count > 1) "%,d ".format(it.count) else "") +
                it.name.removeSuffix(" Gemstone").replace("Gemstone ", "Gem ")
        }
        val head = if (chests > 1) "§6$chests chests" else "§6Chest"
        val times = if (doubled == 0) {
            ""
        } else if (chests > 1) {
            " §2$doubled doubled"
        } else {
            " §2doubled"
        }
        return "$head§8: $list$times"
    }

    private companion object {
        /** All lines of a chest come at once. */
        const val SOON = 1000L

        /** Without a chest for so long you do something else. */
        const val PAUSE = 5 * 60_000L
        val CODE = Regex("§.")
        val COLOR = Regex("§([0-9a-f])")
        val FOUND by Values.pattern("chat.chest_found")
        val HEAD by Values.pattern("chat.chest_head")
        val REWARDS by Values.pattern("chat.chest_rewards")
        val THING by Values.pattern("chat.chest_thing")
        val DOUBLED by Values.pattern("chat.chest_doubled")
        val DIVIDER = Regex("^▬{20,}$")
    }
}
