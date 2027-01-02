package dev.omega24.geode.hud

import dev.omega24.geode.mixin.ChatAccessor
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

    /** How far the chat has to stand above the bottom, where it is too wide to stand beside the middle. */
    internal var overMiddle = 0
        private set

    /**
     * The same for the open chat. On the status bar it goes over what only tells a number or comes and goes, and that is
     * away for so long.
     */
    internal var overStaying = 0
        private set

    /** What the middle, and the hotbar and hearts of the game, leave for it: all that is beside them, else what is above. */
    internal fun besideMiddle(frame: HudFrame, entries: List<PlacedPart>) {
        val bars = bars(frame)
        val blocks = bars + entries.mapNotNull { block(frame, it) }
        val (low, others) = blocks.partition { it.left() - HudPositions.GAP < ENOUGH_WIDE }
        lowFloor = low.maxOfOrNull { frame.height - it.top() + HudPositions.GAP } ?: 0
        middleLeft = others.minOfOrNull { it.left() } ?: frame.width
        val (under, beside) = blocks.partition { it.left() - HudPositions.GAP < wide }
        right = (beside.minOfOrNull { it.left() } ?: frame.width) - HudPositions.GAP
        overMiddle = over(frame.height, under)
        overStaying = if (Hud.hasStrip) {
            val staying = bars + entries.filterNot { it.part.givesWayToChat }.mapNotNull { block(frame, it) }
            over(frame.height, staying.filter { it.left() - HudPositions.GAP < wide })
        } else {
            overMiddle
        }
    }

    /** The chat goes over what starts before this. */
    internal val wide get() = if (ChatBox.isOurs) ChatBox.right else ENOUGH_WIDE

    /** What comes and goes keeps its room, as far as the chat is not smaller for it than in the game. */
    private fun over(height: Int, under: List<ScreenRectangle>): Int {
        val (away, there) = under.partition { it.top() >= height }
        val now = there.maxOfOrNull { height - it.top() + HudPositions.GAP } ?: 0
        val spare = height - now - belowCrosshair(height) - ChatBox.usualHeight
        return now + away.sumOf { it.height() + HudPositions.GAP }.coerceIn(0, spare.coerceAtLeast(0))
    }

    /** How far down the closed chat starts at least: where it reaches the crosshair it stays below that. */
    internal fun belowCrosshair(height: Int): Int {
        val middle = Minecraft.getInstance().window.guiScaledWidth / 2
        return if (ChatBox.right > middle - ZoneColumns.CROSSHAIR) height / 2 + ZoneColumns.CROSSHAIR else 0
    }

    /** Where the cards above the closed chat have to end, so that it is as high as in the game. */
    internal fun closedTop(height: Int) =
        maxOf(height - lowBottom - ChatBox.usualHeight, belowCrosshair(height)) - HudPositions.GAP

    /** From the bottom of the screen to the lowest line in the game. */
    internal val ofGame get() = ChatAccessor.`geode$bottom`()

    /**
     * The closed chat is where the game has it, or above [parts] of this height. Where there is room for the line that you
     * write, that stays free, so no message moves when you open the chat.
     */
    internal fun standOn(parts: Int, height: Int) {
        val spare = height - parts - belowCrosshair(height) - ChatBox.usualHeight
        lowBottom = maxOf(lowBottom, parts)
        if (ChatBox.isOurs) lowBottom = maxOf(lowBottom, ofGame, parts + spare.coerceIn(0, ChatInput.HIGH))
    }

    /** What the game has at the bottom itself; it gives way to nothing. */
    internal fun bars(frame: HudFrame) = listOfNotNull(hotbar(frame), GameHud.hearts(frame.width, frame.height))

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
        val high = frame.size(part, part.fullHeight)
        return ScreenRectangle(ZoneColumns.across(frame, Zone.MIDDLE, own), frame.height, own, high)
    }

    /** It stands between the parts that you put at its side, as low as it can and never on the crosshair. */
    internal fun betweenPlaced(screenBottom: Int) {
        isTight = false
        standOn(ChatInput.overParts, screenBottom)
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
