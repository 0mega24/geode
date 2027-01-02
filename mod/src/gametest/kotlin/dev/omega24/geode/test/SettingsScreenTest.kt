package dev.omega24.geode.test

import com.google.gson.JsonParser
import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.SettingPlaces
import dev.omega24.geode.core.configDir
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.ui.HudEditor
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.io.path.Path
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.math.abs

/** `/geode` opens the settings, and a player gets to each of the six tasks with three clicks and without the search. */
class SettingsScreenTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use { world ->
            context.window(1920, 1056, 3)
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bJungle Temple", PURSE, BITS, "§2᠅ §fMithril: §24,012,554")
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows", "", "§9§lCommissions:", " §fRuby Collector: §e64%", "")
            command()
            home()
            tasks()
            search()
            look()
            changed()
            steady()
            editor()
            pictures()
            previews(world)
            context.setScreen { null }
            Fits.checkScreens()
        }
        commands()
    }

    private fun click(words: String, button: Int = InputConstants.MOUSE_BUTTON_LEFT) {
        val (x, y) = Fits.find(context, words)
        press(x, y, button)
    }

    private fun press(x: Double, y: Double, button: Int = InputConstants.MOUSE_BUTTON_LEFT) {
        context.input.setCursorPos(x, y)
        context.settle()
        context.input.pressMouse(button)
        context.settle()
    }

    private fun sees(words: String) = Fits.all(context).let { check(words in it) { "'$words' is not in: $it" } }

    private fun open(key: String?) {
        context.on { if (key == null) SettingsScreen.home() else SettingsScreen.show(key) }
        context.setScreen(::SettingsScreen)
        context.settle()
    }

    private fun command() {
        // The chat keeps what the test before typed and did not send.
        context.on {
            it.gui.hud.chat
                .discardDraft()
        }
        context.input.pressKey { it.keyChat }
        context.settle()
        context.input.typeChars("/geode")
        context.input.pressKey(InputConstants.KEY_RETURN)
        context.waitForScreen(SettingsScreen::class.java)
    }

    /** A click on the scoreboard of the small HUD leads to their settings, and their switch there works. */
    private fun home() {
        open(null)
        context.shot("settings-home")
        Fits.screen(context, "settings-home")
        val draws = Fits.draws(context)
        check(draws.sum() == 0) { "hearts and crosshair of the game are drawn under the settings: $draws" }
        val part = context.on { Hud.of("scoreboard").first { it.visible } }
        val (x, y) = context.on { game ->
            val rect = Hud.drawn.getValue(part)
            val scale = game.window.guiScale
            val picture = checkNotNull((game.gui.screen() as SettingsScreen).picture) { "home has no picture" }
            val part = picture.width() / game.window.guiScaledWidth.toDouble()
            (picture.left() + rect.left() * part + 2) * scale to (picture.top() + rect.top() * part + 2) * scale
        }
        press(x, y)
        sees("Scoreboard lines")
        context.shot("settings-topic")
        // The switches stand at the right edge, as Done does.
        press(Fits.find(context, "Done").first, Fits.find(context, "Scoreboard").second)
        check(!Modules.isRunning("scoreboard")) { "the click did not reach the switch" }
        context.command("scoreboard on")
    }

    /** From home: a topic, a group, and More where it is needed. */
    private fun tasks() {
        for (key in TASKS) {
            val place = checkNotNull(SettingPlaces.of(key))
            open(null)
            click(place.topic)
            click(place.group)
            if (place.isMore) click("More")
            reaches(context.on { place.name.ifEmpty { titleOf(key) } })
        }
    }

    /** The wheel leads to [words], for what More opens may stand below the window. */
    private fun reaches(words: String) {
        repeat(TURNS) {
            if (words in Fits.all(context)) return
            context.input.scroll(-1.0)
            context.settle()
        }
        sees(words)
    }

    private fun titleOf(key: String) = Modules
        .all()
        .flatMap { it.settings }
        .first { it.key == key }
        .title

    /** You type at once, and the way to where it stands is a click. */
    private fun search() {
        open(null)
        context.input.typeChars("health bar thicker")
        context.settle()
        sees("Bar height")
        context.shot("settings-search")
        Fits.screen(context, "settings-search")
        click("HUD: Health, mana and skill XP")
        sees("Bar style")
        open(null)
        context.input.typeChars("status bar")
        context.settle()
        sees("HUD: Bottom bar")
        sees("All its settings")
        open(null)
        context.input.typeChars("qqqq")
        context.settle()
        sees("Nothing found")
    }

    private fun shown(line: String) = context.on { Commands.run(line) }

    /** One row for the look of a part: it opens, and its first button gives all of it back. */
    private fun look() {
        val before = shown("pickups card")
        context.command("pickups card on")
        open("pickups.looks")
        click("1 custom")
        Fits.screen(context, "settings-look")
        context.shot("settings-look")
        click("Shared")
        check(shown("pickups card") == before) { "after Shared the card is ${shown("pickups card")}" }
        click("Only: Crystal Hollows")
        Fits.screen(context, "settings-look-island")
    }

    /** The picture of a group has all of its parts, also a bar that goes over the whole screen. */
    private fun previews(world: TestSingleplayerContext) {
        context.setScreen { null }
        world.server.runCommand("experience set @a 34 levels")
        context.command("strip on")
        context.settle()
        open("strip.looks")
        sees(" 34 123,456,789 123,456 Jungle Temple ")
        Fits.screen(context, "settings-preview")
        context.shot("settings-preview")
        context.setScreen { null }
        context.command("strip off")
        world.server.runCommand("experience set @a 0 levels")
    }

    /** What is other than it came is in one list, with a way back that does not move the next row under the mouse. */
    private fun changed() {
        val before = shown("bars style")
        context.command("bars style ${if ("glass" in before) "line" else "glass"}")
        open(null)
        click("Changed")
        sees("Bar style")
        context.shot("settings-changed")
        press(Fits.find(context, "Reset").first, Fits.find(context, "HUD: Health, mana and skill XP").second)
        check(shown("bars style") == before) { "after Reset it is ${shown("bars style")}" }
        sees("Bar style")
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

    /** A right click on a part in the editor opens its settings, and Done leads back to the editor. */
    private fun editor() {
        context.setScreen { HudEditor(null) }
        context.settle()
        val (x, y) = context.on { game ->
            val rect = Hud.drawn.getValue(Hud.of("scoreboard").first { it.visible })
            val scale = game.window.guiScale.toDouble()
            (rect.left() + 2) * scale to (rect.top() + 2) * scale
        }
        press(x, y, InputConstants.MOUSE_BUTTON_RIGHT)
        sees("Scoreboard lines")
        click("Done")
        check(context.on { it.gui.screen() } is HudEditor) { "it did not go back to the editor" }
    }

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

    private fun commands() {
        fun run(line: String) = shown(line)
        context.on { Commands.run("bars off") }
        check("off" in run("bars")) { run("bars") }
        check(run("bars on") == "§fbars is now §aon") { run("bars on") }
        run("scoreboard card off")
        check("off" in run("scoreboard card"))
        run("scoreboard card on")
        check(run("scoreboard card 7").startsWith("§c"))
        check(Commands.complete("scoreboard ca") == listOf("card"))
        check(Commands.complete("scoreboard card o") == listOf("on", "off"))
        for (what in listOf("bars", "scoreboard card")) {
            check(run("$what toggle") == "§f$what is now §7off") { run(what) }
            check(run("$what toggle") == "§f$what is now §aon") { run(what) }
            check("toggle" in Commands.complete("$what t")) { "no toggle behind $what" }
        }
        check(run("tooltips design toggle").startsWith("§c")) { "a choice was toggled" }
    }

    private companion object {
        const val TURNS = 10

        /** The six of the sketch. */
        val TASKS = listOf(
            "grid.fuel",
            "light.front",
            "protect.coop",
            "paths.emissary",
            "bars.height",
            "privacy.others",
        )

        /** The topics that are seen with all their groups closed. */
        val CLOSED = listOf("HUD", "Menus", "Item tooltips")

        val SIZES = listOf(Triple("scale3", 1920, 3), Triple("scale6", 2560, 6), Triple("small", 1440, 3))
    }
}
