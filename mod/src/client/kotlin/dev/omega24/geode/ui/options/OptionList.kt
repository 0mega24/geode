package dev.omega24.geode.ui.options

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Setting
import dev.omega24.geode.core.SettingPlaces
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.components.ColorWheel
import dev.omega24.geode.ui.toggle
import net.minecraft.client.Minecraft
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

/**
 * Settings below each other, each with the control that fits it. Two screens show them. [picked] runs what an open list
 * changes, as that comes after the click on the screen.
 */
class OptionList(private val picked: (change: () -> Unit) -> Unit = { it() }) {
    private val font = Minecraft.getInstance().font
    private val picker = ColorPicker()
    private val keys = KeyPicker()
    private val fold = FoldedRows()
    private val rows = RowList(keys, picked)

    /** Whether you write in a cell or in the hex of a colour; then [writes] has the keyboard. */
    val isWriting get() = rows.isWriting || picker.box.isFocused

    /** What has the keyboard while [isWriting]. */
    val writes get() = if (picker.box.isFocused) picker.box else rows.field

    /** The setting whose color wheel is open. */
    val picks get() = picker.setting

    /** Whether a row follows the mouse now. */
    val isMoving get() = rows.isMoving

    /** Whether the value goes on its own line below the name, because there is no room for both. */
    private fun isTall(setting: Setting<*>, width: Int): Boolean {
        val room = width - font.width(SettingPlaces.title(setting)) - APART
        return when (val kind = setting.control) {
            is Kind.Text -> true
            is Kind.Choice -> choiceWidth(kind, width) > room
            is Kind.Number, is Kind.Tint -> STEPPER > room
            is Kind.Key -> KeyPicker.WIDTH > room
            is Kind.Fold -> FoldedRows.WIDTH > room
            Kind.Switch, is Kind.Order, is Kind.Own<*>, is ListSetting -> false
        }
    }

    fun height(settings: List<Setting<*>>, width: Int): Int = settings.sumOf { height(it, width) }

    private fun height(setting: Setting<*>, width: Int): Int {
        val control = if (isTall(setting, width)) 2 * LINE else LINE
        val opened = rows.height(setting) ?: inside(setting, width)
        val wheel = if (picker.setting === setting) ColorWheel.SIZE + Space.NEAR + Space.APART else 0
        return control + opened + below(setting, width) + keys.below(setting, width) + wheel
    }

    private fun inside(setting: Setting<*>, width: Int): Int {
        val rows = fold.inside(setting)
        return if (rows.isEmpty()) 0 else LINE + height(rows, width - FoldedRows.INSIDE)
    }

    /** The name beside its switch or its Reset; in a narrow page it goes on below. */
    private fun title(setting: Setting<*>, width: Int) = font.split(
        Component.literal(SettingPlaces.title(setting)),
        when {
            setting.control is Kind.Switch -> width - 24 - APART
            rows.canReset(setting) -> width - RowList.RESET - APART
            else -> width
        },
    )

    /** What the further lines of the name need. */
    private fun below(setting: Setting<*>, width: Int) = (title(setting, width).size - 1) * 10

    /** Only these [settings] are on the screen now. What you did with another one ends. */
    fun keep(settings: List<Setting<*>>) {
        fun isGone(setting: Setting<*>?) =
            settings.none { it === setting || fold.inside(it).any { row -> row === setting } }
        if (isGone(picker.setting)) {
            picker.stopWriting()
            picker.close()
        }
        rows.keep(::isGone)
    }

    fun Canvas.draw(clicks: Clickable, settings: List<Setting<*>>, x: Int, top: Int, width: Int) {
        var y = top
        for (setting in settings) {
            val control = y + below(setting, width) + LINE
            val line = if (isTall(setting, width)) control - 2 else y
            option(clicks, setting, OptionPlace(x, y, width, line, control))
            y += height(setting, width)
        }
    }

    /** What you changed is brighter than what is as Geode came. */
    private fun Canvas.option(clicks: Clickable, setting: Setting<*>, place: OptionPlace) {
        val color = if (setting.isChanged) Theme.text else Theme.quiet
        title(setting, place.width).forEachIndexed { i, part -> text(part, place.x, place.y + 4 + 10 * i, color) }
        when (val kind = setting.control) {
            is Kind.Switch -> switch(clicks, setting, place)
            is Kind.Own<*> -> error("you set ${setting.key} with what it can hold")
            is Kind.Fold -> opened(clicks, setting, kind, place)
            is Kind.Choice -> choice(clicks, setting, kind, place) { picked { setting.set(it) } }
            is Kind.Number -> number(clicks, setting, kind, place)
            is Kind.Tint -> with(picker) { tint(clicks, setting, place) }
            is Kind.Order -> with(rows) { order(clicks, setting, kind, place) }
            is ListSetting -> with(rows) { list(clicks, setting, kind, place) }
            is Kind.Key -> with(keys) { key(clicks, setting, kind, place) }
            is Kind.Text -> chatText(clicks, setting, place)
        }
    }

    private fun Canvas.switch(clicks: Clickable, setting: Setting<*>, place: OptionPlace) {
        val isOn = setting.now() == "on"
        toggle(place.right - 20, place.y + 4, isOn)
        clicks.spot(place.x, place.y, place.width, place.below - place.y) { setting.set(if (isOn) "off" else "on") }
    }

    private fun Canvas.opened(clicks: Clickable, setting: Setting<*>, kind: Kind.Fold, place: OptionPlace) {
        with(fold) { fold(clicks, setting, kind, place) }
        val width = place.width - FoldedRows.INSIDE
        draw(clicks, fold.inside(setting), place.x + FoldedRows.INSIDE, place.line + 2 * LINE, width)
    }

    /** True when a setting waited for the key, a cell is open, or a row that you picked went up or down. */
    fun keyPressed(event: KeyEvent) = when {
        rows.isWriting -> rows.keyPressed(event)
        picker.box.isFocused -> (event.isEscape || event.isConfirmation) && picker.stopWriting()
        else -> keys.keyPressed(event) || rows.keyPressed(event)
    }

    fun stopWriting() {
        rows.stopWriting()
    }

    fun mouseReleased() {
        rows.release()
        picker.release()
    }

    fun mouseClicked(event: MouseButtonEvent): Boolean {
        picker.stopWriting()
        rows.mouseClicked(event)
        return keys.mouseClicked(event)
    }

    companion object {
        const val LINE = 16
        private const val APART = 8
    }
}
