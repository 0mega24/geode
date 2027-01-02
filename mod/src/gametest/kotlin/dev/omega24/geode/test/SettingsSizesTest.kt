package dev.omega24.geode.test

import com.google.gson.JsonParser
import dev.omega24.geode.core.SettingPlaces
import dev.omega24.geode.core.configDir
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.io.path.Path
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.math.abs

/** The settings in windows of three sizes: each page stands in the same place, and its texts fit. */
class SettingsSizesTest : SettingsPages() {
    override fun uses(world: TestSingleplayerContext) {
        steady()
        pictures()
    }

    /** The lines right below another one that have no word of their own, such as "All fish" below "Fish". */
    private fun echoes(): List<String> {
        fun words(line: Thing) = line.words.split(' ', ',').map(String::lowercase) - setOf("all", "")
        val lines = Fits.measure(context).things.filter { it.words.isNotBlank() }
        return lines
            .filter { line ->
                lines.any { above ->
                    abs(line.at.left - above.at.left) < above.at.height && line.at.top > above.at.top &&
                        line.at.top < above.at.bottom + above.at.height / 2 && words(above).containsAll(words(line))
                }
            }.map { it.words }
    }

    /** Home, each topic, the search and the changed ones stand in one place, and no second line says the first again. */
    private fun steady() {
        // The group that is open is in none of the topics that are read.
        val away = SettingPlaces.topics.last().title
        open(SettingPlaces.all.last { it.topic == away }.key)
        for ((size, width, scale) in SIZES) {
            context.window(width, width * 9 / 16, scale)
            val places = mutableMapOf<String, ScreenRectangle>()
            val heads = mutableMapOf<String, List<Pair<Double, Double>>>()

            fun note(page: String) {
                context.settle()
                places[page] = context.on { (it.gui.screen() as SettingsScreen).place }
                if (page != "home") heads[page] = listOf("Home", "Changed").map { Fits.find(context, it) }
            }
            open(null)
            note("home")
            click("Changed")
            note("changed")
            open(null)
            context.input.typeChars("health bar")
            context.settle()
            context.takeScreenshot("settings-steady-search-$size")
            note("search")
            // All of them once: what fits says the window, not the topic.
            for (topic in if (size == SIZES[0].first) SettingPlaces.topics else SettingPlaces.topics.take(2)) {
                open(null)
                click(topic.title)
                note(topic.title)
                val echoes = echoes()
                check(echoes.isEmpty()) { "${topic.title}: says the line above it again: $echoes" }
            }
            val home = places.getValue("home")
            val others = places.filterValues { it.isOff(home) }
            check(others.isEmpty()) { "$size: home is at $home, but $others" }
            check(heads.values.distinct().size == 1) { "$size: Home and Changed jump: $heads" }
        }
        context.window(1920, 1056, 3)
    }

    /** A page that is drawn smaller ends on pixels of the window that are not whole ones of the game. */
    private fun ScreenRectangle.isOff(other: ScreenRectangle) =
        listOf(left() - other.left(), right() - other.right(), top() - other.top(), bottom() - other.bottom())
            .any { abs(it) > 1 }

    /** As it comes, with the hotbar of the game, and as a player has it whose settings GEODE_SETTINGS names. */
    private fun pictures() {
        pictures("default")
        listOf("strip off", "grid off").forEach(context::command)
        pictures("vanilla")
        val mine = System.getenv("GEODE_SETTINGS") ?: return
        val file = configDir.resolve("settings.json")
        file.writeText(Path(mine).readText())
        waitFor(context, { "the settings are not read" }) { file.readText() == Path(mine).readText() }
        context.waitTicks(20)
        pictures("mine")
        val (before, after) = listOf(Path(mine), file).map { JsonParser.parseString(it.readText()).asJsonObject }
        val lost = before.entrySet().filter { (key, value) -> after[key] != value }.map { it.key }
        check(lost.isEmpty()) { "looking at the settings changed $lost" }
        println("Settings: ${before.size()} values before, ${after.size()} after, none changed")
    }

    private fun pictures(setup: String) {
        for ((size, width, scale) in SIZES) {
            val name = "$setup-$size"
            context.window(width, width * 9 / 16, scale)
            open(null)
            Fits.screen(context, "settings-home-$name")
            context.shot("settings-home-$name")
            for (key in listOf(
                "scoreboard.order",
                "bars.style",
                "highlights.names",
                "outline.color",
                "chat.lines",
                "paths.width",
            )) {
                open(key)
                Fits.screen(context, "settings-$key-$name")
                if (key == "scoreboard.order") context.shot("settings-topic-$name")
            }
            open(null)
            context.input.typeChars("health bar")
            context.settle()
            Fits.screen(context, "settings-search-$name")
            context.shot("settings-search-$name")
            // The group that was open last is in none of these.
            for (topic in if (setup == "default") CLOSED else emptyList()) {
                open(null)
                click(topic)
                Fits.screen(context, "settings-$topic-$size")
                context.shot("settings-closed-${topic.substringAfterLast(' ')}-$size")
            }
        }
    }

    private companion object {
        /** The topics that are seen with all their groups closed. */
        val CLOSED = listOf("HUD", "Menus", "Item tooltips")

        val SIZES = listOf(Triple("scale3", 1920, 3), Triple("scale6", 2560, 6), Triple("small", 1440, 3))
    }
}
