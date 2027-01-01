package dev.omega24.geode.ui.options

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Setting
import dev.omega24.geode.game.Keys
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.short
import net.minecraft.client.Minecraft
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

/** The key of a setting: you click it and press the new one. Below stands why a key does nothing, or who else has it. */
internal class KeyPicker {
    /** What gets the next key; [row] is its place when the setting is a list. */
    private class Waiting(val setting: Setting<*>, val row: Int, val take: (String) -> Unit)

    private var waiting: Waiting? = null

    /** The setting that you pressed a key for that it cannot have, and why. */
    private var refused: Pair<Setting<*>, String>? = null

    /** This very click was the key of [refused], so the button below the mouse does not ask for one again. */
    private var isKey = false

    fun isWaiting(setting: Setting<*>, row: Int = 0) = waiting?.let { it.setting === setting && it.row == row } == true

    /** The next key goes to [take], for the [row] of a list; none at all when you press Escape. */
    fun waitFor(setting: Setting<*>, row: Int, take: (String) -> Unit) {
        waiting = Waiting(setting, row, take)
    }

    fun stopWaiting() {
        waiting = null
    }

    private fun want(setting: Setting<*>) {
        if (isKey && refused?.first === setting) return
        refused = null
        waitFor(setting, 0) { key ->
            refused = Keys.refusal(setting.kind, key)?.let { setting to it }
            if (refused == null) setting.set(key)
        }
    }

    /** What stands below a key: why it does nothing, or who else has it. */
    private fun note(setting: Setting<*>): String {
        if (setting.kind !is Kind.Key) return ""
        refused?.takeIf { it.first === setting }?.let { return it.second }
        Keys.refusal(setting.kind, setting.shown)?.let { return "$it, so this does nothing" }
        return Keys.others(setting).joinToString().let { if (it.isEmpty()) "" else "Also: $it" }
    }

    private fun notes(setting: Setting<*>, width: Int) = note(setting).let {
        if (it.isEmpty()) emptyList() else Minecraft.getInstance().font.split(Component.literal(it), width)
    }

    /** What the note below the key needs. */
    fun below(setting: Setting<*>, width: Int) = notes(setting, width).size * 10

    fun Canvas.key(clicks: Clickable, setting: Setting<*>, kind: Kind.Key, place: OptionPlace) {
        val name = when {
            isWaiting(setting) -> WAITS
            setting.shown.isEmpty() -> "none"
            else -> InputConstants.getKey(setting.shown).displayName.string
        }
        val shown = font.short(name, WIDTH - 8)
        with(clicks) {
            button(shown, place.right - WIDTH, place.line + 1, WIDTH, 14, isWaiting(setting)) { want(setting) }
        }
        val isWrong = refused?.first === setting || Keys.refusal(kind, setting.shown) != null
        notes(setting, place.width).forEachIndexed { i, part ->
            text(part, place.x, place.line + OptionList.LINE + 10 * i, if (isWrong) Theme.red else Theme.quiet)
        }
    }

    /** Escape takes the key away. True when a setting waited for one. */
    fun keyPressed(event: KeyEvent): Boolean {
        val one = waiting ?: return false
        waiting = null
        one.take(if (event.isEscape) "" else InputConstants.getKey(event).name)
        return true
    }

    /** A button of the mouse can be the key; the left one is needed to click here. */
    fun mouseClicked(event: MouseButtonEvent): Boolean {
        isKey = false
        val one = waiting ?: return false
        val isLeft = event.button() == InputConstants.MOUSE_BUTTON_LEFT
        val button = InputConstants.Type.MOUSE
            .getOrCreate(event.button())
            .name
        if (isLeft && Keys.refusal(one.setting.kind, button) == null) return false
        waiting = null
        one.take(button)
        isKey = isLeft
        return !isLeft
    }

    companion object {
        const val WIDTH = 78
        const val WAITS = "press a key"
    }
}
