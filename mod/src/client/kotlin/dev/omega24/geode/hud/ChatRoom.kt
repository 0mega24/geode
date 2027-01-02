package dev.omega24.geode.hud

import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle

/** What the parts of the HUD leave for the chat. */
object ChatRoom {
    /** Where the left column ends, from the top. */
    var leftBottom = 0
        internal set

    /** Where the lowest line of the bottom left ends, from the bottom. */
    var lowBottom = Hud.STRIP_HEIGHT
        internal set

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

    /** How far the chat has to stand above the bottom, where it is too wide to stand beside the middle. */
    internal var overMiddle = 0
        private set

    /** What the middle, and the hotbar and hearts of the game, leave for it: all that is beside them, else what is above. */
    internal fun besideMiddle(frame: HudFrame, entries: List<PlacedPart>) {
        val (away, staying) = entries.partition { it.part.givesWayToChat }
        val there = bars(frame) + staying.mapNotNull { Hud.taken[it.part] }
        val hearts = GameHud.hearts(frame.width, frame.height)
        overMiddle = there
            .filter { it.left() - HudPositions.GAP < wide }
            .maxOfOrNull {
                if (it == hearts) GameHud.heartsHigh() + 1 else frame.height - it.top() + HudPositions.GAP
            } ?: 0
        val blocks = there + away.mapNotNull { block(frame, it) }
        val (low, others) = blocks.partition { it.left() - HudPositions.GAP < ENOUGH_WIDE }
        lowFloor = low.maxOfOrNull { frame.height - it.top() + HudPositions.GAP } ?: 0
        middleLeft = others.minOfOrNull { it.left() } ?: frame.width
    }

    /** The chat goes over what starts before this. */
    internal val wide get() = if (ChatBox.isOurs) ChatBox.right else ENOUGH_WIDE

    /** Where the chat has lines now, with the one that you write, from which the parts in the middle keep off; null without any. */
    internal fun lines(height: Int): ScreenRectangle? {
        if (!ChatBox.isOurs || !(ChatBox.isTall || ChatBox.hasNewLines)) return null
        val low = height - if (ChatBox.isOpen) ChatInput.floor else lowBottom
        val top = if (ChatBox.isOpen) ChatInput.top else low - ChatBox.usualHeight
        return ScreenRectangle(0, top, wide + HudPositions.GAP, maxOf(low - top, 0))
    }

    /** A text of the game that would be [at] the [lines] is at their right, where it has the room. */
    internal fun beside(at: ScreenRectangle, lines: ScreenRectangle?, width: Int): ScreenRectangle {
        val left = lines?.right() ?: return at
        if (at.left() >= left || left + at.width() > width - Hud.MARGIN) return at
        return ScreenRectangle(left, at.top(), at.width(), at.height())
    }

    /** How far down the closed chat starts at least: where it reaches the crosshair it stays below that. */
    internal fun belowCrosshair(height: Int): Int {
        val middle = Minecraft.getInstance().window.guiScaledWidth / 2
        return if (ChatBox.right > middle - ZoneColumns.CROSSHAIR) height / 2 + ZoneColumns.CROSSHAIR else 0
    }

    /** Where the cards above the closed chat have to end, so that it is as high as in the game. */
    internal fun closedTop(height: Int) =
        maxOf(height - lowBottom - ChatBox.usualHeight, belowCrosshair(height)) - HudPositions.GAP

    /**
     * The closed chat stands right on [parts] of this height. Only where the line that you write has no room beside them
     * that stays free above them, so no message moves when you open the chat.
     */
    internal fun standOn(parts: Int, frame: HudFrame) {
        val line = if (ChatBox.isOurs && !ChatInput.fitsBelow(parts, frame)) ChatInput.HIGH else 0
        lowBottom = maxOf(lowBottom, parts + line)
    }

    /** What the game has at the bottom itself; it gives way to nothing. */
    internal fun bars(frame: HudFrame) = listOfNotNull(hotbar(frame), GameHud.hearts(frame.width, frame.height))

    private fun hotbar(frame: HudFrame): ScreenRectangle? {
        if (!Hud.hasHotbar) return null
        val strip = if (Hud.hasStrip) Hud.STRIP_HEIGHT else 0
        return GameHud.block(frame.width, frame.height - strip, !VanillaHud.covers(VanillaHudElements.INFO_BAR))
    }

    /** One that comes and goes keeps its side free. */
    private fun block(frame: HudFrame, entry: PlacedPart): ScreenRectangle? {
        val part = entry.part
        if (part.kind != PartKind.PASSING || frame.isCovered || !part.layout.isHere) return null
        val own = frame.size(part, part.fullWidth)
        if (own <= 0) return null
        return ScreenRectangle(ZoneColumns.besideClosed(frame, own), frame.height, own, 0)
    }

    /** It stands between the parts that you put at its side, as low as it can and never on the crosshair. */
    internal fun betweenPlaced(frame: HudFrame) {
        val screenBottom = frame.height
        isTight = false
        standOn(ChatInput.overParts, frame)
        if (Hud.placed.isEmpty() || !ChatBox.isOurs || ChatBox.isTall) return
        val bottom = screenBottom - lowBottom
        val there = Hud.placed
            .mapNotNull { entry ->
                val at = Hud.taken[entry.part]?.takeIf { it.left() < ChatBox.right } ?: return@mapNotNull null
                at.top() - overItems(entry.part) - 3 to at.bottom()
            }.filter { (top, end) -> end > leftBottom && top < bottom }
        if (there.isEmpty()) return
        isTight = true
        val below = belowCrosshair(screenBottom)
        val crosshair = (screenBottom - below to below).takeIf { below > 0 }
        val enough = ChatBox.usualHeight + 2 * HudPositions.GAP
        val (top, end) = HudPositions.room(leftBottom, bottom, enough, there + listOfNotNull(crosshair))
        leftBottom = top
        lowBottom = screenBottom - end
    }

    /** The name of the item in your hand stands above the grid. */
    private fun overItems(part: HudPart) = if (part.holdsItems) HudPositions.GAP + GameHud.TEXT_HEIGHT else 0

    /** With less it stands above the parts of the middle and not beside them. */
    internal const val ENOUGH_WIDE = 130
}
