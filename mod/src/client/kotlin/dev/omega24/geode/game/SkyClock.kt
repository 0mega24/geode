package dev.omega24.geode.game

import dev.omega24.geode.core.Dates
import java.util.Locale

/**
 * The time of SkyBlock to the minute. Hypixel writes only each tenth one; the rest follows from the date, as
 * SkyblockAPI does it (MIT, SkyBlockInstant).
 */
object SkyClock {
    private const val START = 1_559_829_300_000L
    private const val DAY = 1_200_000L
    private const val MINUTES = 24 * 60

    /** As much as the two may differ, since the sidebar comes late. */
    private const val LATE = 18
    private val TIME = Regex("""^(\d{1,2}):(\d\d)(am|pm)$""")

    /** Minutes since midnight. It costs nothing, so it may be asked in each frame. */
    fun minute(now: Long = Dates.now()) = (Math.floorMod(now - START, DAY) * MINUTES / DAY).toInt()

    /** [shown] is what Hypixel writes, such as `10:50am`. When that is far from [minute] it stays. */
    fun exact(shown: String, minute: Int = minute()): String {
        val (hour, tens, half) = TIME.find(shown)?.destructured ?: return shown
        val said = (hour.toInt() % 12 + if (half == "pm") 12 else 0) * 60 + tens.toInt()
        if (Math.floorMod(minute - said, MINUTES) >= LATE) return shown
        val now = if (minute < MINUTES / 2) "am" else "pm"
        return "%d:%02d%s".format(Locale.ROOT, (minute / 60 + 11) % 12 + 1, minute % 60, now)
    }
}
