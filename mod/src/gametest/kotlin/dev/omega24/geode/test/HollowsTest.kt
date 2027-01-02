package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.game.Mobs
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.test.FakeSkyBlock.Companion.item
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.Minecraft
import net.minecraft.world.item.Items

/** The Crystal Hollows: what a run gave, the compass, and the map with the places where you were and that you know of. */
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
            people()
            nucleus()
            context.command("nucleus off")
        }
    }

    /** What to do with a compass in the hand before it is used up, and what a run gave. */
    private fun nucleus() {
        go(513, 513)
        fake.give(0, item(Items.COMPASS, "WISHING_COMPASS", "Wishing Compass"))
        fake.select(0)
        val tip = "outside the Crystal Nucleus"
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
    }

    /** A wall hides who stands behind it, also when the name shines through. */
    private fun people() {
        go(300, 320)
        val at = "execute at @p run"
        world.server.runCommand("$at fill ~-4 99 ~-4 ~4 99 ~14 stone")
        world.server.runCommand("$at fill ~-4 100 ~5 ~4 105 ~5 stone")
        go(300, 320)
        waitFor(context, { "no wall" }) {
            val game = Minecraft.getInstance()
            !game.level!!.getBlockState(game.player!!.blockPosition().offset(0, 1, 5)).isAir
        }
        val who = "{CustomName:\"[NPC] Odawa\",CustomNameVisible:1b,NoGravity:1b}"
        world.server.runCommand("$at summon armor_stand ~ 100 ~10 $who")
        fake.chat("§9Party §8> §a[VIP] Friend§f: Mines of Divan: 700 90 380")
        waitFor(context, { "no place from the party: ${Waypoints.names}" }) { "Mines of Divan?" in Waypoints.names }
        waitFor(context, { "nobody is behind the wall" }) { Mobs.stands.any { "Odawa" in it.second } }
        context.settle()
        check("Odawa" !in Waypoints.names) { "seen through a wall" }
        world.server.runCommand("$at fill ~-4 100 ~5 ~4 105 ~5 air")
        waitFor(context, { "not seen: ${Waypoints.names}" }) { "Odawa" in Waypoints.names }
        context.takeScreenshot("people")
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
