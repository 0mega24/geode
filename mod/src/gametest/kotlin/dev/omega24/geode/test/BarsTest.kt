package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Texts
import dev.omega24.geode.hud.VanillaHud
import dev.omega24.geode.ui.HudEditor
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.gui.navigation.ScreenRectangle

/** Health, defense and mana as one part, and as parts that you place one by one. */
class BarsTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            context.window(1920, 1056, SCALE)
            // The same light in every run, so that two pictures can be compared. Only in survival the game has a level.
            listOf("gamerule advance_time false", "time set noon", "gamemode survival @a")
                .forEach(world.server::runCommand)
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bJungle Temple", PURSE, BITS)
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows")

            fun say() = fake.actionBar("§61,900/1,700\uE010     §a336\uE008     §b312/848\uE003")

            fun run(line: String) = context.on { Commands.run(line) }.let {
                check(!it.startsWith("§c")) { "$line: $it" }
            }

            fun shows(name: String, vararg parts: String) {
                say()
                context.settle()
                val shown = context.on {
                    Hud.drawn
                        .filterValues { it.width() > 0 }
                        .keys
                        .map { it.name }
                }
                check(shown.filter { it in ALL }.toSet() == parts.toSet()) { "$name: $shown" }
                Fits.check(context)
                context.takeScreenshot("bars-$name")
            }

            fun both(name: String, vararg parts: String) {
                listOf("strip off", "grid off").forEach(::run)
                shows("$name-hotbar", *parts)
                listOf("strip on", "grid on").forEach(::run)
                shows("$name-strip", *parts)
            }
            both("together", "bars")
            run("bars together panel")
            both("panel", "panel")
            panel(context, fake, ::run)
            run("bars together bar and number")
            both("apart", "health", "defense", "mana")
            run("bars together nothing")
            both("single", *(ALL - "bars" - "panel").toTypedArray())
            run("bars number off")
            shows("no-numbers", "health", "defense", "mana")
            run("bars number above")
            listOf("strip off", "grid off", "bars together bar and number").forEach(::run)
            say()
            rows(context)
            listOf("strip on", "grid on", "bars together nothing").forEach(::run)
            // Where somebody could want them: around the middle of the screen.
            run("bars healthPlace middle middle -0.1 0.1")
            run("bars healthNumberPlace middle middle -0.1 0.06")
            run("bars manaPlace middle middle 0.1 0.1")
            run("bars manaNumberPlace middle middle 0.1 0.06")
            run("bars defensePlace middle middle 0 0.1")
            shows("placed", *(ALL - "bars" - "panel").toTypedArray())
            run("bars together all")
            shows("again", "bars")
        }
    }

    /** All that the panel can show, with each place of the numbers, and with the longest numbers in the smallest window. */
    private fun panel(context: ClientGameTestContext, fake: FakeSkyBlock, run: (String) -> Unit) {
        fun shows(name: String, text: String) {
            fake.actionBar(text)
            context.settle()
            val extras = context.on {
                Hud.drawn
                    .filterKeys { it.name == "extras" }
                    .values
                    .any { it.width() > 0 }
            }
            check(!extras) { "$name: the vitality is there twice" }
            Fits.check(context)
            context.takeScreenshot("bars-panel-$name")
        }
        fake.level(34, 0.6f)
        levels(context, fake, run)
        for (style in listOf("line", "frame", "glass")) {
            run("bars style $style")
            for (number in listOf("above", "inside", "off")) {
                run("bars number $number")
                shows("$style-$number", FULL)
            }
        }
        listOf("bars style line", "bars number above").forEach(run)
        run("barlook maximum on")
        shows("long", LONG)
        context.window(320 * SCALE, 240 * SCALE, SCALE)
        shows("small", LONG)
        run("bars number inside")
        shows("small-inside", LONG)
        listOf("bars number above", "barlook maximum off").forEach(run)
        context.window(1920, 1056, SCALE)
    }

    /** The panel says the level, so the number and the XP bar elsewhere go, and come back when it is away. */
    private fun levels(context: ClientGameTestContext, fake: FakeSkyBlock, run: (String) -> Unit) {
        fun once(name: String, vararg others: String) {
            fake.actionBar(FULL)
            context.settle()
            val said = HashSet<ScreenRectangle?>()
            Texts.seen = { text, state -> if ("$text" == "34") said += state.bounds() }
            context.settle()
            Texts.seen = null
            // The number of the game is no text of ours, so it is not among them.
            val isOfGame = context.on { !VanillaHud.covers(VanillaHudElements.EXPERIENCE_LEVEL) }
            check(isOfGame == ("xpbar" in others)) {
                "$name: the level of the game is ${if (isOfGame) "there" else "away"}"
            }
            check(said.size + (if (isOfGame) 1 else 0) == 1) { "$name: the level is at $said" }
            val shown = context.on { Hud.drawn.keys.map { it.name } }.filter { it in LEVELS }
            check(shown == others.toList()) { "$name: $shown and not ${others.toList()}" }
        }
        for ((place, other) in listOf("off" to "xpbar", "on" to "experience")) {
            listOf("strip $place", "grid $place", "bars together panel").forEach(run)
            once("panel, strip $place")
            context.takeScreenshot("bars-panel-level-$place")
            run("bars panelHidden Crystal Hollows")
            once("panel hidden here, strip $place", other)
            run("bars panelHidden reset")
            once("panel back, strip $place")
            run("bars together all")
            once("all, strip $place", other)
            run("bars together panel")
        }
    }

    /** In Move HUD they go beside the hotbar and above it, each dropped near its place, and lines pull it there. */
    private fun rows(context: ClientGameTestContext) {
        fun place(name: String) = context.on {
            Hud.drawn.entries
                .first { it.key.name == name }
                .value
        }

        /** Moves the part so that its corner would be at [x], [y]. */
        fun drag(name: String, x: Int, y: Int) {
            // A panel for the part that you moved would lie on the next one.
            context.setScreen { HudEditor(null) }
            context.settle()
            val from = place(name)
            val grip = (from.left() + 5.5) * SCALE to (from.top() + from.height() / 2 + 0.5) * SCALE
            context.input.setCursorPos(grip.first, grip.second)
            context.input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT)
            for (step in 1..STEPS) {
                context.input.setCursorPos(
                    grip.first + step * (x - from.left()) * SCALE / STEPS.toDouble(),
                    grip.second + step * (y - from.top()) * SCALE / STEPS.toDouble(),
                )
                context.waitTick()
            }
            context.takeScreenshot("bars-drag-$name")
            context.input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.settle()
        }
        val hotbar = place("hotbar")
        val (bar, mana) = place("health") to place("mana")
        drag("health", hotbar.left() - bar.width() - Space.APART - OFF, hotbar.bottom() - bar.height() - OFF)
        drag("mana", hotbar.right() + Space.APART + OFF, hotbar.bottom() - mana.height() - OFF)
        context.setScreen { null }
        context.settle()
        context.takeScreenshot("bars-rows")
        val (left, right) = place("health") to place("mana")
        check(left.bottom() == right.bottom() && left.top() > hotbar.top()) { "not in a row: $left, $right" }
        check(hotbar.left() - left.right() == Space.APART && right.left() - hotbar.right() == Space.APART) {
            "not beside the hotbar at $hotbar: $left, $right"
        }
    }

    private companion object {
        const val SCALE = 3
        const val STEPS = 20

        /** So near that the lines still pull. */
        const val OFF = 2
        val ALL = listOf("bars", "health", "defense", "mana", "healthNumber", "manaNumber", "panel")

        /** What else says the level. */
        val LEVELS = listOf("xpbar", "experience")

        /** Absorption, vitality and overflow mana too. */
        const val FULL = "§61,900/1,700\uE010     §a336\uE008     §b848/848\uE003 §3150\uE017     §d210/400\uE028"
        const val LONG = "§6145,456/123,456\uE010     §a123,456\uE008     " +
            "§b123,456/123,456\uE003 §312,345\uE017     §d12,345/123,456\uE028"
    }
}
