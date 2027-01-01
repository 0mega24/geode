package dev.omega24.geode.test

import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Perf
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.InactivityFpsLimit
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.debug.DebugScreenEntries
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus
import kotlin.io.path.writeText

/** The busiest screen with Geode and without it, in time on both chips and in new memory. Too much of any fails. */
class SpeedTest : FabricClientGameTest {
    private class Attempt(val problems: List<String>, val bytes: Double, val without: Double)

    private class Speed(val frame: Double, val geode: Double, val slow: Double, val gpu: Double, val bytes: Double)

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        TestClock.real()
        try {
            inRealTime(context)
        } finally {
            TestClock.start()
        }
    }

    /** Who played before the recorder was off at the start still has it on. The last round is the one for speed.csv. */
    private fun inRealTime(context: ClientGameTestContext) {
        context.input.resizeWindow(2576, 1415)
        context.runOnClient<RuntimeException> {
            it.options.guiScale().set(4)
            // As in real play. Without a limit there are so many frames that work done once a tick would not show.
            it.options.framerateLimit().set(FRAMES)
            it.options.enableVsync().set(false)
            it.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED) // Else 10: you seem away.
            it.debugEntries.setStatus(DebugScreenEntries.GPU_UTILIZATION, DebugScreenEntryStatus.ALWAYS_ON)
            Perf.countsMemory = true
        }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            val scene = Replay(context, world, fake, recorded("busy.jsonl"))
            for (recorder in listOf("on", "off")) {
                context.command("recorder $recorder")
                scene.play()
                // The compiler of Java settles in the first of the attempts below.
                world.connection.waitForChunksRender()
                println("ROUND with the recorder $recorder")
                attempts(context, scene)
            }
            Replay(context, world, fake, recorded("menus.jsonl")).show("menu", "SkyBlock Menu")
            speed(context, "SKYBLOCK MENU", 0.6)
        }
        context.runOnClient<RuntimeException> {
            Perf.countsMemory = false
            it.debugEntries.setStatus(DebugScreenEntries.GPU_UTILIZATION, DebugScreenEntryStatus.NEVER)
            it.options.guiScale().set(3)
        }
        context.input.resizeWindow(1920, 1056)
    }

    /**
     * A PC that is busy with something else is slow for a while, slow code is slow every time. So one of three is enough,
     * and an attempt in which also the game without modules was slow does not count.
     */
    private fun attempts(context: ClientGameTestContext, scene: Replay) {
        val all = ArrayList<Attempt>()

        fun counted() = all.filter { one -> one.without <= all.minOf { it.without } * DISTURBED }
        while (all.size < MOST_ATTEMPTS && counted().run { size < ATTEMPTS && none { it.problems.isEmpty() } }) {
            if (all.isNotEmpty()) scene.play()
            all += compare(context)
        }
        val bytes = counted().map { it.bytes }
        check(bytes.min() > bytes.max() * SAME) { "the attempts did not measure the same scene: $bytes bytes a frame" }
        check(counted().any { it.problems.isEmpty() }) { "Geode is too slow: ${counted().last().problems}" }
    }

    private fun compare(context: ClientGameTestContext): Attempt {
        val on = measure(context)
        println("PERF " + context.computeOnClient<String, RuntimeException> { Perf.report() })
        context.runOnClient<RuntimeException> { Modules.runOnly("off") }
        context.settle()
        val off = measure(context)
        context.runOnClient<RuntimeException> { Modules.runOnly(null) }
        context.settle()
        println(
            "SPEED frame %.3f ms, without modules %.3f; geode %.3f, slowest of 100 %.3f; gpu %.3f, without %.3f; %.1f KB"
                .format(on.frame, off.frame, on.geode, on.slow, on.gpu, off.gpu, on.bytes / 1024),
        )
        FabricLoader.getInstance().gameDir.resolve("speed.csv").writeText(
            "%.4f,%.1f".format(on.geode, on.bytes / 1024) + "\n",
        )
        val problems = listOfNotNull(
            "${on.geode} ms a frame".takeIf { on.geode > MOST_MS },
            "${on.slow} ms in the slowest frames".takeIf { on.slow > MOST_SLOW_MS },
            "${on.gpu - off.gpu} ms of the graphics card".takeIf { on.gpu - off.gpu > MOST_GPU_MS },
            "${on.bytes} bytes a frame".takeIf { on.bytes > MOST_BYTES },
        )
        return Attempt(problems, on.bytes, off.frame)
    }

    private fun measure(context: ClientGameTestContext): Speed {
        context.runOnClient<RuntimeException> { Perf.restart() }
        var gpu = 0.0
        val start = System.nanoTime()
        // More than two windows of the meters, by the clock.
        var samples = 0
        while (System.nanoTime() - start < SECONDS * 1_000_000_000L) {
            context.waitTick()
            gpu += context.computeOnClient<Double, RuntimeException> { game: Minecraft ->
                game.gpuUtilization / 100 * Perf.frames.millis(0.5)
            }
            samples++
        }
        return context.computeOnClient<Speed, RuntimeException> {
            Speed(
                Perf.frames.millis(0.5),
                Perf.geode.mean,
                Perf.geode.millis(0.99),
                gpu / samples,
                Perf.bytesPerFrame(),
            )
        }
    }

    private companion object {
        const val FRAMES = 120
        const val SECONDS = 11
        const val ATTEMPTS = 3
        const val MOST_ATTEMPTS = 6

        /** Times the frame without modules of the quietest attempt. */
        const val DISTURBED = 1.5
        const val SAME = 2.0 / 3
        const val MOST_MS = 0.22
        const val MOST_SLOW_MS = 1.0
        const val MOST_GPU_MS = 0.3
        const val MOST_BYTES = 12 * 1024
    }
}
