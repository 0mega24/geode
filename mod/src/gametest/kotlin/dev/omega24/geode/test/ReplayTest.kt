package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.hud.Hud
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import java.nio.file.Path
import kotlin.io.path.readLines

/**
 * A busy moment with everything at once: nothing may overlap or leave the screen. With `-Preplay=<recording>` it
 * plays that file instead and takes pictures; `-Pfrom` and `-Pto` pick a part of it in seconds.
 */
class ReplayTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        val file = System.getProperty("geode.replay")
        val lines = file?.let { Path.of(it).readLines() }
            ?: javaClass.getResource("/busy.jsonl")!!.readText().lines()
        context.input.resizeWindow(2576, 1415)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(4) }
        context.worldBuilder().create().use { world ->
            val replay = Replay(context, world, FakeSkyBlock(context, world), lines)
            Fits.start()
            if (file == null) busy(context, replay) else recording(context, replay)
            Fits.stop()
        }
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
        context.input.resizeWindow(1920, 1056)
    }

    private fun busy(context: ClientGameTestContext, replay: Replay) {
        context.runOnClient<RuntimeException> {
            ALL_ON.forEach(Commands::run)
        }
        replay.play()
        for ((width, height, scale) in SIZES) {
            context.input.resizeWindow(width, height)
            context.runOnClient<RuntimeException> { it.options.guiScale().set(scale) }
            // The world of the test unlocks recipes; SkyBlock does not.
            context.runOnClient<RuntimeException> { it.gui.toastManager().clear() }
            context.waitTicks(3)
            context.takeScreenshot("busy-$width-$scale")
            Fits.check(context)
            context.runOnClient<RuntimeException>(::overlaps)
        }
        context.runOnClient<RuntimeException> {
            listOf("info off", "gear off", "goals remove Flawless Ruby").forEach(Commands::run)
        }
    }

    private fun overlaps(game: Minecraft) {
        val window = game.window
        val screen = ScreenRectangle(0, 0, window.guiScaledWidth, window.guiScaledHeight)
        val chatBottom = screen.height() - ChatBox.bottom()
        val chatHeight = ChatBox.height(90)
        val parts = Hud.drawn.filterValues { it.width() > 0 }.mapKeys { it.key.name } +
            ("chat" to ScreenRectangle(0, chatBottom - chatHeight, ChatBox.width(320), chatHeight))
        val names = parts.keys.sorted()
        check(names.size > 8) { "the scene shows only $names" }
        for ((i, name) in names.withIndex()) {
            val part = parts.getValue(name)
            check(part.intersection(screen) == part) { "$name leaves the screen of $screen: $part" }
            for (other in names.drop(i + 1)) {
                // Bars may stand inside the strip.
                if ("strip" in name || "strip" in other) continue
                check(!part.overlaps(parts.getValue(other))) { "$name is on $other: $part ${parts[other]}" }
            }
        }
    }

    private fun recording(context: ClientGameTestContext, replay: Replay) {
        val from = Integer.getInteger("geode.from", 0)
        val to = Integer.getInteger("geode.to", replay.seconds)
        // Long enough to see how it moves, short enough for one look.
        val speed = ((to - from) / 60).coerceIn(1, 40)
        val before = Modules.all().filter { Modules.isRunning(it.module.id) }.map { it.module.id }
        var picture = from
        replay.play(from, to, speed) { second ->
            if (second >= picture) {
                context.takeScreenshot("replay-$second")
                picture = second + ((to - from) / PICTURES).coerceAtLeast(1)
            }
        }
        for (word in listOf("unknown", "perf")) {
            println("REPLAY " + context.computeOnClient<String, RuntimeException> { Commands.run(word) })
        }
        val stopped = before.filterNot(Modules::isRunning)
        check(stopped.isEmpty()) { "these stopped: $stopped" }
    }

    private companion object {
        const val PICTURES = 12
        val ALL_ON = listOf("info on", "gear on", "goals add 80 Flawless Ruby")
        val SIZES = listOf(Triple(1920, 1056, 3), Triple(2576, 1415, 4), Triple(3840, 2160, 5))
    }
}
