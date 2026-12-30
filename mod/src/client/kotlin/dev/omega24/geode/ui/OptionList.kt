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
import net.minecraft.network.chat.Component

/** The settings of one module below each other, each with the control that fits it. Two screens show them. */
class OptionList(private val clicks: Clickable) {
    private var waitsFor: Setting<*>? = null

    /** The row of a list that you picked last. It follows the mouse until you let it go. */
    private class Held(val setting: Setting<*>, val id: String) {
        var isMoving = true
    }

    private var held: Held? = null

    /** Whether a row follows the mouse now. */
    val isMoving get() = held?.isMoving == true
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

    private fun height(setting: Setting<*>, width: Int) = when (val kind = setting.kind) {
        is Kind.Order -> LINE + kind.items.size * ROW + 3
        else -> if (isTall(setting, width)) 2 * LINE else LINE
    }

    /** The first of each group has its heading above it. */
    private fun headings(settings: List<Setting<*>>) = settings.mapIndexed { i, setting ->
        setting.group.takeIf { it.isNotEmpty() && it != settings.getOrNull(i - 1)?.group }
    }

    fun height(settings: List<Setting<*>>, width: Int) =
        settings.sumOf { height(it, width) } + headings(settings).count { it != null } * HEADING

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
        if (settings.none { it === held?.setting }) held = null
        var y = top
        for ((setting, heading) in settings.zip(headings(settings))) {
            if (heading != null) {
                if (y in seen && y + HEADING in seen) canvas.heading(heading, x, y, width)
                y += HEADING
            }
            val height = height(setting, width)
            if (y in seen && y + height in seen) {
                val line = if (isTall(setting, width)) y + LINE - 2 else y
                with(clicks) { canvas.option(module, setting, x, y, width, line) }
            }
            y += height
        }
    }

    private fun Canvas.heading(text: String, x: Int, y: Int, width: Int) {
        text(text, x, y + 9, Theme.title)
        fill(x, y + 19, width, 1, Theme.cardEdge)
    }

    context(clicks: Clickable)
    private fun <T : Any> Canvas.option(module: String, setting: Setting<T>, x: Int, y: Int, width: Int, line: Int) {
        val right = x + width
        val isSwitch = setting.kind is Kind.Switch
        // What you changed is brighter than what is as Geode came.
        val room = when {
            isSwitch -> width - 24 - APART
            setting.kind is Kind.Order && setting.isChanged -> width - RESET - APART
            else -> width
        }
        text(font.plainSubstrByWidth(setting.title, room), x, y + 4, if (setting.isChanged) Theme.text else Theme.quiet)
        when (val kind = setting.kind) {
            is Kind.Switch -> {
                toggle(right - 20, y + 4, setting.value == true)
                clicks.spot(x, y, width, LINE) { setting.set(if (setting.value == true) "off" else "on") }
            }

            is Kind.Choice -> {
                if (isLong(kind, width)) {
                    val shown = if (isColors(kind)) color(setting.shown) else plain(setting.shown)
                    return stepper(right, line, shown) { by ->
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
                stepper(right, line, plain(setting.shown + kind.unit)) { by ->
                    setting.set("${(setting.value as Int + by * kind.step).coerceIn(kind.range)}")
                }
            }

            is Kind.Order -> {
                if (setting.isChanged) {
                    with(clicks) { button("Reset", right - RESET, y + 1, RESET, 14) { setting.set("reset") } }
                }
                order(setting, kind, x, y + LINE, width)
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
    private fun Canvas.order(setting: Setting<*>, kind: Kind.Order, x: Int, top: Int, width: Int) {
        val own = held?.takeIf { it.setting === setting }
        if (own?.isMoving == true) move(own) { (clicks.mouseY - top).floorDiv(ROW) }
        ids(setting).forEachIndexed { i, id ->
            val y = top + i * ROW
            val isHeld = own?.id == id
            val isLit = isHeld || (!isMoving && clicks.over(x, y, width, ROW - 1))
            fill(x, y, width, ROW - 1, if (isLit) Theme.selected else Theme.slot)
            if (isHeld) fill(x, y, 1, ROW - 1, Theme.accent)
            for (line in 0..2) fill(x + 4, y + 3 + 2 * line, 6, 1, if (isLit) Theme.text else Theme.dark)
            val name = font.plainSubstrByWidth(kind.items.getValue(id), width - 16)
            text(name, x + 14, y + 2, if (isLit) Theme.text else Theme.quiet)
            clicks.spot(x, y, width, ROW) { held = Held(setting, id) }
        }
    }

    private fun ids(setting: Setting<*>) = setting.shown.split(',')

    private fun move(held: Held, to: (Int) -> Int) {
        val ids = ids(held.setting)
        val at = to(ids.indexOf(held.id)).coerceIn(ids.indices)
        held.setting.set((ids - held.id).toMutableList().apply { add(at, held.id) }.joinToString(","))
    }

    private fun Canvas.plain(value: String) = Component.literal(font.plainSubstrByWidth(value, STEPPER - 34))

    private fun isColors(kind: Kind.Choice) = kind.choices.containsAll(Theme.names)

    /** The name of a colour as it looks. What is no colour, such as `game`, stays plain, and `off` steps back. */
    private fun color(name: String): Component {
        if (name == "rainbow") {
            return name.foldIndexed(Component.empty()) { i, out, letter ->
                out.append(Component.literal("$letter").withColor(Theme.readable(Theme.rainbow(i / 7f))))
            }
        }
        val color = if (name == "off") Theme.quiet else Theme.named(name)?.let(Theme::readable) ?: Theme.text
        return Component.literal(name).withColor(color)
    }

    context(clicks: Clickable)
    private fun Canvas.stepper(right: Int, y: Int, shown: Component, step: (Int) -> Unit) = with(clicks) {
        button("+", right - 14, y + 1, 14, 14) { step(1) }
        text(shown, right - STEPPER / 2 - font.width(shown) / 2, y + 4)
        button("-", right - STEPPER, y + 1, 14, 14) { step(-1) }
    }

    /** Escape takes the key away. True when a setting waited for one, or a row that you picked went up or down. */
    fun keyPressed(event: KeyEvent): Boolean {
        val setting = waitsFor ?: return step(event)
        waitsFor = null
        setting.set(if (event.isEscape) "" else InputConstants.getKey(event).name)
        return true
    }

    private fun step(event: KeyEvent): Boolean {
        val by = when {
            event.isUp -> -1
            event.isDown -> 1
            else -> return false
        }
        move(held ?: return false) { it + by }
        return true
    }

    /** The row stays where it is now, and the keys can still move it. */
    fun mouseReleased() {
        held?.isMoving = false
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

        /** One of the rows that you can put in another order. */
        private const val ROW = 13
        private const val HEADING = 23
        private const val APART = 8
        private const val STEPPER = 100
        private const val RESET = 40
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
