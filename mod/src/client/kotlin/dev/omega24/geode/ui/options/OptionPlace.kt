package dev.omega24.geode.ui.options

/** Where a setting stands: its name at [y], its control at [line], and what belongs below both at [below]. */
internal class OptionPlace(val x: Int, val y: Int, val width: Int, val line: Int, val below: Int) {
    val right get() = x + width
}
