package dev.omega24.geode

import dev.omega24.geode.data.Values
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ValuesTest {
    private val folder = Files.createTempDirectory("values")

    @AfterTest
    fun `as it came`() = Values.load(emptyList())

    @Test
    fun `every pattern that comes with Geode finds its own lines`() {
        val files = Path.of("../data/values").listDirectoryEntries("*.json")
        assertTrue(files.isNotEmpty())
        for (file in files) {
            Values.keys(file.nameWithoutExtension, file.readText()).forEach { (key, value) ->
                Values.patternsOf(key, value)
            }
        }
    }

    @Test
    fun `a file changes a pattern at once, and one that does not fit is left out`() {
        val cake by Values.pattern("timers.cake")
        val rank by Values.pattern("chat.rank")
        val old = cake.pattern

        fun change(topic: String, text: String) {
            folder.resolve("$topic.json").writeText(text)
            Values.load(listOf(folder))
        }
        change("timers", """{"cake": "^Cake!"}""")
        assertEquals("^Cake!", cake.pattern)
        // A part that others use changes them too.
        change("words", """{"ranks": "MVP|KING"}""")
        assertTrue(rank.containsMatchIn("[KING] Somebody"))
        assertEquals(emptyMap(), Values.problems.toMap())

        val wrong = listOf("^(Cake)!", "^Cake(", "{words.nothing}").map { "\"$it\"" } +
            """{"match": "^Cake!", "yes": ["Yum!"]}""" + """{"match": "^Cake!", "no": ["Cake!"]}"""
        for (value in wrong) {
            change("timers", """{"cake": $value}""")
            assertEquals(old, cake.pattern, value)
            assertEquals(setOf("timers.cake"), Values.problems.keys.toSet(), value)
        }
        change("timers", "{")
        assertEquals(old, cake.pattern)
    }
}
