package dev.omega24.geode

import dev.omega24.geode.game.Due
import dev.omega24.geode.game.Times
import dev.omega24.geode.module.party.Coordinates
import dev.omega24.geode.module.timers.Event
import dev.omega24.geode.module.timers.Forge
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** A reminder at the wrong time is worse than none. */
class DuesTest {
    private fun at(time: String) = Instant.parse(time).toEpochMilli()

    @Test
    fun `events start when the calendar says so`() {
        // Recorded at 23:58:18 EST: Early Summer 25th, 3:50am.
        val now = at("2026-12-27T04:58:18Z")
        assertEquals("Dec 27 05:55", stamp(Event.AUCTION.next(now)))
        assertEquals("Dec 27 05:15", stamp(Event.JACOB.next(now)))
        // The 28th, three days of 20 minutes later.
        assertEquals("Dec 27 05:55", stamp(Event.CULT.next(now)))
        for (event in Event.entries) check(event.next(event.next(now)) > event.next(now)) { event }
    }

    private fun stamp(ms: Long) = Instant.ofEpochMilli(ms).toString().let {
        "Dec ${it.substring(8, 10)} ${it.substring(11, 16)}"
    }

    @Test
    fun `each look at a forge makes its time closer`() {
        val hour = 3_600_000L
        var known: Due? = null

        fun look(now: Long, left: String): Due {
            known = Forge.read(listOf(" 1) §9Refined Mithril§7: §e$left"), now) { known }.single()
            return known!!
        }
        assertEquals(4 * hour, look(0, "3h").at)
        // Now it is known to the minute: less than 3 hours are left.
        assertEquals(hour / 2 + 3 * hour, look(hour / 2, "2h").at)
        assertEquals(hour / 2 + 3 * hour, look(hour, "2h").at)
        assertEquals(2 * hour, look(2 * hour, "Ready!").at)
        assertEquals(false, known!!.isTold)
        // One that was ready before we ever looked.
        known = null
        assertEquals(true, look(0, "Ready!").isTold)
        assertEquals(emptyList(), Forge.read(listOf(" 1) EMPTY"), 0) { null })
    }

    @Test
    fun `times as Hypixel writes them`() {
        assertEquals(100_800_000, Times.read("1d 4h"))
        assertEquals(125_000, Times.read("2m5s"))
        assertNull(Times.read("soon"))
        assertEquals("1d 4h", Times.write(100_800_000))
        assertEquals("59s", Times.write(59_000))
        assertEquals("1h", Times.write(3_600_500))
    }

    @Test
    fun `a ping keeps its word`() {
        assertEquals("look here", Coordinates.note("x: 1, y: 70, z: -3 look here"))
        assertEquals("Mines of Divan", Coordinates.note("x: 1, y: 70, z: -3 | Mines of Divan"))
        assertNull(Coordinates.note("x: 1, y: 70, z: -3"))
    }
}
