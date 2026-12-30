package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.configDir
import dev.omega24.geode.game.Chats
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import kotlin.io.path.deleteExisting
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** Nothing is sent without a press, one key stops all of Geode, and a module can be blocked for everyone. */
class SafetyTest : FabricClientGameTest {
    private val sent = ArrayList<String>()

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        ClientSendMessageEvents.COMMAND.register { sent += it }
        context.worldBuilder().create().use { world ->
            FakeSkyBlock(context, world).sidebar(" §7⏣ §bJungle Temple", "Purse: §61,204,551")
            sending(context)
            wheel(context)
            coop(context)
            offKey(context)
            blocked(context)
            badKey(context)
            brokenFile(context)
        }
    }

    private fun sending(context: ClientGameTestContext) {
        val refused =
            context.computeOnClient<Boolean, RuntimeException> { runCatching { Chats.send("/me hi") }.isFailure }
        check(refused && sent.isEmpty()) { "sent without a press: $sent" }
        context.runOnClient<RuntimeException> { Commands.run("hotkey add h /me hello") }
        context.input.pressKey(InputConstants.KEY_H)
        context.waitTicks(2)
        check(sent == listOf("me hello")) { "the hotkey sent $sent" }
        context.runOnClient<RuntimeException> { Commands.run("hotkey remove h") }
    }

    /** One hold of the key is one press: letting go sends what you point at, once, and only then. */
    private fun wheel(context: ClientGameTestContext) {
        fun hold(right: Double, down: Double, before: () -> Unit = {}): List<String> {
            sent.clear()
            // The game ignores the first move of the mouse after a menu.
            context.input.moveCursor(1.0, 0.0)
            context.waitTicks(2)
            context.input.holdKey(InputConstants.KEY_G)
            context.waitTicks(2)
            context.input.moveCursor(right, down)
            context.waitTicks(2)
            before()
            check(sent.isEmpty()) { "sent while the key was still down: $sent" }
            context.input.releaseKey(InputConstants.KEY_G)
            context.waitTicks(6)
            return sent.toList()
        }
        context.runOnClient<RuntimeException> {
            Commands.run("wheel entries One = /me one, Two = /me two, Three = /me three")
        }
        check(hold(0.0, -40.0) == listOf("me one")) { "up sent $sent" }
        check(hold(40.0, 25.0) == listOf("me two")) { "right sent $sent" }
        check(hold(0.0, 0.0).isEmpty()) { "the middle sent $sent" }
        val other = hold(0.0, -40.0) {
            context.input.pressKey(InputConstants.KEY_ESCAPE)
            context.waitTicks(2)
            context.setScreen { null }
        }
        check(other.isEmpty()) { "after Escape it sent $other" }
        context.runOnClient<RuntimeException> { Commands.run("wheel entries reset") }
        sent.clear()
    }

    /** A stranger who gets you to type this owns all that is yours. */
    private fun coop(context: ClientGameTestContext) {
        fun type(line: String) = context.runOnClient<RuntimeException> { it.connection!!.sendCommand(line) }
        type("coopadd Stranger")
        check(sent.isEmpty()) { "sent at once: $sent" }
        type("coopadd Other")
        check(sent.isEmpty()) { "another name was sent at once: $sent" }
        type("coopadd Other")
        check(sent == listOf("coopadd Other")) { "the second time sent $sent" }
        sent.clear()
    }

    private fun offKey(context: ClientGameTestContext) {
        val before = running()
        context.input.pressKey(InputConstants.KEY_F12)
        context.waitTicks(3)
        check(running() == listOf("off")) { "still running: ${running()}" }
        context.takeScreenshot("all-off")
        context.input.pressKey(InputConstants.KEY_F12)
        context.waitTicks(3)
        check(running() == before) { "back are only ${running()}" }
    }

    private fun blocked(context: ClientGameTestContext) =
        context.runOnClient<RuntimeException> {
            Modules.block(mapOf("beams" to "to test it"))
            check(!Modules.isRunning("beams"))
            check("to test it" in Commands.run("beams on")) { Commands.run("beams") }
            Modules.block(emptyMap())
            check(Modules.isRunning("beams")) { "beams did not come back" }
        }

    /** The zoom asks for its key in every frame, so a name that the game does not know must not reach it. */
    private fun badKey(context: ClientGameTestContext) {
        fun goesOn(where: String) {
            context.waitTicks(5)
            check(Modules.isRunning("zoom")) { "$where stopped the zoom" }
        }
        val answer = context.computeOnClient<String, RuntimeException> { Commands.run("zoom key c") }
        goesOn("a typed key")
        check(answer.startsWith("§c")) { answer }
        val file = configDir.resolve("settings.json")
        val before = file.readText()
        file.writeText("""{ "zoom.key": "c" }""")
        // The file watcher goes by the clock, not by ticks.
        Thread.sleep(1200)
        goesOn("a stored key")
        context.runOnClient<RuntimeException> { Commands.run("zoom start 5") }
        check("\"c\"" in file.readText()) { "the text is gone: ${file.readText()}" }
        file.writeText(before)
        Thread.sleep(1200)
        context.waitTicks(2)
    }

    private fun brokenFile(context: ClientGameTestContext) {
        val said = ArrayList<String>()
        ClientReceiveMessageEvents.GAME.register { text, _ -> said += text.string }
        val file = configDir.resolve("settings.json")
        val before = file.readText()
        file.writeText("{ oops")
        Thread.sleep(1200)
        context.waitTicks(3)
        context.runOnClient<RuntimeException> { Commands.run("zoom start 6") }
        context.waitTicks(3)
        context.takeScreenshot("broken-settings")
        val kept = file.parent.listDirectoryEntries("settings-broken-*").single()
        check(kept.readText() == "{ oops") { "the broken file is changed" }
        check(said.count { kept.name in it } == 1) { "the chat says $said" }
        kept.deleteExisting()
        file.writeText(before)
        Thread.sleep(1200)
        context.waitTicks(2)
    }

    private fun running() = Modules.all().map { it.module.id }.filter(Modules::isRunning)
}
