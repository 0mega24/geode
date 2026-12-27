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
        val lines = Path
            .of(System.getProperty("geode.records"))
            .listDirectoryEntries("*.jsonl")
            .sorted()
            .flatMap { file -> file.useLines { all -> all.filter { line -> KINDS.any { it in line } }.toList() } }
        System.getProperty("geode.looks")?.let { looks(context, Path.of(it)) }
        writeItemData()
        context.runOnClient<RuntimeException> { listOf("recipes off", "recipes on").forEach(Commands::run) }
        // The window and the scale of the person who plays.
        context.input.resizeWindow(3840, 2109)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(6) }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            val replay = Replay(context, world, fake, lines)
            listOf("sidebar", "tab", "inventory").forEach { replay.show(it) }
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
                    tasks.map { "$it: ${runCatching { act(context, fake, replay, it) }.getOrElse { e -> "$e" }}" }
                val part = folder.resolve("done.part")
                part.writeText(answers.joinToString("\n") + "\n")
                part.moveTo(folder.resolve("done"), overwrite = true)
                if ("quit" in tasks) return
            }
        }
    }

    private fun act(context: ClientGameTestContext, fake: FakeSkyBlock, replay: Replay, task: String): Any {
        val word = task.substringBefore(' ')
        val rest = task.substringAfter(' ', "")
        val numbers = rest.split(' ').mapNotNull(String::toIntOrNull)
        when (word) {
            "menu" -> {
                // `menu Title #2`: the one two before the last.
                val back = rest.substringAfter(" #", "0").toInt()
                check(replay.show("menu", rest.substringBefore(" #"), back)) { "never recorded" }
            }

            "tab", "inventory", "sidebar" -> {
                check(replay.show(word, rest)) { "never recorded" }
            }

            "bag" -> {
                context.input.pressKey { it.keyInventory }
            }

            "sketch" -> {
                return sketch(context, replay, Path.of(rest))
            }

            "widths" -> {
                // For whoever lays out sketches: how wide each letter is.
                val widths = context.computeOnClient<List<Int>, RuntimeException> { game ->
                    (32..126).map { game.font.width(it.toChar().toString()) }
                }
                return widths.joinToString(",")
            }

            "close" -> {
                fake.closeMenu()
                context.setScreen { null }
            }

            "hover" -> {
                hover(context, numbers[0], numbers.getOrElse(1) { 8 })
            }

            "mouse" -> {
                context.input.setCursorPos(numbers[0].toDouble(), numbers[1].toDouble())
            }

            "click" -> {
                context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            }

            "size" -> {
                context.input.resizeWindow(numbers[0], numbers[1])
                context.runOnClient<RuntimeException> { it.options.guiScale().set(numbers[2]) }
            }

            "wait" -> {
                context.waitTicks(numbers[0])
            }

            "run" -> {
                return context.computeOnClient<String, RuntimeException> { Commands.run(rest) }
            }

            "shot" -> {
                return context.takeScreenshot(rest)
            }
        }
        context.waitTicks(4)
        return "ok"
    }

    private fun sketch(context: ClientGameTestContext, replay: Replay, file: Path): String {
        val pages = JsonParser.parseString(file.readText()).asJsonObject
        for ((name, page) in pages.entrySet()) {
            val ops = page.asJsonObject
            context.setScreen { Sketch(ops.getAsJsonArray("ops"), ops.get("dim")?.asBoolean ?: true, replay::item) }
            context.waitTicks(2)
            context.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix())
        }
        return "${pages.size()} pictures"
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

    private companion object {
        val KINDS = listOf("sidebar", "tab", "inventory", "menu").map { "\"kind\":\"$it\"" }

        fun field(screen: AbstractContainerScreen<*>, name: String) =
            AbstractContainerScreen::class.java
                .getDeclaredField(name)
                .apply { isAccessible = true }
                .getInt(screen)

        fun hover(context: ClientGameTestContext, slot: Int, right: Int) {
            val (x, y) = context.computeOnClient<Pair<Double, Double>, RuntimeException> { game ->
                val screen = game.gui.screen() as AbstractContainerScreen<*>
                val at = screen.menu.slots[slot]
                val scale = game.window.guiScale.toDouble()
                (field(screen, "leftPos") + at.x + right) * scale to (field(screen, "topPos") + at.y + 8) * scale
            }
            context.input.setCursorPos(x, y)
        }
    }
}
