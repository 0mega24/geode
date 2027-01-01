package dev.omega24.geode.hud

import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.math.ceil

/** One frame of the HUD: what it is drawn with and what is open. It draws each part at the place that it gets. */
internal class HudFrame(val canvas: Canvas, val isInMenu: Boolean, val isCovered: Boolean) {
    val width = canvas.graphics.guiWidth()
    val height = canvas.graphics.guiHeight()

    /** In a menu the middle is not ours, so all parts are in their columns then, also those that you placed. */
    val zones = if (isInMenu) Hud.parts else Hud.columns

    /** Whether something does not stand where it stood in the last frame. */
    var isMoved = false

    /** So many pixels of [part] in those of the screen. */
    fun size(part: HudPart, length: Int) = ceil(length * part.layout.scale(canvas.guiScale)).toInt()

    fun draw(entry: PlacedPart, at: ScreenRectangle, scale: Float = entry.scale) {
        val part = entry.part
        Hud.drawn[part] = at
        if (part is GamePart) part.at = at
        part.room = if (at.height() < entry.height) (at.height() / scale).toInt() else Int.MAX_VALUE
        if (!EditedHud.shows(entry)) return
        if (!EditedHud.isUnderPanel(part, at)) {
            canvas.graphics.clip(EditedHud.besidePanel(at)) { draw(entry, part, at, scale) }
        }
        Hud.seen?.invoke(part)
    }

    private fun draw(entry: PlacedPart, part: HudPart, at: ScreenRectangle, scale: Float) {
        val lifted = EditedHud.liftedWith(part)
        val pulse = if (part.holdsItems) GameHud.pulse else null
        val x = at.left() + (lifted?.x ?: 0) + (pulse?.right ?: 0f)
        val y = at.top() + (lifted?.y ?: 0)
        canvas.at(x, y.toFloat(), scale) {
            entry.sample?.let { canvas.sample(part, it) } ?: canvas.part(part)
            pulse?.draw(canvas, part.fullWidth, part.fullHeight)
        }
    }
}
