package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.game.Waypoints
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext

/** What another mod copied becomes signs, and what you copy can be pasted again. */
class SavedWaypointsTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bRoyal Mines", PURSE, BITS)
            fake.tab("Area: §bDwarven Mines")
            context.settle()
            context.on { it.keyboardHandler.clipboard = "<Skytils-Waypoint-Data>(V2):ocgHAOA4" }
            val answer = context.on { Commands.run("waypoint import") }
            check("V1" in answer) { answer }
            context.on { it.keyboardHandler.clipboard = "<Skytils-Waypoint-Data>(V1):$SKYTILS" }
            paste(context, "Skytils")
            val names = setOf("one", "two")
            waitFor(context, { "signs ${Waypoints.names}" }) { Waypoints.names.toSet() == names }
            context.command("waypoints form odin")
            context.command("waypoint export")
            check("blockPos" in context.on { it.keyboardHandler.clipboard }) { "nothing was copied for Odin" }
            paste(context, "Odin")
            context.command("waypoint")
            context.settle()
            context.takeScreenshot("waypoint-buttons")
        }
    }

    private fun paste(context: ClientGameTestContext, mod: String) {
        val answer = context.command("waypoint import")
        check("2 waypoints" in answer && "from $mod" in answer) { answer }
    }

    private companion object {
        /** Two places in the Dwarven Mines. */
        const val SKYTILS =
            "eyJjYXRlZ29yaWVzIjpbeyJuYW1lIjoiY2F0IiwiaXNsYW5kIjoibWluaW5nXzMiLCJ3YXlwb2ludHMiOlt7Im5hbWUiOiJvbmUiLCJ4" +
                "IjowLCJ5IjoxLCJ6IjotMX0seyJuYW1lIjoidHdvIiwieCI6MSwieSI6MiwieiI6M31dfV19"
    }
}
