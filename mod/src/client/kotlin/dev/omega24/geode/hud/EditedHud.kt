package dev.omega24.geode.hud

import net.minecraft.client.gui.navigation.ScreenRectangle

/** What the Move HUD screen does to the HUD while it is open. */
object EditedHud {
    /** What you drag; [Hud.drawn] still has the places it came from. */
    class Lifted(val parts: List<HudPart>, val x: Int, val y: Int)

    var lifted: Lifted? = null

    /** Where the panel of the screen is, and the part that it is about. No other part shows under it. */
    var panel: Pair<ScreenRectangle, HudPart?>? = null

    /** The part that the screen shows the place of, although it is empty now. */
    var sample: (HudPart) -> Boolean = { false }

    /** The one kind of part that shows; null for all. The others keep their room. */
    var only: PartKind? = null

    /** What you drag, when [part] is in it. */
    internal fun liftedWith(part: HudPart) = lifted?.takeIf { part in it.parts }

    /** An empty part may have nothing to draw, or be of a kind that you do not look at. */
    internal fun shows(entry: PlacedPart) =
        (!entry.isSample || entry.sample != null) && (only == null || only == entry.part.kind)

    internal fun isUnderPanel(part: HudPart, at: ScreenRectangle) =
        panel?.let { (panel, about) -> about !== part && panel.overlaps(at) } == true

    /** The panel stands at one side of the screen and hides that end of the part that it is about. */
    internal fun besidePanel(at: ScreenRectangle) = panel?.first?.takeIf { it.overlaps(at) }?.let { over ->
        val isLeft = over.left() <= at.left()
        val from = if (isLeft) over.right() else at.left()
        val end = if (isLeft) maxOf(from, at.right()) else over.left()
        ScreenRectangle(from, at.top(), end - from, at.height())
    }
}
