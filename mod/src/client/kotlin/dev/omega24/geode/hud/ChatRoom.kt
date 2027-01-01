package dev.omega24.geode.hud

import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.gui.navigation.ScreenRectangle

/** What the parts of the HUD leave for the chat. */
object ChatRoom {
    /** Where the left column ends, from the top. */
    var leftBottom = 0
        internal set

    /** Where the lowest line of the bottom left ends, from the bottom. */
    var lowBottom = Hud.STRIP_HEIGHT
        internal set

    /** Where the chat has to end, from the left edge of the screen. */
    var right = Int.MAX_VALUE
        private set

    /** Whether it has only the room that the parts at its side leave, and that may be none. */
    var isTight = false
        private set

    /** Where the parts of the middle start, from the left: the chat and the line below it end before that. */
    internal var middleLeft = 0
        private set

    /** How far the bottom left has to stand above the bottom, where the middle leaves it no width. */
    internal var lowFloor = 0
        private set

    internal fun clear() {
        leftBottom = 0
        lowBottom = if (Hud.hasStrip) Hud.STRIP_HEIGHT else Hud.MARGIN
    }

    /** What the middle, and the hotbar and hearts of the game, leave for it: all that is beside them, else what is above. */
    internal fun besideMiddle(frame: HudFrame, entries: List<PlacedPart>) {
        val blocks = ofGame(frame) + entries.mapNotNull { block(frame, it) }
        val (low, others) = blocks.partition { it.left() - HudPositions.GAP < ENOUGH_WIDE }
        lowFloor = low.maxOfOrNull { frame.height - it.top() + HudPositions.GAP } ?: 0
        middleLeft = others.minOfOrNull { it.left() } ?: frame.width
        right = middleLeft - HudPositions.GAP
    }

    /** What the game has at the bottom itself; it gives way to nothing. */
    internal fun ofGame(frame: HudFrame) = listOfNotNull(hotbar(frame), GameHud.hearts(frame.width, frame.height))

    private fun hotbar(frame: HudFrame): ScreenRectangle? {
        if (!Hud.hasHotbar) return null
        val strip = if (Hud.hasStrip) Hud.STRIP_HEIGHT else 0
        return GameHud.block(frame.width, frame.height - strip, !VanillaHud.covers(VanillaHudElements.INFO_BAR))
    }

    /** What stands in the strip takes nothing here, and one that comes and goes keeps its side free. */
    private fun block(frame: HudFrame, entry: PlacedPart): ScreenRectangle? {
        val part = entry.part
        if (entry.isNested || frame.isCovered || !part.layout.isHere) return null
        Hud.taken[part]?.let { return it }
        val own = frame.size(part, part.fullWidth)
        if (own <= 0 || part.kind != PartKind.PASSING) return null
        return ScreenRectangle(ZoneColumns.across(frame, Zone.MIDDLE, own), frame.height, own, 0)
    }

    /** It stands between the parts that you put at its side, as low as it can. */
    internal fun betweenPlaced(screenBottom: Int) {
        isTight = false
        if (Hud.placed.isEmpty() || !ChatBox.isOurs || ChatBox.isTall) return
        val bottom = screenBottom - lowBottom
        val there = Hud.placed
            .mapNotNull { entry ->
                val at = Hud.taken[entry.part]?.takeIf { it.left() < ChatBox.right } ?: return@mapNotNull null
                at.top() - overItems(entry.part) - 3 to at.bottom()
            }.filter { (top, end) -> end > leftBottom && top < bottom }
        if (there.isEmpty()) return
        isTight = true
        val (top, end) = HudPositions.room(leftBottom, bottom, ENOUGH_HIGH, there)
        leftBottom = top
        lowBottom = screenBottom - end
    }

    /** The name of the item in your hand stands above the grid. */
    private fun overItems(part: HudPart) = if (part.holdsItems) HudPositions.GAP + GameHud.TEXT_HEIGHT else 0

    /** With less it stands above the parts of the middle and not beside them. */
    internal const val ENOUGH_WIDE = 130

    /** Both boxes of the chat, with their names. */
    private const val ENOUGH_HIGH = 62
}
