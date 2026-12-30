package dev.omega24.geode.test

import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions
import java.nio.file.Path
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readText
import kotlin.io.path.useLines

/**
 * Does one line in an open game: `menu Commissions`, `hover 12`, `click`, `run zoom on`, `shot name`. `menu Title #2` is
 * the one two before the last. Menus, sidebar and tab list come from the recordings in `-Dgeode.records=<folder>`, which
 * are read anew each time; `bar` and `chat` take the text itself. `widths` is for who lays out sketches.
 */
class Hands(
    private val context: ClientGameTestContext,
    private val ownWorld: TestSingleplayerContext?,
) : (String) -> Any {
    private val world get() = checkNotNull(ownWorld) { "not while a recording plays; `clean` first" }
    private val fake by lazy { FakeSkyBlock(context, world) }

    /** All recordings at once, for sketches. They need more memory than a shared game has. */
    private val replay by lazy {
        val lines = recordings().flatMap { file ->
            file.useLines { all -> all.filter { line -> KINDS.any { it in line } }.toList() }
        }
        Replay(context, world, fake, lines)
    }

    private fun recordings() = Path.of(System.getProperty("geode.records")).listDirectoryEntries("*.jsonl").sorted()

    /** Sends the newest recorded [kind] with [text] in it, or the one [back] before that. A menu needs its whole title. */
    private fun show(kind: String, text: String, back: Int = 0) {
        val wanted = listOf("\"kind\":\"$kind\"", if (kind == "menu") "\"title\":${JsonPrimitive(text)}," else text)
        val newestFirst = recordings().asReversed().asSequence().flatMap { file ->
            file.useLines { all -> all.filter { line -> wanted.all { it in line } }.toList() }.asReversed()
        }
        val line = checkNotNull(newestFirst.drop(back).firstOrNull()) { "never recorded" }
        Replay(context, world, fake, listOf(line)).show(kind, text)
    }

    override fun invoke(task: String): Any {
        val word = task.substringBefore(' ')
        val rest = task.substringAfter(' ', "")
        val numbers = rest.split(' ').mapNotNull(String::toIntOrNull)
        when (word) {
            "menu" -> {
                val back = rest.substringAfter(" #", "0").toInt()
                show("menu", rest.substringBefore(" #"), back)
            }

            "tab", "inventory", "sidebar" -> {
                show(word, rest)
            }

            "bar" -> {
                fake.actionBar(rest)
            }

            "chat" -> {
                fake.chat(rest)
            }

            "bag" -> {
                context.input.pressKey { it.keyInventory }
            }

            "sketch" -> {
                return sketch(Path.of(rest))
            }

            "widths" -> {
                val widths = context.computeOnClient<List<Int>, RuntimeException> { game ->
                    (32..126).map { game.font.width(it.toChar().toString()) }
                }
                return widths.joinToString(",")
            }

            "close" -> {
                if (ownWorld != null) fake.closeMenu()
                context.setScreen { null }
            }

            "hover" -> {
                context.hover(numbers[0], numbers.getOrElse(1) { 8 }.toDouble())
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
                context.whole()
                return context.takeScreenshot(rest)
            }
        }
        context.waitTicks(4)
        return "ok"
    }

    private fun sketch(file: Path): String {
        val pages = JsonParser.parseString(file.readText()).asJsonObject
        for ((name, page) in pages.entrySet()) {
            val ops = page.asJsonObject
            context.setScreen { Sketch(ops.getAsJsonArray("ops"), ops.get("dim")?.asBoolean ?: true, replay::item) }
            context.waitTicks(2)
            context.takeScreenshot(TestScreenshotOptions.of(name).disableCounterPrefix())
        }
        return "${pages.size()} pictures"
    }

    private companion object {
        val KINDS = listOf("sidebar", "tab", "inventory", "menu").map { "\"kind\":\"$it\"" }
    }
}
