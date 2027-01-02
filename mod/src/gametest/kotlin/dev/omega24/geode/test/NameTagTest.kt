package dev.omega24.geode.test

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.entity.state.EntityRenderState
import kotlin.math.abs

/** All names over heads in the last picture. */
fun nameTags(): List<EntityRenderState> = Minecraft
    .getInstance()
    .gameRenderer
    .gameRenderState()
    .levelRenderState
    .entityRenderStates
    .filter { it.nameTag != null }

/** With "Name tag size" the gaps between the lines over a mob grow as the letters do, and the lowest line stays. */
class NameTagTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            FakeSkyBlock(context, world).sidebar(" §7⏣ §bThe End", PURSE)
            // Each line over a mob or an NPC is a stand of its own.
            for (high in LINES) {
                world.server.runCommand(
                    "execute at @p run summon armor_stand ~ ~$high ~5 {Marker:1b,Invisible:1b,NoGravity:1b," +
                        "CustomNameVisible:1b,CustomName:\"line\"}",
                )
            }
            waitFor(context, { "only ${heights().size} lines came" }) { heights().size == LINES.size }
            context.command("names on")
            val (low, middle, high) = context.on { heights() }
            for (size in listOf(50, 100, 200)) {
                context.command("names size $size")
                val wanted = listOf(low, low + (middle - low) * size / 100, low + (high - low) * size / 100)
                context.settle()
                val now = context.on { heights() }
                check(
                    now.zip(wanted).all { (a, b) ->
                        abs(a - b) < 0.01
                    },
                ) { "at $size % they hang at $now, not $wanted" }
            }
        }
    }

    /** Where the game will draw the lines, the lowest first. */
    private fun heights() =
        nameTags().mapNotNull { state -> state.nameTagAttachment?.let { state.y + it.y } }.sorted()

    private companion object {
        /** As far apart as Hypixel hangs them. */
        val LINES = listOf(2.75, 2.5, 2.25)
    }
}
