package dev.omega24.geode.test

import com.google.gson.JsonParser
import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.configDir
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.KeyMapping
import net.minecraft.client.Options
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** A key that you walk or fight with is never one of ours: a screen that opens then can kill you. */
class KeyClashTest : FabricClientGameTest {
    private val file = configDir.resolve("settings.json")

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bGreat Ice Wall", PURSE, BITS)
            context.input.resizeWindow(1920, 1056)
            context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
            context.waitTicks(5)
            settings(context)
            commands(context)
            walking(context)
            pictures(context)
        }
        context.input.resizeWindow(1920, 1056)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
    }

    private fun run(context: ClientGameTestContext, line: String) =
        context.computeOnClient<String, RuntimeException> { Commands.run(line) }

    private fun key() = JsonParser
        .parseString(file.readText())
        .asJsonObject["storage.key"]
        ?.asString

    private fun show(context: ClientGameTestContext) {
        context.runOnClient<RuntimeException> {
            SettingsScreen.page = Page.ITEMS
            SettingsScreen.module = "storage"
        }
        context.setScreen(::SettingsScreen)
        context.waitTicks(3)
    }

    /** "none" at the storage key, then the key that you want. */
    private fun ask(context: ClientGameTestContext, words: String = "none") {
        val (x, y) = Fits.find(context, words)
        context.input.setCursorPos(x, y)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(2)
    }

    private fun settings(context: ClientGameTestContext) {
        show(context)
        val digits = (InputConstants.KEY_1..InputConstants.KEY_9).mapIndexed { i, key -> key to "Hotbar Slot ${i + 1}" }
        val walks = listOf(
            InputConstants.KEY_S to "Walk Backwards",
            InputConstants.KEY_W to "Walk Forwards",
            InputConstants.KEY_SPACE to "Jump",
        )
        for ((key, control) in walks + digits) {
            ask(context)
            context.input.pressKey(key)
            context.waitTicks(2)
            check(key() == null) { "it took ${key()}" }
            val said = Fits.all(context)
            check("is \"$control\" in the game" in said) { "nothing about $control: $said" }
        }
        ask(context)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(2)
        check(key() == null) { "it took ${key()}" }
        Fits.all(context).let {
            check("is \"Attack/Destroy\" in the game" in it) { "nothing about the left button: $it" }
        }
        // One that only looks at something is yours when you want it, and the row says who has it too.
        context.setScreen { null }
        show(context)
        ask(context)
        context.input.pressKey(InputConstants.KEY_L)
        context.waitTicks(2)
        check(key() == "key.keyboard.l") { "it did not take L but ${key()}" }
        Fits.all(context).let { check("Also: Advancements" in it) { "nothing about the other: $it" } }
        run(context, "storage key key.keyboard.c")
        Fits.all(context).let { check("Zoom key (Zoom)" in it) { "nothing about the zoom: $it" } }
        run(context, "storage key reset")
        context.setScreen { null }
        context.waitTicks(2)
    }

    private fun commands(context: ClientGameTestContext) {
        for (line in listOf("storage key key.keyboard.s", "hotkey add s /craft", "hotkey add alt+space /craft")) {
            val answer = run(context, line)
            check(answer.startsWith("§c") && "in the game" in answer) { "$line: $answer" }
        }
        // It acts only while a menu is open, where nobody walks.
        val answer = run(context, "wiki key key.keyboard.s")
        check(!answer.startsWith("§c")) { answer }
        run(context, "wiki key reset")
    }

    private fun screen(context: ClientGameTestContext) =
        context.computeOnClient<String?, RuntimeException> {
            it.gui
                .screen()
                ?.javaClass
                ?.simpleName
        }

    private fun change(context: ClientGameTestContext, mapping: (Options) -> KeyMapping, key: Int) =
        context.runOnClient<RuntimeException> {
            mapping(it.options).setKey(InputConstants.Type.KEYBOARD.getOrCreate(key))
            KeyMapping.resetMapping()
        }

    private fun press(context: ClientGameTestContext, key: Int) {
        context.setScreen { null }
        context.waitTicks(2)
        context.input.pressKey(key)
        context.waitTicks(6)
    }

    /** What a file from before says stays there, and does nothing. */
    private fun walking(context: ClientGameTestContext) {
        fun write(key: String) {
            val json = JsonParser.parseString(file.readText()).asJsonObject
            json.addProperty("storage.key", key)
            file.writeText(json.toString())
            waitFor(context) { "§a$key" in run(context, "storage key") }
        }

        fun told() = context
            .computeOnClient<List<String>, RuntimeException> { ChatBox.all.map { it.string } }
            .count { "Storage key" in it && "Walk Backwards" in it }
        write("key.keyboard.s")
        press(context, InputConstants.KEY_S)
        check(screen(context) == null) { "walking back opened ${screen(context)}" }
        context.waitTicks(100)
        check(told() == 1) { "the chat says it ${told()} times" }
        check(key() == "key.keyboard.s") { "the file says ${key()} now" }

        write("key.mouse.left")
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(6)
        check(screen(context) == null) { "a hit opened ${screen(context)}" }

        // It works, until the game gets the same key in its controls, and again after that.
        write("key.keyboard.n")
        press(context, InputConstants.KEY_N)
        check(screen(context) != null) { "a free key opened nothing" }
        change(context, { it.keyDown }, InputConstants.KEY_N)
        press(context, InputConstants.KEY_N)
        check(screen(context) == null) { "the new key to walk back opened ${screen(context)}" }
        change(context, { it.keyDown }, InputConstants.KEY_S)
        press(context, InputConstants.KEY_N)
        check(screen(context) != null) { "a free key opened nothing" }
        context.setScreen { null }
        run(context, "storage key reset")
    }

    private fun pictures(context: ClientGameTestContext) {
        for ((name, window) in SIZES) {
            val (width, height, scale) = window
            context.input.resizeWindow(width, height)
            context.runOnClient<RuntimeException> { it.options.guiScale().set(scale) }
            show(context)
            ask(context)
            context.input.pressKey(InputConstants.KEY_S)
            context.waitTicks(3)
            context.shot("key-refused-$name")
        }
        context.setScreen { null }
        Fits.checkScreens()
    }
}
