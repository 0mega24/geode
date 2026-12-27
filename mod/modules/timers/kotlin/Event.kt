package dev.omega24.geode.module.timers

import dev.omega24.geode.game.Weight

/**
 * What comes back in the SkyBlock calendar. A day there has 20 minutes, a month 31 days, a year 12 months, and all
 * of it runs since [START] (SkyHanni, LGPL-2.1), so the next time needs no server.
 * [days] counts from 0 within [every] days.
 */
enum class Event(
    val key: String,
    val title: String,
    private val every: Int,
    private val days: List<Int>,
    val command: String? = null,
    val weight: Weight = Weight.SMALL,
) {
    CULT("cult", "Cult of the Fallen Star", MONTH, listOf(6, 13, 20, 27), "/warp dwarves"),
    ZOO("zoo", "Traveling Zoo", YEAR, listOf(3 * MONTH, 9 * MONTH), "/warp hub"),
    SPOOKY("spooky", "Spooky Festival", YEAR, listOf(7 * MONTH + 28), "/warp hub"),
    WORKSHOP("workshop", "Jerry's Workshop opens", YEAR, listOf(11 * MONTH), "/warp jerry"),
    JERRY("jerry", "Season of Jerry", YEAR, listOf(11 * MONTH + 23), "/warp jerry"),
    NEW_YEAR("newYear", "New Year Celebration", YEAR, listOf(11 * MONTH + 28), "/warp hub"),
    AUCTION("darkAuction", "Dark Auction", 3, listOf(0), "/warp da", Weight.OFF),
    JACOB("jacob", "Jacob's Farming Contest", 3, listOf(1), "/warp garden", Weight.OFF),
    ;

    /** The first start after [now]. */
    fun next(now: Long): Long {
        val cycle = every * DAY
        val begin = now - Math.floorMod(now - START, cycle)
        return (days + (days.first() + every)).map { begin + it * DAY }.first { it > now }
    }

    companion object {
        const val START = 1_559_829_300_000L
        const val DAY = 1_200_000L
    }
}

private const val MONTH = 31
private const val YEAR = 12 * MONTH
