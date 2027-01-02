package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Modules
import dev.omega24.geode.ui.DropDown
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents
import net.minecraft.client.input.KeyEvent

/** The list that opens on a choice with more than three: the mouse, the wheel and the keys, at each size of the window. */
class DropDownTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use {
            listOf("highlights on", "sounds on").forEach(context::command)
            context.command("highlights names zealot aqua, ghost #FF88CC, bruiser red")
            context.command("sounds muted entity.phantom, block.anvil.land 30%")
            for ((name, size) in SIZES) {
                val (width, height, scale) = size
                context.window(width, height, scale)
                pictures(name)
            }
            context.window(1920, 1056, 3)
            mouse()
            keys()
            letters()
            rows()
            context.setScreen { null }
        }
    }

    private fun pictures(size: String) {
        for (key in listOf("sounds.muted", "highlights.names", DYE, FADE, COLORS)) {
            open(key)
            context.takeScreenshot("drop-$key-$size")
        }
        for ((key, now, last) in listOf(
            Triple(FADE, "one color", "white"),
            Triple(COLORS, "dark", ""),
            Triple(DYE, "pink", "black"),
        )) {
            context.command("${key.replace('.', ' ')} reset")
            open(key)
            click(now)
            context.takeScreenshot("drop-$key-$size-open")
            check(isOpen()) { "$size: a click on $key opens nothing" }
            key(InputConstants.KEY_UP)
            context.takeScreenshot("drop-$key-$size-end")
            if (last.isNotEmpty()) Fits.find(context, last)
            press(InputConstants.KEY_ESCAPE)
            check(!isOpen() && isSettings()) { "$size: Escape closes more or less than the list" }
        }
    }

    /** A click beside the list only closes it, and the wheel over the closed one turns the page and not the choice. */
    private fun mouse() {
        context.command("theme fade pink")
        open(FADE)
        click("pink")
        click("Done")
        check(!isOpen() && isSettings()) { "a click beside the list reached what is below" }
        val at = Fits.find(context, "pink")
        context.input.setCursorPos(at.first, at.second)
        context.input.scroll(-1.0)
        context.settle()
        same("pink", FADE)
        open(FADE)
        click("pink")
        click("gold")
        same("gold", FADE)
        check(!isOpen()) { "the list stays open after a pick" }
    }

    /** From twelve on there is a field to search in. */
    private fun keys() {
        context.command("highlights blockColor pink")
        open(DYE)
        click("pink")
        context.input.typeChars("gre")
        context.settle()
        context.takeScreenshot("drop-search")
        press(InputConstants.KEY_RETURN)
        same("green", DYE)
    }

    /** A short list has no search: a letter goes to the next one that begins with it. */
    private fun letters() {
        context.command("theme motion fast")
        open(MOTION)
        click("fast")
        key(InputConstants.KEY_S, 's'.code)
        press(InputConstants.KEY_RETURN)
        same("slow", MOTION)
        click("slow")
        press(InputConstants.KEY_DOWN)
        press(InputConstants.KEY_RETURN)
        same("off", MOTION)
    }

    /** The colour of one row of a list. */
    private fun rows() {
        open("highlights.names")
        click("aqua")
        context.takeScreenshot("drop-row")
        click("gold")
        same("zealot gold, ghost #FF88CC, bruiser red", "highlights.names")
    }

    private fun open(key: String) {
        context.on { SettingsScreen.show(key) }
        context.setScreen(::SettingsScreen)
        context.settle()
    }

    private fun click(words: String) {
        val (x, y) = Fits.find(context, words)
        context.input.setCursorPos(x, y)
        context.settle()
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
    }

    private fun press(key: Int) {
        context.input.pressKey(key)
        context.settle()
    }

    /** The keys of a test have no letter of the keyboard, so this one goes to the screen by itself. */
    private fun key(key: Int, letter: Int = key) {
        context.on {
            val screen = checkNotNull(it.gui.screen())
            val event = KeyEvent(key, letter, 0)
            check(!ScreenKeyboardEvents.allowKeyPress(screen).invoker().allowKeyPress(screen, event)) {
                "the screen below an open list gets a key"
            }
        }
        context.settle()
    }

    private fun isOpen() = context.on { DropDown.isOpen }

    private fun isSettings() = context.on { it.gui.screen() is SettingsScreen }

    private fun same(wanted: String, key: String) {
        val now = context.on {
            Modules
                .all()
                .flatMap { it.settings }
                .first { it.key == key }
                .shown
        }
        check(now == wanted) { "$key is $now and not $wanted" }
    }

    private companion object {
        const val FADE = "theme.fade"
        const val MOTION = "theme.motion"
        const val DYE = "highlights.blockColor"
        const val COLORS = "theme.colors"
        val SIZES = mapOf(
            "6" to Triple(3840, 2109, 6),
            "3" to Triple(1920, 1056, 3),
            "small" to Triple(854, 480, 2),
        )
    }
}
