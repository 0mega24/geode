package dev.omega24.geode.ui

import dev.omega24.geode.hud.EditedHud
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.HudPosition
import dev.omega24.geode.hud.HudPositions
import dev.omega24.geode.hud.Layout
import dev.omega24.geode.hud.Zone
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.input.MouseButtonEvent

/** The parts that you chose in the Move HUD screen, and what the mouse and the keys do with all of them. */
class PartsInHand(private val steps: EditorSteps) {
    var all = emptyList<HudPart>()

    /** The panel is about this one. */
    val chosen get() = all.firstOrNull()

    /** Where the mouse took hold of them; null when it did not. */
    private var grip: HudGrip? = null

    /** The corner that you pull, and the size that its part had then. */
    private var corner: Pair<CornerGrip, Float>? = null

    /** How far they were dragged; null while the mouse is up. */
    private var dragged: Pair<Double, Double>? = null
    val isPulling get() = corner != null
    val isDragged get() = dragged != null
    val isHeld get() = grip != null || corner != null
    val canMove get() = chosen != null && chosen?.zone != Zone.STRIP && !isDragged
    private val game = Minecraft.getInstance()
    private val area get() = Hud.area(game.window.guiScaledWidth, game.window.guiScaledHeight)
    private val limit get() = Hud.limit(game.window.guiScaledWidth, game.window.guiScaledHeight)
    private val others get() = Hud.taken
        .filterKeys { it !in all }
        .values
        .toList()

    /** Those with [part], or without it when it is one of them. */
    fun with(part: HudPart) = if (part in all) all - part else all + part

    /** Only a drag that starts on one of them moves them. */
    fun take(event: MouseButtonEvent, isOnPanel: Boolean) {
        val rects = rects().orEmpty()
        val isOn = rects.any { it.containsPoint(event.x().toInt(), event.y().toInt()) }
        val ofGame = Hud.drawn
            .filterKeys { it.isOfGame && it !in all }
            .values
            .toList()
        grip = if (isOn && !isOnPanel) HudGrip(event.x(), event.y(), rects, others, ofGame) else null
    }

    fun takesCorner(event: MouseButtonEvent): Boolean {
        val part = all.singleOrNull()?.takeIf { it.zone != Zone.STRIP } ?: return false
        val grip = seen(part)?.let { CornerGrip.at(it, event.x(), event.y()) } ?: return false
        corner = grip to part.layout.scale(game.window.guiScale)
        return true
    }

    fun drag(event: MouseButtonEvent) {
        if (corner != null) return pull(event.x(), event.y())
        grip?.let { dragged = event.x() - it.x to event.y() - it.y }
    }

    private fun pull(x: Double, y: Double) {
        val (grip, scale) = corner ?: return
        val part = chosen ?: return
        val layout = part.layout
        val size = grip.size(x, y, scale, Layout.SIZES.associateWith { layout.scale(game.window.guiScale, it) })
        if (size == layout.look.size) return
        layout.size.set(size)
        val rect = seen(part)
        if (layout.free != null && rect != null) put(part, grip.land(placedSize(part, rect)))
    }

    /** Where they go while you drag them. */
    fun target(): HudTarget? {
        val drag = dragged ?: return null
        val seen = box(rects() ?: return null)
        val size = all.singleOrNull()?.let { placedSize(it, seen) } ?: seen
        val isFree = game.hasAltDown()
        val holds = HudGrip.Holds(EditorKeys.hasLines && !isFree, EditorKeys.hasGrid && !isFree)
        return grip?.target(seen, size, drag, holds)
    }

    fun lifted(target: HudTarget): EditedHud.Lifted? {
        val box = box(rects() ?: return null)
        return EditedHud.Lifted(all, target.snap.x - box.left(), target.snap.y - box.top())
    }

    /** Lets go of all; false when you dragged them to where they have no room. */
    fun drop(): Boolean {
        val land = target()?.land
        dragged = null
        corner = null
        grip = null
        val rects = rects()
        if (land == null || rects == null) return false
        if (rects.size == 1) {
            put(all[0], land)
        } else {
            val box = box(rects)
            move(rects, rects.map { it.moved(land.left() - box.left(), land.top() - box.top()) })
        }
        return true
    }

    /** By up to so [many] pixels; they stop at the edge and before another part. */
    fun nudge(x: Int, y: Int, many: Int) {
        val rects = rects() ?: return
        val (limit, others) = limit to others
        val to = (many downTo 1)
            .map { by -> rects.map { it.moved(x * by, y * by) } }
            .firstOrNull { all -> all.all { limit.encompasses(it) && others.none(it::overlaps) } }
            // A part in the strip has to come out of it first.
            ?: rects
                .takeIf { it.size == 1 && !limit.encompasses(it[0]) }
                ?.let { HudPositions.beside(it[0], others, limit) }
                ?.let(::listOf)
        if (to != null) move(rects, to)
    }

    /** One size larger or smaller, for each of [parts]. */
    fun resize(parts: List<HudPart>, by: Int) = steps.change {
        for (part in parts.filter { it.zone != Zone.STRIP }) {
            val at = Layout.SIZES.indexOf(part.layout.look.size) + by
            part.layout.size.set(Layout.SIZES[at.coerceIn(Layout.SIZES.indices)])
        }
    }

    private fun move(from: List<ScreenRectangle>, to: List<ScreenRectangle>) =
        all.forEachIndexed { i, part -> put(part, to[i].sized(placedSize(part, from[i]))) }

    private fun put(part: HudPart, at: ScreenRectangle) =
        steps.change { part.layout.stand("${HudPosition.of(at, area)}") }

    /** Null when there is none, or one of them cannot be seen. */
    private fun rects(): List<ScreenRectangle>? {
        val rects = all.mapNotNull(::seen)
        return rects.takeIf { it.isNotEmpty() && it.size == all.size }
    }
}

/** Where [part] is now. The strip is as wide as the screen and does not say so. */
internal fun seen(part: HudPart): ScreenRectangle? = Hud.drawn[part]?.let {
    if (part.zone != Zone.STRIP) return@let it
    ScreenRectangle(0, it.top(), Minecraft.getInstance().window.guiScaledWidth, it.height())
}
