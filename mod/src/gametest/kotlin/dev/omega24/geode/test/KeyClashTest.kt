package dev.omega24.geode.test

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.configDir
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.KeyMapping
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** A key that you walk or fight with is never one of ours: a screen that opens then can kill you. */
class KeyClashTest : FabricClientGameTest {
    private val file = configDir.resolve("settings.json")

    private lateinit var context: ClientGameTestContext

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use { world ->
            FakeSkyBlock(context, world).sidebar(" §7⏣ §bGreat Ice Wall", PURSE, BITS)
            context.window(1920, 1056, 3)
            defaults()
            settings()
            others()
            commands()
            walking()
            changed()
            pictures()
        }
        context.window(1920, 1056, 3)
    }

    private fun run(line: String) = context.on { Commands.run(line) }

    /** The file comes with the first change. */
    private fun all() = if (file.exists()) JsonParser.parseString(file.readText()).asJsonObject else JsonObject()

    private fun saved() = all()["storage.key"]?.asString

    private fun show() {
        context.setScreen { null }
        context.on { SettingsScreen.show("storage.key") }
        context.setScreen(::SettingsScreen)
        context.settle()
    }

    private fun press(key: InputConstants.Key) {
        if (key.type == InputConstants.Type.MOUSE) {
            context.input.pressMouse(key.value)
        } else {
            context.input.pressKey(key.value)
        }
        context.settle()
    }

    /** A click on "none" at the storage key, then the key that you want for it. */
    private fun choose(key: InputConstants.Key) {
        val (x, y) = Fits.find(context, "none")
        context.input.setCursorPos(x, y)
        press(LEFT)
        press(key)
    }

    /** No key of ours starts two things as it comes. In a menu all of them may count, but for those of the world alone. */
    private fun defaults() {
        val keys = Modules
            .all()
            .flatMap { it.settings }
            .filter { it.kind is Kind.Key && it.default != "" && it.key !in ONLY_WORLD }
        check(keys.isNotEmpty()) { "no keys to look at" }
        val twice = keys.groupBy { it.default }.values.filter { it.size > 1 }
        check(twice.isEmpty()) { "one press starts both: ${twice.map { all -> all.map { it.key } }}" }
    }

    /** Each control of the game in the settings: it is not taken, and the row says what the game does with it. */
    private fun settings() {
        show()
        for ((key, control) in CONTROLS) {
            choose(key)
            check(saved() == null) { "it took ${saved()}" }
            val said = Fits.all(context)
            check("is bound to \"$control\"" in said) { "nothing about $control: $said" }
        }
    }

    /** A key that only looks at something is yours when you want it, and the row says who has it too. */
    private fun others() {
        show()
        choose(keyboard(InputConstants.KEY_L))
        check(saved() == "key.keyboard.l") { "it did not take L but ${saved()}" }
        Fits.all(context).let { check("Also: Advancements" in it) { "nothing about the other: $it" } }
        context.command("storage key key.keyboard.c")
        val zoom = "Zoom key (World and camera: Camera and zoom)"
        Fits.all(context).let { check(zoom in it) { "nothing about the zoom: $it" } }
        context.command("storage key reset")
        context.setScreen { null }
    }

    private fun commands() {
        for (line in listOf("storage key key.keyboard.s", "hotkey add s /craft", "hotkey add alt+space /craft")) {
            val answer = run(line)
            check(answer.startsWith("§c") && "is bound to" in answer) { "$line: $answer" }
        }
        // It acts only while a menu is open, where nobody walks.
        listOf("wiki key key.keyboard.s", "wiki key reset").forEach(context::command)
    }

    /** What the settings of before say stays there. */
    private fun write(key: String) {
        val json = all()
        json.addProperty("storage.key", key)
        file.writeText(json.toString())
        waitFor(context, { "the storage key is ${run("storage key")}" }) { "§a$key" in run("storage key") }
    }

    /** The storage, if [key] opens it while you walk. The inventory and the chat still open with their own keys. */
    private fun opens(key: InputConstants.Key): String? {
        context.setScreen { null }
        press(key)
        return context
            .on {
                it.gui
                    .screen()
                    ?.javaClass
                    ?.name
            }?.takeIf { it.startsWith("dev.omega24.geode.module.storage") }
            .also { context.setScreen { null } }
    }

    private fun told() = ChatBox.all.count { "Storage key" in it.string && "Walk Backward" in it.string }

    /** Each control of the game as the storage key, as in a file from before: it does nothing. The chat says it once. */
    private fun walking() {
        write("key.keyboard.s")
        waitFor(context, { "the chat says it ${told()} times" }) { told() == 1 }
        val setting = Modules.all().flatMap { it.settings }.first { it.key == "storage.key" }
        for ((key, control) in CONTROLS) {
            context.on { check(setting.set(key.name)) }
            opens(key).let { check(it == null) { "$control opened $it" } }
        }
        write("key.keyboard.s")
        opens(keyboard(InputConstants.KEY_S)).let { check(it == null) { "walking back opened $it" } }
        context.on { check(told() == 1) { "the chat says it ${told()} times" } }
        check(saved() == "key.keyboard.s") { "the file says ${saved()} now" }
    }

    /** It works until the game gets the same key in its controls, and again after that. */
    private fun changed() {
        val free = keyboard(InputConstants.KEY_N)

        fun back(key: InputConstants.Key) = context.on {
            it.options.keyDown.setKey(key)
            KeyMapping.resetMapping()
        }
        write(free.name)
        check(opens(free) != null) { "a free key opened nothing" }
        back(free)
        opens(free).let { check(it == null) { "the new key to walk back opened $it" } }
        back(keyboard(InputConstants.KEY_S))
        check(opens(free) != null) { "the key is free again and opened nothing" }
        context.command("storage key reset")
    }

    private fun pictures() {
        for ((name, window) in SIZES) {
            val (width, height, scale) = window
            context.window(width, height, scale)
            show()
            choose(keyboard(InputConstants.KEY_S))
            context.shot("key-refused-$name")
        }
        context.setScreen { null }
        Fits.checkScreens()
    }

    private companion object {
        /** The zoom ends where a menu opens, so the recipes can have its key there. */
        val ONLY_WORLD = setOf("zoom.key")

        fun keyboard(key: Int): InputConstants.Key = InputConstants.Type.KEYBOARD.getOrCreate(key)

        val LEFT: InputConstants.Key = InputConstants.Type.MOUSE.getOrCreate(InputConstants.MOUSE_BUTTON_LEFT)

        /** All that you walk and fight with, and what the game calls it. */
        val CONTROLS = listOf(
            keyboard(InputConstants.KEY_W) to "Walk Forward",
            keyboard(InputConstants.KEY_S) to "Walk Backward",
            keyboard(InputConstants.KEY_A) to "Strafe Left",
            keyboard(InputConstants.KEY_D) to "Strafe Right",
            keyboard(InputConstants.KEY_SPACE) to "Jump",
            keyboard(InputConstants.KEY_LSHIFT) to "Sneak",
            keyboard(InputConstants.KEY_LCONTROL) to "Sprint",
            LEFT to "Attack/Destroy",
            InputConstants.Type.MOUSE.getOrCreate(InputConstants.MOUSE_BUTTON_RIGHT) to "Use Item/Place Block",
            keyboard(InputConstants.KEY_Q) to "Drop Selected Item",
            keyboard(InputConstants.KEY_F) to "Swap Item With Off Hand",
            keyboard(InputConstants.KEY_E) to "Open/Close Inventory",
            keyboard(InputConstants.KEY_T) to "Open Chat",
        ) + (1..9).map { keyboard(InputConstants.KEY_1 + it - 1) to "Hotbar Slot $it" }
    }
}
