package dev.omega24.geode

import dev.omega24.geode.core.Dates
import dev.omega24.geode.engine.Clock
import java.io.File
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Saved timers and logs hold real dates in the game of a player; only a test may move them. */
class DatesTest {
    @Test
    fun `the date is that of the PC`() {
        val before = System.currentTimeMillis()
        val now = Dates.now()
        assertTrue(now in before..System.currentTimeMillis())
        assertEquals(LocalDateTime.now().toLocalDate(), Dates.local().toLocalDate())
    }

    @Test
    fun `a test clock moves it`() {
        val real = Clock.date
        try {
            Clock.date = { 1_000 }
            assertEquals(1_000, Dates.now())
        } finally {
            Clock.date = real
        }
    }

    @Test
    fun `nothing in the game of a player moves a clock`() {
        val sets = Regex("""Clock\.date\s*=|setTimeSource""")
        val all =
            listOf("src/client", "modules").flatMap { File(it).walk() }.filter { it.extension in listOf("kt", "java") }
        assertTrue(all.size > 100)
        assertEquals(emptyList(), all.filter { sets.containsMatchIn(it.readText()) })
    }
}
