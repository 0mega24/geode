package dev.omega24.geode.test

import com.google.gson.JsonParser
import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import kotlin.io.path.copyTo
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.moveTo
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlin.io.path.useLines
import kotlin.io.path.writeText

/**
 * A hidden game that stays open and does what you write into `<studio>/do`, one thing a line, so a change in a module
 * can be seen with real menus a few seconds later. The answers are in `<studio>/done`. It runs only with
 * `-Ponly=Studio -Pstudio=<folder> -Precords=<folder with recordings>`; `-Pneu=<zip>` brings all items and
 * `-Plooks=<zip>` the resource pack of the server.
 */
class Studio : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        val folder = Path.of(System.getProperty("geode.studio") ?: return)
        System.getProperty("geode.looks")?.let { looks(context, Path.of(it)) }
        writeItemData()
        context.runOnClient<RuntimeException> { listOf("recipes off", "recipes on").forEach(Commands::run) }
        // The window and the scale of the person who plays.
        context.input.resizeWindow(3840, 2109)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(6) }
        context.worldBuilder().create().use { world ->
            val hands = Hands(context, world)
            listOf("sidebar", "tab", "inventory").forEach { hands(it) }
            context.runOnClient<RuntimeException> { it.gui.toastManager().clear() }
            folder.resolve("done").writeText("ready\n")
            while (true) {
                val file = folder.resolve("do")
                if (!file.exists()) {
                    context.waitTick()
                    Thread.sleep(20)
                    continue
                }
                val tasks = file.readText().lines().filter(String::isNotBlank)
                file.deleteIfExists()
                val answers =
                    tasks.map { "$it: ${runCatching { hands(it) }.getOrElse { e -> "$e" }}" }
                val part = folder.resolve("done.part")
                part.writeText(answers.joinToString("\n") + "\n")
                part.moveTo(folder.resolve("done"), overwrite = true)
                if ("quit" in tasks) return
            }
        }
    }

    private fun looks(context: ClientGameTestContext, zip: Path) {
        context.runOnClient<RuntimeException> { game ->
            zip.copyTo(game.resourcePackDirectory.resolve("looks.zip"), overwrite = true)
            game.resourcePackRepository.reload()
            check(game.resourcePackRepository.addPack("file/looks.zip")) { "the pack is not taken" }
        }
        val done = context.computeOnClient<CompletableFuture<*>, RuntimeException> { it.reloadResourcePacks() }
        while (!done.isDone) context.waitTick()
    }
}
