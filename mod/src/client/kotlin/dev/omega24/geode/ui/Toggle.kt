package dev.omega24.geode.ui

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.darker

/** A switch, 20 wide and 8 high. */
fun Canvas.toggle(x: Int, y: Int, on: Boolean) {
    fill(x, y + 2, 20, 4, if (on) Theme.defense else Theme.meter)
    fill(x + 1, y + 3, 18, 1, if (on) Theme.green else Theme.dark)
    val knob = if (on) x + 12 else x
    fill(knob, y, 8, 8, if (on) Theme.selectedTop else Theme.dark)
    fill(knob + 3, y + 3, 2, 2, if (on) Theme.defense else darker(Theme.dark))
}
