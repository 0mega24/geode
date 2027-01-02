package dev.omega24.geode

import dev.omega24.geode.core.SettingPlaces
import dev.omega24.geode.hud.Style
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.readText
import kotlin.io.path.walk
import kotlin.test.Test
import kotlin.test.assertEquals

/** Short names in plain words, for all that a player reads. The choices are in the game test SettingPlacesTest. */
class PlainWordsTest {
    @Test
    fun `a name has at most five words`() {
        val names = SettingPlaces.all.map { it.name } + SettingPlaces.topics.flatMap { it.groups }.map { it.title } +
            Style.ALL.map { it.title }
        assertEquals(emptyList(), names.filter { it.split(' ').size > MOST && it !in LONG }.distinct())
    }

    @Test
    fun `what the game has itself is called vanilla, and no name is a riddle`() {
        val names = checkNotNull(javaClass.getResource("/geode-settings/places.txt")).readText().lines()
        val code = listOf("modules", "src/client/kotlin")
            .flatMap { Path.of(it).walk() }
            .filter { it.extension == "kt" && "build" !in it.map(Path::toString) }
            // The old words stand there, for what a player has stored.
            .filter { it.fileName.toString() != "RenamedValues.kt" }
            .flatMap { file -> TEXT.findAll(file.readText()).map { it.value } }
        assertEquals(emptyList(), (names + code).filter { text -> BANNED.any { it in text.lowercase() } })
    }

    private companion object {
        const val MOST = 5

        /** A name that needs more words, and why. */
        val LONG = mapOf(
            "Heart of the Mountain and Forest" to "names of the game",
            "Cult of the Fallen Star alert" to "name of the game",
        )
        val BANNED = listOf(
            "as sent",
            "as everywhere",
            "as in the game",
            "as the game has it",
            "as hypixel sends",
            "as it comes",
            "as usual",
            "in our style",
        )
        val TEXT = Regex(""""(?:[^"\\\n]|\\.)*"""")
    }
}
