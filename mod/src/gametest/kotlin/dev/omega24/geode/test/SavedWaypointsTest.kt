package dev.omega24.geode.test

import dev.omega24.geode.game.Waypoints
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext

/** What another mod copied becomes signs, also a packed text, and what you copy can be pasted again. */
class SavedWaypointsTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bRoyal Mines", PURSE, BITS)
            fake.tab("Area: §bDwarven Mines")
            context.settle()
            context.on { it.keyboardHandler.clipboard = "<Skytils-Waypoint-Data>(V2):$SKYTILS" }
            paste(context, "Skytils")
            val names = setOf("one", "2")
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
        /** Two places in the Dwarven Mines, packed as Skytils does it. */
        const val SKYTILS =
            "ocgHAOA4sGOZpY10cHqQg4Bukh//mA1MeE0rbLtUdKfForPu7ge1f9/hp0tbJYWJZWEEQeIBpje8yCWKMLI9uMHyoW" +
                "UwU8EJM/m0tq2t53L0V6O55Off79sMThoVBRet4KYMCWYgfMDAH5RZ6nzmnMkFq94KtKkx6RNj3E0wy+gWL/J5SmdJ" +
                "jD7RXn/1Bw=="
    }
}
