package dev.omega24.geode

import dev.omega24.geode.game.Due
import dev.omega24.geode.game.Times
import dev.omega24.geode.module.timers.Buffs
import dev.omega24.geode.module.timers.Daily
import dev.omega24.geode.module.timers.Event
import dev.omega24.geode.module.timers.Forge
import dev.omega24.geode.module.timers.Minion
import org.junit.jupiter.api.TestFactory
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

/** A reminder at the wrong time is worse than none. */
class DuesTest {
    /** Recorded at 23:58:18 EST: Early Summer 25th, 3:50am. */
    private val now = Instant.parse("2026-12-27T04:58:18Z").toEpochMilli()

    private fun time(ms: Long) = Instant.ofEpochMilli(ms).toString().substring(0, 16)

    @TestFactory
    fun `events start when the calendar says so`() = table(
        Event.AUCTION gives "2026-12-27T05:55",
        Event.JACOB gives "2026-12-27T05:15",
        // The 28th, three days of 20 minutes later.
        Event.CULT gives "2026-12-27T05:55",
    ) { time(it.next(now)) }

    @TestFactory
    fun `after each event comes another one`() =
        each(Event.entries) { event -> "never again".takeIf { event.next(event.next(now)) <= event.next(now) } }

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
    fun `a daily quest is told once when it is open again`() {
        val hour = 3_600_000L
        val lines = listOf(" Fetchur: §aAvailable", " Commission Bonus: §e21h")
        val done = Daily.read(lines, 0) { null }
        assertEquals(listOf("Fetchur"), done.open)
        val due = done.waiting.single()
        assertEquals(22 * hour, due.at)

        fun later(known: Due) = Daily.read(listOf(" Commission Bonus: §aAvailable"), 21 * hour) { known }.waiting
        assertEquals(21 * hour, later(due).single().at)
        assertEquals(emptyList(), later(due.copy(isTold = true)))
    }

    /** Recorded: a cow minion, emptied, and two and a half hours later with ten stacks in its 15 slots. */
    @Test
    fun `two looks tell when a minion is full`() {
        fun cow(at: Long, stacks: Double, isFull: Boolean = false, isCompact: Boolean = false) =
            Minion("COW_GENERATOR_10", "Cow Minion X", 13.6, 15, stacks, stacks, isFull, isCompact, false, at)
        val emptied = cow(0, 0.0)
        val second = cow(9_052_000, 648 / 64.0).after(emptied)
        assertEquals("3h 21m", Times.write(second.fullAt(0.9)!!))
        // Taking all out right after it keeps the rate.
        val again = cow(9_060_000, 0.0).after(second)
        assertEquals("3h 21m", Times.write(again.fullAt(0.9)!! - again.at))
        // One that was full for days does not look slow.
        assertEquals(second.rate, cow(900_000_000, 15.0, isFull = true).after(again).rate)
        assertEquals("COW_GENERATOR_11", second.next)
        assertEquals(null, second.copy(isSold = true).fullAt(0.9))
    }

    @Test
    fun `buffs below the tab list`() {
        val hour = 3_600_000L
        // Recorded; the cookie as SkyHanni knows it.
        val potion = "\nActive Effects\nYou have a §cGod Potion §7active! §d14 hours\nUse \"/effects\"\n\nCookie Buff\n"
        val first = Buffs.read(potion + "Not active! Obtain booster cookies", 0) { null }
        assertEquals(listOf("potion" to 15 * hour), first.map { it.id to it.at })
        // Half an hour later it says the same, so the first answer stands.
        val second = Buffs.read(potion + "3 days, 17 hours", hour / 2) { id -> first.find { it.id == id } }
        assertEquals(listOf(15 * hour, hour / 2 + 90 * hour), second.map { it.at })
        assertEquals(emptyList(), Buffs.read("Ranks, Boosters & MORE!", 0) { null })
    }

    @TestFactory
    fun `times as Hypixel writes them`() = table(
        "1d 4h" gives 100_800_000L,
        "2m5s" gives 125_000L,
        "soon" gives null,
        rule = Times::read,
    )

    @TestFactory
    fun `times as we write them`() = table(
        100_800_000L gives "1d 4h",
        59_000L gives "59s",
        3_600_500L gives "1h",
        rule = Times::write,
    )

    @TestFactory
    fun `times that go on in minutes`() = table(
        59_999L gives "0m",
        300_000L gives "5m",
        93_900_000L gives "26h 5m",
        rule = Times::minutes,
    )
}
