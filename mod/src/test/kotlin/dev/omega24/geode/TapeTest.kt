package dev.omega24.geode

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.module.recorder.Tape
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What is on the disk now is what is left when the game is killed now. */
class TapeTest {
    @TempDir
    lateinit var folder: Path

    private fun Tape.onDisk(): List<JsonObject> {
        val text = file.readText()
        assertTrue(text.isEmpty() || text.endsWith("\n"), "the last line is cut: ${text.takeLast(80)}")
        return text.lines().filter(String::isNotEmpty).map { JsonParser.parseString(it).asJsonObject }
    }

    private fun Tape.say(text: String) = write("chat") { addProperty("plain", text) }

    @Test
    fun `a killed game leaves whole lines, at most 5 seconds old`() {
        val tape = Tape(folder, "killed")
        // More than the 8 KB after which a buffer empties itself in the middle of a line.
        repeat(300) { tape.say("line $it of the server, long enough to fill it more than once") }
        val end = System.nanoTime() + 5_000_000_000
        while (tape.onDisk().size < 300 && System.nanoTime() < end) Thread.sleep(50)
        assertEquals(300, tape.onDisk().size)
        tape.close()
    }

    @Test
    fun `each minute says how many there were of what is new, and the end says all`() {
        val tape = Tape(folder, "counts")
        repeat(3) { tape.wants("chat", "a chest", 1) }
        tape.wants("sound", "bell", 1)
        tape.counts()
        tape.wants("chat", "a chest", 1)
        tape.counts()
        tape.counts()
        tape.close()
        val counts = tape.onDisk().map { line ->
            line.entrySet().filter { it.key != "t" && it.key != "kind" }.associate { it.key to it.value.asInt }
        }
        val all = mapOf("chat a chest" to 4, "sound bell" to 1)
        assertEquals(listOf(mapOf("chat a chest" to 3, "sound bell" to 1), mapOf("chat a chest" to 4), all), counts)
    }

    @Test
    fun `a note lifts the limits, but not for the same thing again and not for people`() {
        val tape = Tape(folder, "note")

        fun wants(limit: Int) = tape.wants("packet", "a", limit)
        repeat(3) { wants(3) }
        assertFalse(wants(3))
        tape.liftLimits()
        assertTrue(wants(3))
        assertFalse(wants(1), "the same gem again tells nothing")
        assertFalse(wants(0), "what people say is only counted")
        tape.close()
    }
}
