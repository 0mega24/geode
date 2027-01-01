package dev.omega24.geode.ui.options

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Setting
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.components.ColorWheel
import dev.omega24.geode.ui.components.WheelColor

/** The color of a setting in its row, and the wheel for it below. */
internal class ColorPicker {
    private val wheel = ColorWheel()

    /** The setting that it is open for. */
    var setting: Setting<*>? = null
        private set
    val box get() = wheel.box

    private fun toggle(setting: Setting<*>) {
        this.setting = if (this.setting === setting) null else setting
        release()
    }

    fun close() {
        setting = null
        release()
    }

    fun release() = wheel.release()

    /** True when it had the keyboard. */
    fun stopWriting() = wheel.stopWriting()

    /** The color as it looks and its name; the wheel opens below. */
    fun Canvas.tint(clicks: Clickable, setting: Setting<*>, place: OptionPlace) {
        val now = setting.now()
        val left = place.right - STEPPER
        val isOpen = this@ColorPicker.setting === setting
        with(clicks) { button(now, left, place.line + 1, STEPPER, 14, isOpen) { toggle(setting) } }
        Theme.named(now)?.let { spot(left + 3, place.line + 4, 8, 8, it) }
        if (!isOpen) return
        val color = WheelColor(setting::now, (setting.control as Kind.Tint).usual) { setting.set(it) }
        with(wheel) { wheel(color, clicks, place.x + FoldedRows.INSIDE, place.line + OptionList.LINE + 3) }
    }
}
