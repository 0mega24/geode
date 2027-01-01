package dev.omega24.geode.hud

import net.minecraft.client.gui.navigation.ScreenRectangle

/**
 * Where the line that you write stands: on the bottom line, and beside what else is at the bottom. Nothing of the HUD
 * moves when you open the chat.
 */
object ChatInput {
    /** From the bottom of the screen to where it stands on. */
    var floor = 0
        private set

    /** Where it ends, from the left edge of the screen. */
    var right = Int.MAX_VALUE
        private set

    internal fun clear() {
        floor = 0
        right = Int.MAX_VALUE
    }

    /**
     * Looked at in each frame, also while the chat is closed: it must not jump in the first one that it is open. What
     * leaves too little room beside it is below it.
     */
    internal fun look(height: Int) {
        floor = maxOf(if (Hud.hasStrip) Hud.STRIP_HEIGHT else 0, ChatRoom.lowFloor)
        do {
            val before = floor
            right = ChatRoom.right
            for ((part, at) in Hud.drawn) if (isBeside(part, at, height)) giveWay(at, height)
        } while (floor != before)
    }

    private fun isBeside(part: HudPart, at: ScreenRectangle, height: Int) =
        at.bottom() > height - floor - HIGH && at.top() < height - floor &&
            part.zone != Zone.OVER && !isUnderChat(part, at.left())

    private fun giveWay(at: ScreenRectangle, height: Int) {
        val end = at.left() - HudPositions.GAP
        if (end < ChatRoom.ENOUGH_WIDE) {
            floor = height - at.top() + HudPositions.GAP
        } else {
            right = minOf(right, end)
        }
    }

    /** What gives its room to the open chat. */
    private fun isUnderChat(part: HudPart, left: Int) = ChatBox.isOurs &&
        if (part.layout.free == null) part.zone in HudDrawing.UNDER_CHAT else left < ChatBox.right

    /** The line, and three rows of tabs on it. */
    private const val HIGH = 70
}
