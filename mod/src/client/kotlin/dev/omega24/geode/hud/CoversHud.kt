package dev.omega24.geode.hud

/** A screen that takes the place of the HUD; only the strip stays. */
interface CoversHud {
    /** Whether it shows the HUD as a picture of its own now, with [HudDrawing.picture]. */
    val hasPicture get() = false
}
