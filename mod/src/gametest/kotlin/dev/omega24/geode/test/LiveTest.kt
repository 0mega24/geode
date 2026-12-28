package dev.omega24.geode.test

import com.google.gson.JsonParser
import dev.omega24.geode.engine.Boot
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.world.item.Items
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.io.path.deleteIfExists
import kotlin.io.path.readBytes
import kotlin.io.path.readLines
import kotlin.io.path.writeBytes

/**
 * New code takes the place of the old in a running game. It must be the last test: the others talk to the code
 * that the game started with, and that has stopped after this one.
 */
class LiveTest : FabricClientGameTest {
    private val kit = Boot.FILE.readBytes()

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        swap(context)
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar("§712/26/26 §8m123AB", " ", " §7⏣ §bJungle Temple", "Purse: §61,204,551")
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows", " Server: §8m123AB")
            fake.actionBar("§c1,204/1,204❤     §a512§a❈ Defense     §b980/1,100✎ Mana")
            context.waitTicks(20)
            context.takeScreenshot("live-before")
            val times = List(SWAPS) {
                swap(context)
                context.waitTicks(3)
                Boot.lastMs
            }.sorted()
            // Nothing was sent again, so all that shows came over.
            context.takeScreenshot("live-after-$SWAPS")
            println("LIVE $SWAPS swaps: median ${times[SWAPS / 2]} ms, longest ${times.last()} ms")
            oldOnesAreGone(context)
            screens(context, fake)
            newModule(context)
            broken(context)
            asks(context)
        }
    }

    private fun swap(context: ClientGameTestContext, jar: ByteArray = kit) =
        context.runOnClient<RuntimeException> { check(Boot.swap(jar)) { "the new code did not start" } }

    private fun say(context: ClientGameTestContext, line: String) =
        context.computeOnClient<String, RuntimeException> {
            Boot.ports
                .command(line)
                .text.string
        }

    private fun oldOnesAreGone(context: ClientGameTestContext) {
        fun left() = Boot.old.count { it.get() != null }
        for (i in 1..30) {
            System.gc()
            context.waitTicks(5)
            // The last one may still be held by what the game draws now.
            if (left() <= 1) return
            Thread.sleep(200)
        }
        error("${left()} of ${Boot.old.size} old ones are still in memory")
    }

    /** What is open stays open. */
    private fun screens(context: ClientGameTestContext, fake: FakeSkyBlock) {
        val drill = FakeSkyBlock.item(Items.PRISMARINE_SHARD, "DIVAN_DRILL", "§6Divan's Drill")
        fake.menu("Heart of the Mountain", mapOf(13 to drill))
        context.waitTicks(10)
        swap(context)
        context.waitTicks(5)
        context.takeScreenshot("live-menu")
        val item = context.computeOnClient<String, RuntimeException> { game ->
            (game.gui.screen() as ContainerScreen)
                .menu
                .getSlot(13)
                .item.hoverName.string
        }
        check(item.endsWith("Divan's Drill")) { "the menu has $item" }
        context.setScreen { null }
        context.runOnClient<RuntimeException> { Boot.ports.open() }
        context.waitTicks(5)
        swap(context)
        context.waitTicks(5)
        context.takeScreenshot("live-settings")
        val isOpen = context.computeOnClient<Boolean, RuntimeException> { it.gui.screen() != null }
        check(isOpen) { "the settings were closed" }
        context.setScreen { null }
    }

    /** A module that was not there when the game started shows up on the screen. */
    private fun newModule(context: ClientGameTestContext) {
        val before = change(kit) { name, bytes ->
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
        context.waitTicks(5)
        context.takeScreenshot("live-new-module-before")
        check(NEW !in say(context, "modules")) { "$NEW is there already" }
        // As `make live` does it: a file, and nobody tells the game.
        val swaps = Boot.swaps
        Boot.FILE.writeBytes(kit)
        for (i in 1..50) {
            context.waitTick()
            if (Boot.swaps > swaps) break
            Thread.sleep(100)
        }
        check(Boot.swaps > swaps) { "the new file was not seen" }
        context.waitTicks(5)
        context.takeScreenshot("live-new-module-after")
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
        val now = Boot.ports
        check(!Boot.swap(ByteArray(100))) { "rubbish was taken" }
        check(Boot.ports === now) { "rubbish stopped the old code" }
        val half = change(kit) { name, bytes -> bytes.takeIf { name != "dev/omega24/geode/game/Boards.class" } }
        check(!Boot.swap(half)) {
            "half of the code was taken"
        }
        check(
            "modules" in Boot.ports
                .command("help")
                .text.string,
        ) { "the old code did not come back" }
    }

    private fun asks(context: ClientGameTestContext) {
        val answers = FabricLoader.getInstance().gameDir.resolve("geode/live/answers.jsonl")
        answers.deleteIfExists()
        swap(context, change(kit, "geode-try" to "7\nlook at the chat\n") { _, bytes -> bytes })
        context.waitTicks(5)
        context.takeScreenshot("live-try")
        say(context, "bad too small")
        val answer = JsonParser.parseString(answers.readLines().single()).asJsonObject
        check(answer["answer"].asString == "bad" && answer["words"].asString == "too small") { "wrote $answer" }
        check(answer["asked"].asString == "look at the chat") { "wrote $answer" }
    }

    private fun change(
        jar: ByteArray,
        vararg more: Pair<String, String>,
        with: (String, ByteArray) -> ByteArray?,
    ): ByteArray {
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
            for ((name, text) in more) {
                to.putNextEntry(ZipEntry(name))
                to.write(text.toByteArray())
            }
        }
        return out.toByteArray()
    }

    private companion object {
        const val SWAPS = 12
        const val NEW = "scoreboard"
    }
}
