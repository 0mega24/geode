package dev.omega24.geode.ui

import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.HudPositions
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.math.ceil

/** Where a dragged part is, with the lines that hold it, and where it stands when you let go; null without room. */
class HudTarget(val snap: HudPositions.Snap, val land: ScreenRectangle?)

/**
 * Where the mouse took a part, and where that and all [others] stood then. A column can change while you drag, and
 * makes room for what you drop.
 */
class HudGrip(
    val x: Double,
    val y: Double,
    private val rect: ScreenRectangle,
    private val others: List<ScreenRectangle>,
) {
    /** For the [part] that you see as [seen] now. Where its own size has no room it stays as small as it is. */
    fun target(part: HudPart, seen: ScreenRectangle, drag: Pair<Double, Double>, isSnapping: Boolean): HudTarget {
        val window = Minecraft.getInstance().window
        val area = Hud.area(window.guiScaledWidth, window.guiScaledHeight)
        val limit = Hud.limit(window.guiScaledWidth, window.guiScaledHeight)
        val size = placedSize(part, seen)
        val x = within(rect.left() + drag.first.toInt(), seen.width(), size.width(), area.right())
        val y = within(rect.top() + drag.second.toInt(), seen.height(), size.height(), area.bottom())
        val snap = if (isSnapping) {
            HudPositions.snap(ScreenRectangle(x, y, size.width(), size.height()), others, area)
        } else {
            HudPositions.Snap(x, y, null, null)
        }
        val at = ScreenRectangle(snap.x, snap.y, size.width(), size.height())
        val land = HudPositions.beside(at, others, limit) ?: HudPositions.beside(at.sized(seen), others, limit)
        return HudTarget(snap, land)
    }
}

/**
 * The size of [part] once you put it somewhere. A full column makes it smaller than that, so with the size that it has
 * there, [seen], it would grow away from where you dropped it.
 */
fun placedSize(part: HudPart, seen: ScreenRectangle): ScreenRectangle {
    if (!part.visible) return seen
    val (form, isPlaced) = part.form to part.isPlaced
    part.form = 0
    part.isPlaced = true
    val scale = part.layout.scale(Minecraft.getInstance().window.guiScale)
    val width = ceil(part.fullWidth * scale).toInt()
    val height = ceil(part.fullHeight * scale).toInt()
    part.form = form
    part.isPlaced = isPlaced
    return ScreenRectangle(seen.left(), seen.top(), width, height)
}

/** Where something starts that you hold at [at]: when it ends before [end] as [seen], it does so with its own [size]. */
private fun within(at: Int, seen: Int, size: Int, end: Int) = if (at + seen <= end) minOf(at, end - size) else at

internal fun ScreenRectangle.sized(other: ScreenRectangle) =
    ScreenRectangle(left(), top(), other.width(), other.height())
