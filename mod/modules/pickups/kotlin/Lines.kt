package dev.omega24.geode.module.pickups

import dev.omega24.geode.core.readNumber
import dev.omega24.geode.game.Gain
import net.minecraft.world.item.ItemStack
import kotlin.math.abs
import kotlin.math.roundToInt

/** One line per item, which adds up while it stays. Of more than [most] only the newest show. */
class Lines(private val most: () -> Int, private val lifetime: () -> Long) {
    /** The last of it [isSacked] when it went to a sack and not into the inventory. */
    class Line(val name: String, var count: Int, var time: Long, var isSacked: Boolean = false) {
        /** The item itself, where it was in the inventory. */
        var stack: ItemStack? = null
    }

    private val all = mutableListOf<Line>()

    /** In the order in which they came. */
    var shown = emptyList<Line>()
        private set

    /** Another one each time that something of [shown] is not as before. */
    var version = 0
        private set

    /** How many lines there is no room for. */
    val more get() = all.size - shown.size

    fun add(gain: Gain, now: Long) {
        // What a compactor took is no loss, but it is no gain any more either.
        val isGain = gain.count > 0 || gain.isTurned
        val old = all.firstOrNull { it.name == gain.name && (it.count > 0) == isGain }
        if (old == null && gain.isTurned) return
        val line = old ?: Line(gain.name, 0, 0).also { all += it }
        line.count += gain.count
        gain.stack?.let { line.stack = it }
        line.isSacked = gain.source == Gain.ChangeSource.SACKS
        if (gain.isTurned && line.count <= 0) {
            all -= line
        } else {
            // All of one message is equally new.
            line.time = all.maxOf { it.time }.takeIf { now - it < TOGETHER } ?: now
        }
        choose()
    }

    fun expire(now: Long) {
        val isLess = all.removeIf { now - it.time > lifetime() }
        if (isLess || shown.size != minOf(all.size, most())) choose()
    }

    /** They are drawn in another way now. */
    fun redo() {
        version++
    }

    private fun choose() {
        val best = all.sortedWith(compareByDescending<Line> { it.time }.thenByDescending { abs(it.count) }).take(most())
        shown = all.filter { it in best }
        version++
    }

    private companion object {
        const val TOGETHER = 50L
    }
}

/** The coins that came or went, from what the sidebar says that you have, as ItemPickupLog of SkyHanni (LGPL-2.1). */
class Purse {
    private var last: Double? = null

    /** Null for the first number, which says nothing yet, and while it stays the same. */
    fun read(shown: String): Gain? {
        val now = readNumber(shown) ?: return null
        val change = (now - (last ?: now)).roundToInt()
        if (last == null || change != 0) last = now
        return if (change == 0) null else Gain(COINS, change, Gain.ChangeSource.INVENTORY)
    }

    /** Another profile or island may show another number. */
    fun forget() {
        last = null
    }

    companion object {
        const val COINS = "§6Coins"
    }
}
