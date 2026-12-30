package dev.omega24.geode.test

import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Perf
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.resources.Identifier

/** The floor of the frame time: the busy screen of SpeedTest without Geode, with all modules off and with all on. */
class LimitTest : FabricClientGameTest {
    private val frames = LongArray(100_000)
    private var count = 0

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        val hasGeode = FabricLoader.getInstance().isModLoaded("geode")
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("geode-test", "limit")) { _, _ ->
            if (count < frames.size) frames[count++] = Minecraft.getInstance().frameTimeNs
        }
        context.input.resizeWindow(2576, 1415)
        context.runOnClient<RuntimeException> {
            it.options.guiScale().set(4)
            it.options.framerateLimit().set(120)
            it.options.enableVsync().set(false)
        }
        context.worldBuilder().create().use { world ->
            val lines = javaClass.getResource("/busy.jsonl")!!.readText().lines()
            Replay(context, world, FakeSkyBlock(context, world), lines).play()
            context.waitTicks(200)
            // There and back, so a slow drift of the PC counts for both.
            for (round in 1..2) {
                if (!hasGeode) {
                    measure(context, "none", SECONDS)
                    measure(context, "none", SECONDS)
                    continue
                }
                WithGeode.only(context, null)
                measure(context, "on", SECONDS)
                WithGeode.report(context)
                WithGeode.only(context, "nothing")
                measure(context, "off", SECONDS)
            }
        }
    }

    private fun measure(context: ClientGameTestContext, name: String, seconds: Int) {
        context.waitTicks(40)
        val hasGeode = FabricLoader.getInstance().isModLoaded("geode")
        if (hasGeode) WithGeode.restart(context)
        context.runOnClient<RuntimeException> { count = 0 }
        val end = System.nanoTime() + seconds * 1_000_000_000L
        while (System.nanoTime() < end) context.waitTick()
        val all = context.computeOnClient<LongArray, RuntimeException> { frames.copyOf(count) }.also { it.sort() }
        val at = { share: Double -> all[((all.size - 1) * share).toInt()] / 1e6 }
        println(
            "LIMIT %s frames %d p25 %.3f p50 %.3f p75 %.3f p99 %.3f mean %.3f %s".format(
                name,
                all.size,
                at(0.25),
                at(0.5),
                at(0.75),
                at(0.99),
                all.average() / 1e6,
                if (hasGeode) WithGeode.own(context) else "",
            ),
        )
    }

    /** Beside the test, so that a game without Geode never loads it. */
    private object WithGeode {
        fun only(context: ClientGameTestContext, id: String?) =
            context.runOnClient<RuntimeException> { Modules.runOnly(id) }

        fun restart(context: ClientGameTestContext) = context.runOnClient<RuntimeException> { Perf.restart() }

        fun own(context: ClientGameTestContext) = context.computeOnClient<String, RuntimeException> {
            "geode p50 %.4f p99 %.4f mean %.4f".format(
                Perf.geode.millis(0.5),
                Perf.geode.millis(0.99),
                Perf.ownNanos / 1e6 / Perf.ownFrames.coerceAtLeast(1),
            )
        }

        fun report(context: ClientGameTestContext) =
            println("PERF " + context.computeOnClient<String, RuntimeException> { Perf.report() })
    }

    private companion object {
        const val SECONDS = 8
    }
}
