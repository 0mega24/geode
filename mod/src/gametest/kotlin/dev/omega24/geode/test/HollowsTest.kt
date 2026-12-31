package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.test.FakeSkyBlock.Companion.item
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.world.item.Items

/** The Crystal Hollows: what a run gave, the compass, and the map with the places where you were. */
class HollowsTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var world: TestSingleplayerContext
    private lateinit var fake: FakeSkyBlock

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            this.context = context
            this.world = world
            fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bCrystal Nucleus", PURSE, BITS)
            fake.tab("Area: §bCrystal Hollows")
            context.command("nucleus on")
            map()
            nucleus()
            context.command("nucleus off")
        }
    }

    /** What to do with a compass in the hand before it is used up, and what a run gave. */
    private fun nucleus() {
        go(513, 513)
        fake.give(0, item(Items.COMPASS, "WISHING_COMPASS", "Wishing Compass"))
        fake.select(0)
        val tip = "outside of the nucleus"
        check(Fits.says(context, tip)) { "not '$tip': ${Fits.all(context)}" }
        fake.chat("  §5§lCRYSTAL NUCLEUS LOOT BUNDLE ")
        fake.chat("    §9☠ Fine Onyx Gemstone §8x2")
        fake.chat("    §dGemstone Powder §8x1,056")
        fake.chat("§3§l" + "▬".repeat(64))
        val all = "§eRuns: §71\n§eLoot: §fFine Onyx §72"
        waitFor(context, { Commands.run("runs") }) { Commands.run("runs") == all }
        context.takeScreenshot("nucleus")
    }

    /** At the end you look at the temple. */
    private fun map() {
        fun isShown() = "map" in Hud.drawn.keys.map { it.name }
        check(!context.on { isShown() }) { "the map is there by itself" }
        context.command("nucleus map on")
        waitFor(context, { "no map" }) { isShown() }
        visit("Jungle Temple", 300, 280)
        visit("Fairy Grotto", 700, 350)
        visit("Lost Precursor City", 760, 700)
        go(420, 600, 159)
        fake.sidebar(" §7⏣ §bGoblin Holdout", PURSE, BITS)
        val names = listOf("Jungle Temple", "Fairy Grotto", "Lost Precursor City")
        waitFor(context, { "signs ${Waypoints.names}" }) { Waypoints.names == names }
        context.takeScreenshot("map")
        context.command("nucleus map reset")
    }

    private fun visit(place: String, x: Int, z: Int) {
        go(x, z)
        fake.sidebar(" §7⏣ §b$place", PURSE, BITS)
        waitFor(context, { "no sign at $place: ${Waypoints.names}" }) { place in Waypoints.names }
    }

    private fun go(x: Int, z: Int, turn: Int = 0) {
        world.server.runCommand("tp @p $x 100 $z $turn 0")
        context.settle()
    }
}
