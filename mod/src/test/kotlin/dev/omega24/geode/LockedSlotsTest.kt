package dev.omega24.geode

import com.google.gson.Gson
import dev.omega24.geode.game.LockedSlots
import kotlin.test.Test
import kotlin.test.assertEquals

class LockedSlotsTest {
    /** As the file was while all profiles had the same locks. */
    private val old = """{"items": ["a"], "slots": [3], "pairs": {"12": 4}}"""

    private fun read(text: String) = Gson().fromJson(text, LockedSlots::class.java)

    @Test
    fun `every profile and the Rift start with the locks of before`() {
        val all = read(old)
        val places = listOf("" to false, "Coconut" to false, "Coconut" to true, "Apple" to false)
        for (own in places.map { (profile, isRift) -> all.at(profile, isRift) }) {
            assertEquals(setOf(3), own.slots)
            assertEquals(mapOf(12 to 4), own.pairs)
        }
        assertEquals(setOf("a"), all.items)
    }

    @Test
    fun `a lock counts only where you made it`() {
        val all = read(old)
        all.at("Coconut", false).slots += 7
        assertEquals(setOf(3, 7), all.at("Coconut", false).slots)
        assertEquals(setOf(3), all.at("Coconut", true).slots)
        assertEquals(setOf(3), all.at("Apple", false).slots)
    }

    @Test
    fun `a lock made before any profile is known goes with you`() {
        val all = LockedSlots()
        all.at("", false).slots += 5
        assertEquals(setOf(5), all.at("Coconut", false).slots)
    }

    @Test
    fun `after a restart the locks of the last profile count until its name is known`() {
        val before = read(old).apply { at("Coconut", false).slots += 7 }
        val all = read(Gson().toJson(before))
        assertEquals(setOf(3, 7), all.at("", false).slots)
        assertEquals(setOf(3, 7), all.at("Coconut", false).slots)
    }
}
