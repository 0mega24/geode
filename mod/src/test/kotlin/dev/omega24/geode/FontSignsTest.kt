package dev.omega24.geode

import com.google.gson.JsonParser
import org.junit.jupiter.api.TestFactory

/** What the letters of Hypixel's own pack do not hold: those signs come from our font and that of the game. */
class FontSignsTest {
    /** As they stand before a stat in recorded chat, menus and lore, now or before the pack of Hypixel. */
    @TestFactory
    fun `the sign of a stat is as high as a letter`() = each(
        listOf("☯" to "Wisdom", "⸙" to "Foraging Wisdom", "✯" to "Magic Find", "❤" to "Health", "✎" to "Intelligence") +
            listOf("४" to "Damage", "⎋" to "Foraging Fortune", "ꕮ" to "Sweep", "❣" to "Charm Chance"),
    ) { (sign, _) ->
        val height = HEIGHTS[sign.single()]
        "it is ${height ?: "one of the large letters"}".takeIf { height == null || height > LETTER }
    }

    private companion object {
        const val LETTER = 8

        /** The first font that has a letter draws it, and ours lies over that of the game. */
        val HEIGHTS = buildMap {
            for (file in listOf("default", "include/default")) {
                val fonts = FontSignsTest::class.java.classLoader.getResources("assets/minecraft/font/$file.json")
                for (font in fonts) {
                    val providers =
                        font.openStream().reader().use { JsonParser.parseReader(it).asJsonObject["providers"] }
                    for (provider in providers.asJsonArray.map { it.asJsonObject }.filter { it.has("chars") }) {
                        val height = provider["height"]?.asInt ?: LETTER
                        for (letter in provider["chars"].asJsonArray.flatMap { it.asString.toList() }) {
                            putIfAbsent(letter, height)
                        }
                    }
                }
            }
        }
    }
}
