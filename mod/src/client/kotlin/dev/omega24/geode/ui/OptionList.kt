package dev.omega24.geode.ui

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Setting
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.darker
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent

/** The settings of one module below each other, each with the control that fits it. Two screens show them. */
class OptionList(private val clicks: Clickable) {
    private var waitsFor: Setting<*>? = null
    private val game = Minecraft.getInstance()

    private fun widthOf(kind: Kind.Choice) = kind.choices.sumOf { game.font.width(it) + 12 }

    /** Too many to stand side by side, such as all colours: then you step through them. */
    private fun isLong(kind: Kind.Choice, width: Int) = widthOf(kind) > width

    /** Whether the value goes on its own line below the name, because there is no room for both. */
    private fun isTall(setting: Setting<*>, width: Int): Boolean {
        val room = width - game.font.width(setting.title) - APART
        return when (val kind = setting.kind) {
            is Kind.Text -> true
            is Kind.Choice -> (if (isLong(kind, width)) STEPPER else widthOf(kind)) > room
            is Kind.Number -> STEPPER > room
            is Kind.Key -> KEY > room
            else -> false
        }
    }

    fun height(settings: List<Setting<*>>, width: Int) =
        settings.sumOf { if (isTall(it, width)) 2 * LINE else LINE }

    /** Only what is wholly in [seen] is there. */
    fun draw(
        canvas: Canvas,
        module: String,
        settings: List<Setting<*>>,
        x: Int,
        top: Int,
        width: Int,
        seen: IntRange = Int.MIN_VALUE..Int.MAX_VALUE,
    ) {
        var y = top
        for (setting in settings) {
            val isTall = isTall(setting, width)
            if (y in seen && y + LINE * (if (isTall) 2 else 1) in seen) {
                with(clicks) { canvas.option(module, setting, x, y, width, if (isTall) y + LINE - 2 else y) }
            }
            y += if (isTall) 2 * LINE else LINE
        }
    }

    context(clicks: Clickable)
    private fun <T : Any> Canvas.option(module: String, setting: Setting<T>, x: Int, y: Int, width: Int, line: Int) {
        val right = x + width
        val isSwitch = setting.kind is Kind.Switch
        // What you changed is brighter than what is as Geode came.
        val room = if (isSwitch) width - 24 - APART else width
        text(font.plainSubstrByWidth(setting.title, room), x, y + 4, if (setting.isChanged) Theme.text else Theme.quiet)
        when (val kind = setting.kind) {
            is Kind.Switch -> {
                toggle(right - 20, y + 4, setting.value == true)
                clicks.spot(x, y, width, LINE) { setting.set(if (setting.value == true) "off" else "on") }
            }

            is Kind.Choice -> {
                if (isLong(kind, width)) {
                    return stepper(right, line, setting.shown) { by ->
                        setting.set(kind.choices[(kind.choices.indexOf(setting.value) + by).mod(kind.choices.size)])
                    }
                }
                var left = right
                for (choice in kind.choices.asReversed()) {
                    val wide = font.width(choice) + 10
                    left -= wide
                    with(clicks) {
                        button(choice, left, line + 1, wide, 14, setting.value == choice) { setting.set(choice) }
                    }
                    left -= 2
                }
            }

            is Kind.Number -> {
                stepper(right, line, setting.shown + kind.unit) { by ->
                    setting.set("${(setting.value as Int + by * kind.step).coerceIn(kind.range)}")
                }
            }

            is Kind.Key -> {
                val name = when {
                    waitsFor === setting -> "press a key"
                    setting.shown.isEmpty() -> "none"
                    else -> InputConstants.getKey(setting.shown).displayName.string
                }
                val shown = font.plainSubstrByWidth(name, KEY - 8)
                with(clicks) {
                    button(shown, right - KEY, line + 1, KEY, 14, waitsFor === setting) { waitsFor = setting }
                }
            }

            is Kind.Text -> {
                val value = font.plainSubstrByWidth(setting.shown.ifEmpty { "write.." }, width - 8)
                // The chat line has history, copy and paste already.
                with(clicks) {
                    button(value, x, line, width, 14) {
                        game.gui.setScreen(ChatScreen("/geode $module ${setting.name} ${setting.shown}", false))
                    }
                }
            }
        }
    }

    context(clicks: Clickable)
    private fun Canvas.stepper(right: Int, y: Int, value: String, step: (Int) -> Unit) = with(clicks) {
        val shown = font.plainSubstrByWidth(value, STEPPER - 34)
        button("+", right - 14, y + 1, 14, 14) { step(1) }
        text(shown, right - STEPPER / 2 - font.width(shown) / 2, y + 4)
        button("-", right - STEPPER, y + 1, 14, 14) { step(-1) }
    }

    /** Escape takes the key away. True when a setting waited for one. */
    fun keyPressed(event: KeyEvent): Boolean {
        val setting = waitsFor ?: return false
        waitsFor = null
        setting.set(if (event.isEscape) "" else InputConstants.getKey(event).name)
        return true
    }

    /** A button of the mouse can be the key; the left one is needed to click here. */
    fun mouseClicked(event: MouseButtonEvent): Boolean {
        val setting = waitsFor.takeIf { event.button() != InputConstants.MOUSE_BUTTON_LEFT } ?: return false
        waitsFor = null
        val button = InputConstants.Type.MOUSE.getOrCreate(event.button())
        setting.set(button.name)
        return true
    }

    companion object {
        const val LINE = 17
        private const val APART = 8
        private const val STEPPER = 100
        private const val KEY = 78
    }
}

/** A switch, 20 wide and 8 high. */
fun Canvas.toggle(x: Int, y: Int, on: Boolean) {
    fill(x, y + 2, 20, 4, if (on) Theme.defense else Theme.meter)
    fill(x + 1, y + 3, 18, 1, if (on) Theme.green else Theme.dark)
    val knob = if (on) x + 12 else x
    fill(knob, y, 8, 8, if (on) Theme.selectedTop else Theme.dark)
    fill(knob + 3, y + 3, 2, 2, if (on) Theme.defense else darker(Theme.dark))
}
