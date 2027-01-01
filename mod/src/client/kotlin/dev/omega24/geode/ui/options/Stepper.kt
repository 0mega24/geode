package dev.omega24.geode.ui.options

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Setting
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.short
import net.minecraft.network.chat.Component

internal const val STEPPER = 100

/** What of a stepper is not for the value. */
internal const val STEPPER_BUTTONS = 34

/** A value between - and +. */
internal fun Canvas.stepper(
    clicks: Clickable,
    place: OptionPlace,
    shown: Component,
    wide: Int = STEPPER,
    step: (Int) -> Unit,
) =
    with(clicks) {
        button("+", place.right - 14, place.line + 1, 14, 14) { step(1) }
        text(shown, place.right - wide / 2 - font.width(shown) / 2, place.line + 4)
        button("-", place.right - wide, place.line + 1, 14, 14) { step(-1) }
    }

internal fun Canvas.stepperText(value: String, wide: Int = STEPPER): Component =
    Component.literal(font.short(value, wide - STEPPER_BUTTONS))

internal fun Canvas.number(clicks: Clickable, setting: Setting<*>, kind: Kind.Number, place: OptionPlace) {
    val now = setting.now()
    stepper(clicks, place, stepperText(now + kind.unit)) { by ->
        setting.set("${(now.toInt() + by * kind.step).coerceIn(kind.range)}")
    }
}
