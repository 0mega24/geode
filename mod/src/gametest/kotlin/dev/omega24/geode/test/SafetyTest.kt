package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.game.Chats
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents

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

    private fun running() = Modules.all().map { it.module.id }.filter(Modules::isRunning)
}
