package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.configDir
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.LockedItems
import dev.omega24.geode.game.Menus
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import kotlin.io.path.deleteExisting
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** Nothing is sent without a press, one key stops all of Geode, and a module can be blocked for everyone. */
class SafetyTest : FabricClientGameTest {
    private val sent = ArrayList<String>()

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        ClientSendMessageEvents.COMMAND.register { sent += it }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            locks(context, world, fake)
            fake.sidebar(" §7⏣ §bJungle Temple", PURSE)
            apart(context, fake)
            sending(context)
            wheel(context)
            coop(context)
            offKey(context)
            blocked(context)
            badKey(context)
            brokenFile(context)
            sale(context, world, fake)
            toggling(context)
        }
    }

    /**
     * Right after a warp neither the sidebar nor the tab list is there; the recordings have 0.1 to 0.2 seconds of it.
     * A lock holds then too, and lets go when a sidebar shows that this is not SkyBlock.
     */
    private fun locks(context: ClientGameTestContext, world: TestSingleplayerContext, fake: FakeSkyBlock) {
        fun held() = context.computeOnClient<Int, RuntimeException> {
            it.player!!
                .inventory
                .getItem(0)
                .count
        }

        fun drop() {
            context.input.pressKey { it.keyDrop }
            context.settle()
        }
        fake.give(0, FakeSkyBlock.item(Items.DIAMOND_PICKAXE, "PICKAXE", "Pickaxe") { putString("uuid", "kept-one") })
        fake.give(1, ItemStack(Items.DIRT, 2))
        fake.select(0)
        context.runOnClient<RuntimeException> { game ->
            check(!Boards.place.inSkyBlock) { "the test needs a place that is not known yet" }
            check(LockedItems.toggle(game.player!!.inventory.getItem(0)) == true)
            check(LockedItems.toggleSlot(1))
        }
        drop()
        check(held() == 1) { "a kept item fell before the place was known" }
        fake.select(1)
        drop()
        fake.select(0)
        val dirt = context.computeOnClient<Int, RuntimeException> {
            it.player!!
                .inventory
                .getItem(1)
                .count
        }
        check(dirt == 2) { "a locked slot let go before the place was known" }
        val stopped = context.computeOnClient<Boolean, RuntimeException> { game ->
            val slot = game.player!!
                .inventoryMenu.slots
                .first { it.item.`is`(Items.DIAMOND_PICKAXE) }
            Menus.use(slot, ItemStack.EMPTY, ContainerInput.THROW, 0)
        }
        check(stopped) { "a menu threw a kept item before the place was known" }
        world.server.runCommand("scoreboard objectives add lobby dummy \"HYPIXEL\"")
        world.server.runCommand("scoreboard objectives setdisplay sidebar lobby")
        world.server.runCommand("scoreboard players set Lobby: lobby 1")
        context.settle()
        drop()
        check(held() == 0) { "a kept item stays outside of SkyBlock too" }
        context.runOnClient<RuntimeException> {
            LockedItems
                .toggle(
                    FakeSkyBlock.item(Items.DIAMOND_PICKAXE, "PICKAXE", "Pickaxe") { putString("uuid", "kept-one") },
                )
            LockedItems.toggleSlot(1)
        }
        fake.give(1, ItemStack.EMPTY)
        world.server.runCommand("scoreboard objectives remove lobby")
    }

    /** A locked slot is one of this profile and not of the Rift. The hunting box stays kept with another uuid. */
    private fun apart(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun isLocked() = context.computeOnClient<Boolean, RuntimeException> { LockedItems.hasSlot(SLOT) }

        fun box(uuid: String) = FakeSkyBlock.item(Items.CHEST, "HUNTING_TOOLKIT", "Box") { putString("uuid", uuid) }

        fun go(profile: String, island: String) {
            fake.chat("§aYou are playing on profile: §e$profile")
            fake.tab("§b§lArea: §r§7$island")
            context.settle()
        }
        go("Coconut", "Hub")
        context.runOnClient<RuntimeException> {
            check(LockedItems.toggleSlot(SLOT))
            check(LockedItems.toggle(box("one")) == true)
            check(LockedItems.has(box("two"))) { "the hunting box is let go when its uuid changes" }
            check(LockedItems.toggle(box("two")) == false)
        }
        go("Coconut", "The Rift")
        check(!isLocked()) { "the Rift has the locked slot of the other inventory" }
        go("Apple", "Hub")
        check(!isLocked()) { "one profile has the locked slot of another" }
        go("Coconut", "Hub")
        check(isLocked()) { "the locked slot is gone after a visit elsewhere" }
        context.runOnClient<RuntimeException> { LockedItems.toggleSlot(SLOT) }
        fake.tab()
    }

    private fun sending(context: ClientGameTestContext) {
        val refused =
            context.computeOnClient<Boolean, RuntimeException> { runCatching { Chats.send("/me hi") }.isFailure }
        check(refused && sent.isEmpty()) { "sent without a press: $sent" }
        context.runOnClient<RuntimeException> { Commands.run("hotkey add h /me hello") }
        context.input.pressKey(InputConstants.KEY_H)
        context.settle()
        check(sent == listOf("me hello")) { "the hotkey sent $sent" }
        context.runOnClient<RuntimeException> { Commands.run("hotkey remove h") }
    }

    /** What is sent too soon after the last one is refused and changes nothing, so it is pressed until it counts. */
    private fun toggling(context: ClientGameTestContext) {
        fun zoom() = context.computeOnClient<String, RuntimeException> { Commands.run("zoom") }.substringBefore("§7:")
        context.runOnClient<RuntimeException> { Commands.run("hotkey add h /geode zoom toggle") }
        for (state in listOf("off", "on")) {
            val isThere = (1..TRIES).any {
                context.input.pressKey(InputConstants.KEY_H)
                context.settle()
                zoom().endsWith(state)
            }
            check(isThere) { "not $state after the key: ${zoom()}" }
        }
        context.runOnClient<RuntimeException> { Commands.run("hotkey remove h") }
    }

    /** One hold of the key is one press: letting go sends what you point at, once, and only then. */
    private fun wheel(context: ClientGameTestContext) {
        fun hold(right: Double, down: Double, before: () -> Unit = {}): List<String> {
            sent.clear()
            // The game ignores the first move of the mouse after a menu.
            context.input.moveCursor(1.0, 0.0)
            context.settle()
            context.input.holdKey(InputConstants.KEY_G)
            context.settle()
            context.input.moveCursor(right, down)
            context.settle()
            before()
            check(sent.isEmpty()) { "sent while the key was still down: $sent" }
            context.input.releaseKey(InputConstants.KEY_G)
            context.settle()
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
            context.settle()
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
        context.settle()
        check(running() == listOf("off")) { "still running: ${running()}" }
        context.input.pressKey(InputConstants.KEY_F12)
        context.settle()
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
            context.settle()
            check(Modules.isRunning("zoom")) { "$where stopped the zoom" }
        }
        val answer = context.computeOnClient<String, RuntimeException> { Commands.run("zoom key c") }
        goesOn("a typed key")
        check(answer.startsWith("§c")) { answer }
        val file = configDir.resolve("settings.json")
        val before = file.readText()
        file.writeText("""{ "zoom.key": "c" }""")
        waitFor(context, { "the file was not read: ${zoomKey()}" }) { zoomKey() == "" }
        goesOn("a stored key")
        context.command("zoom start 5")
        check("\"c\"" in file.readText()) { "the text is gone: ${file.readText()}" }
        file.writeText(before)
        waitFor(context, { "the file from before was not read" }) { zoomKey() != "" }
    }

    private fun zoomKey() =
        Modules
            .all()
            .first { it.module.id == "zoom" }
            .settings
            .first { it.key == "zoom.key" }
            .value

    private fun brokenFile(context: ClientGameTestContext) {
        val said = ArrayList<String>()
        ClientReceiveMessageEvents.GAME.register { text, _ -> said += text.string }
        val file = configDir.resolve("settings.json")
        val before = file.readText()
        file.writeText("{ oops")

        fun kept() = file.parent.listDirectoryEntries("settings-broken-*")
        waitFor(context, { "the chat says $said" }) { said.any { "cannot be read" in it } }
        context.command("zoom start 6")
        val kept = kept().single()
        waitFor(context, { "the chat says $said" }) { said.any { kept.name in it } }
        check(kept.readText() == "{ oops") { "the broken file is changed" }
        check(said.count { kept.name in it } == 1) { "the chat says $said" }
        kept.deleteExisting()
        file.writeText(before)
    }

    /** In a menu that sells or buys, a click on a kept item in your inventory takes nothing. */
    private fun sale(context: ClientGameTestContext, world: TestSingleplayerContext, fake: FakeSkyBlock) {
        val sword = { FakeSkyBlock.item(Items.DIAMOND_SWORD, "SWORD", "Sword") { putString("uuid", "kept-two") } }
        val sell = FakeSkyBlock.item(Items.HOPPER, "", "§aSell Item", "§7Click items in your inventory to sell")
        world.server.runCommand("clear @p")
        fake.give(0, sword())
        context.on { LockedItems.toggle(sword()) }
        for (isKept in listOf(true, false)) {
            if (!isKept) context.on { LockedItems.toggle(sword()) }
            fake.menu("Gemstone Trader", mapOf(49 to sell))
            context.hover(HOTBAR)
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.settle()
            val isTaken = context.on {
                !it.player!!
                    .containerMenu.carried.isEmpty
            }
            check(isTaken != isKept) { "kept: $isKept, and a click in a shop took it: $isTaken" }
            fake.closeMenu()
        }
    }

    private fun running() = Modules.all().map { it.module.id }.filter(Modules::isRunning)

    private companion object {
        const val SLOT = 20
        const val TRIES = 200

        /** The first slot of the hotbar, below a menu of six rows and the bag. */
        const val HOTBAR = 81
    }
}
