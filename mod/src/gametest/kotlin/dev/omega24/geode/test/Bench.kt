package dev.omega24.geode.test

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.resources.Identifier
import java.lang.management.ManagementFactory
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

/**
 * Measures the game in a fixed world: start time, frame time and memory.
 * It does not use Geode, so the same run gives the baseline. Runs only with -Dgeode.bench=<name>.
 */
class Bench : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val name = System.getProperty("geode.bench")
        if (name == null) {
            // Some mod of the pack greets a new player with a screen, and a test must end at the title.
            context.setScreen { null }
            return
        }
        val startSeconds = ManagementFactory.getRuntimeMXBean().uptime / 1000.0
        if (System.getProperty("geode.start") != null) {
            println("START %.2f".format(startSeconds))
            return
        }
        val frames = LongArray(200_000)
        var count = 0
        var recording = false
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("geode-test", "bench")) { _, _ ->
            if (recording && count < frames.size) frames[count++] = Minecraft.getInstance().frameTimeNs
        }
        context.runOnClient<RuntimeException> {
            it.options.framerateLimit().set(260)
            it.options.enableVsync().set(false)
            it.options.renderDistance().set(12)
        }
        context.takeScreenshot("title")
        context.worldBuilder().create().use { world ->
            world.server.runCommand("time set noon")
            world.server.runCommand("give @p diamond_sword")
            // Chunks and shaders settle first; only the calm part is measured.
            context.waitTicks(400)
            recording = true
            context.waitTicks(600)
            recording = false
            context.takeScreenshot("world")
        }
        System.gc()
        Thread.sleep(500)
        System.gc()
        val heap = ManagementFactory.getMemoryMXBean().heapMemoryUsage.used / 1048576.0
        val sorted = frames.copyOf(count).also { it.sort() }
        val at = { q: Double -> "%.3f".format(sorted[((count - 1) * q).toInt()] / 1e6) }
        val mods = FabricLoader.getInstance().allMods.size
        val start = "%.1f".format(startSeconds)
        val report =
            listOf(
                """{"name":"$name","mods":$mods,"start_s":$start,"frames":$count""",
                """"p50_ms":${at(0.5)},"p95_ms":${at(0.95)},"p99_ms":${at(0.99)},"heap_mb":${"%.0f".format(heap)}}""",
            ).joinToString(",")
        FabricLoader
            .getInstance()
            .gameDir
            .resolve("bench")
            .createDirectories()
            .resolve("$name.json")
            .writeText(report + "\n")
        println("BENCH $report")
    }
}
