package dev.omega24.geode.test

import dev.omega24.geode.loader.HotReloader
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.world.item.Items
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes

/**
 * New code takes the place of the old in a running game. It must be the last test: the others talk to the code
 * that the game started with, and that has stopped after this one.
 */
class LiveTest : FabricClientGameTest {
    private val code by lazy { HotReloader.FILE.readBytes() }

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        swap(context)
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar("§712/26/26 §8m123AB", " ", " §7⏣ §bJungle Temple", PURSE)
            fake.tab("§b§lInfo", " Server: §8m123AB")
            HypixelPackets(context).place("crystal_hollows", "Crystal Hollows")
            fake.actionBar("§c1,204/1,204❤     §a512§a❈ Defense     §b980/1,100✎ Mana")
            val before = shown(context)
            check(island(context) == "Crystal Hollows") { "the island is ${island(context)}" }
            val times = List(SWAPS) {
                swap(context)
                context.settle()
                HotReloader.lastMs
            }.sorted()
            // Nothing was sent again, so all that shows came over.
            waitFor(context, { "before it showed $before, now ${shown(context)}" }) { shown(context) == before }
            check(island(context) == "Crystal Hollows") { "after the swaps the island is ${island(context)}" }
            println("LIVE $SWAPS swaps: median ${times[SWAPS / 2]} ms, longest ${times.last()} ms")
            oldOnesAreGone(context)
            screens(context, fake)
            newModule(context)
            broken(context)
            says(context)
        }
    }

    private fun swap(context: ClientGameTestContext, jar: ByteArray = code) =
        context.runOnClient<RuntimeException> { check(HotReloader.swap(jar)) { "the new code did not start" } }

    private fun say(context: ClientGameTestContext, line: String) =
        context.computeOnClient<String, RuntimeException> {
            HotReloader.mixinCalls
                .command(line)
                .text.string
        }

    /** The parts of the HUD that are drawn now. The classes that this test was built with stopped at the first swap. */
    private fun shown(context: ClientGameTestContext) = context.on {
        val hud = HotReloader.mixinCalls.javaClass.classLoader
            .loadClass("dev.omega24.geode.hud.Hud")
        val drawn = hud.getMethod("getDrawn").invoke(hud.getField("INSTANCE").get(null)) as Map<*, *>
        drawn.keys.map { it!!.javaClass.getMethod("getName").invoke(it) as String }.toSortedSet()
    }

    /** Hypixel says it once for each world, so only the old code can have told the new one. */
    private fun island(context: ClientGameTestContext) = context.on {
        val boards = HotReloader.mixinCalls.javaClass.classLoader
            .loadClass("dev.omega24.geode.game.Boards")
        val place = boards.getMethod("getPlace").invoke(boards.getField("INSTANCE").get(null))
        place.javaClass.getMethod("getIsland").invoke(place) as String
    }

    private fun oldOnesAreGone(context: ClientGameTestContext) {
        fun left() = HotReloader.old.count { it.get() != null }
        // The last one may still be held by what the game draws now.
        waitFor(context, { "${left()} of ${HotReloader.old.size} old ones are still in memory" }) {
            System.gc()
            left() <= 1
        }
    }

    /** What is open stays open. */
    private fun screens(context: ClientGameTestContext, fake: FakeSkyBlock) {
        val drill = FakeSkyBlock.item(Items.PRISMARINE_SHARD, "DIVAN_DRILL", "§6Divan's Drill")
        fake.menu("Heart of the Mountain", mapOf(13 to drill))
        swap(context)
        context.settle()
        val item = context.computeOnClient<String, RuntimeException> { game ->
            (game.gui.screen() as ContainerScreen)
                .menu
                .getSlot(13)
                .item.hoverName.string
        }
        check(item.endsWith("Divan's Drill")) { "the menu has $item" }
        context.setScreen { null }
        context.runOnClient<RuntimeException> { HotReloader.mixinCalls.open() }
        context.settle()
        swap(context)
        context.settle()
        val isOpen = context.computeOnClient<Boolean, RuntimeException> { it.gui.screen() != null }
        check(isOpen) { "the settings were closed" }
        context.setScreen { null }
    }

    /** A module that was not there when the game started shows up on the screen. */
    private fun newModule(context: ClientGameTestContext) {
        val before = change(code) { name, bytes ->
            when (name) {
                "geode-modules/$NEW.jar" -> {
                    null
                }

                "geode-modules/list" -> {
                    bytes
                        .decodeToString()
                        .lines()
                        .filter { it != "$NEW.jar" }
                        .joinToString("\n")
                        .toByteArray()
                }

                else -> {
                    bytes
                }
            }
        }
        swap(context, before)
        context.settle()
        check(NEW !in say(context, "modules")) { "$NEW is there already" }
        // As `make live` does it: a file, and nobody tells the game.
        val swaps = HotReloader.swaps
        HotReloader.FILE.writeBytes(code)
        waitFor(context, { "the new file was not seen" }) { HotReloader.swaps > swaps }
        context.settle()
        check(NEW in say(context, "modules")) { "$NEW did not come" }
    }

    private fun without(line: String, text: ByteArray) =
        text
            .decodeToString()
            .lines()
            .filter { it != line }
            .joinToString("\n")
            .toByteArray()

    /** Whatever is wrong with new code, something that works goes on. */
    private fun broken(context: ClientGameTestContext) = context.runOnClient<RuntimeException> {
        val now = HotReloader.mixinCalls
        check(!HotReloader.swap(ByteArray(100))) { "rubbish was taken" }
        check(HotReloader.mixinCalls === now) { "rubbish stopped the old code" }
        val half = change(code) { name, bytes -> bytes.takeIf { name != "dev/omega24/geode/game/Boards.class" } }
        check(!HotReloader.swap(half)) {
            "half of the code was taken"
        }
        check(
            "modules" in HotReloader.mixinCalls
                .command("help")
                .text.string,
        ) { "the old code did not come back" }
    }

    /** Else you would not know which code you look at. */
    private fun says(context: ClientGameTestContext) {
        val said = ArrayList<String>()
        ClientReceiveMessageEvents.GAME.register { text, _ -> said += text.string }
        swap(context)
        context.settle()
        check(said.size == 1 && said[0].startsWith("New version: Geode ")) { "the chat says $said" }
    }

    private fun change(jar: ByteArray, with: (String, ByteArray) -> ByteArray?): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { to ->
            ZipInputStream(jar.inputStream()).use { from ->
                generateSequence(from::getNextEntry).filterNot { it.isDirectory }.forEach { entry ->
                    with(entry.name, from.readBytes())?.let {
                        to.putNextEntry(ZipEntry(entry.name))
                        to.write(it)
                    }
                }
            }
        }
        return out.toByteArray()
    }

    private companion object {
        const val SWAPS = 12
        const val NEW = "scoreboard"
    }
}
