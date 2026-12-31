package dev.omega24.geode.module.powder

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Tally
import dev.omega24.geode.hud.Thing

/**
 * The treasure chests that you opened and what was in them, after PowderTracker of SkyHanni (LGPL-2.1) and
 * PowderMiningTracker of Skyblocker (LGPL-3.0).
 */
class Chests {
    private val opened = Tally()
    private val things = LinkedHashMap<String, Thing>()
    private var isOpen = false

    val count get() = opened.total(CHEST)
    val perHour get() = opened.perHour(count)

    /** The rarest first. */
    val loot get() = things.values.sortedWith(Thing.ORDER)

    /** Whether [plain] was about a chest; [coded] is the same line with its colours. */
    fun read(plain: String, coded: String, now: Long): Boolean {
        if (HEAD in plain) {
            isOpen = true
            opened.add(CHEST, 1.0, now)
            return true
        }
        if (!isOpen) return false
        if (DIVIDER in plain) isOpen = false
        // The powder itself is counted where it arrives: there it has all your bonuses.
        val thing = coded.takeIf { THING in plain && POWDER !in plain }?.let(Thing::read) ?: return false
        things[thing.key] = things[thing.key]?.plus(thing) ?: thing
        return true
    }

    fun isIdle(now: Long) = opened.isIdle(now)

    fun clear() {
        opened.clear()
        things.clear()
        isOpen = false
    }

    private companion object {
        const val CHEST = "chest"
        const val POWDER = "Gemstone Powder"
        val HEAD by HypixelValues.pattern("chat.chest_head")
        val THING by HypixelValues.pattern("chat.chest_thing")
        val DIVIDER = Regex("^▬{20,}$")
    }
}
