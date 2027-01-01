package dev.omega24.geode.hud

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

    /** Looked at in each frame, also while the chat is closed: it must not jump in the first one that it is open. */
    internal fun look(height: Int) {
        floor = maxOf(if (Hud.hasStrip) Hud.STRIP_HEIGHT else 0, ChatRoom.lowFloor)
        var end = ChatRoom.right
        for ((part, at) in Hud.taken) {
            val isBeside = at.bottom() > height - floor - HIGH && at.top() < height - floor
            if (isBeside && !isUnderChat(part, at.left())) end = minOf(end, at.left() - HudPositions.GAP)
        }
        right = maxOf(end, ChatRoom.ENOUGH_WIDE)
    }

    /** What gives its room to the open chat. */
    private fun isUnderChat(part: HudPart, left: Int) = ChatBox.isOurs &&
        if (part.layout.free == null) part.zone in HudDrawing.UNDER_CHAT else left < ChatBox.right

    /** The line, and two rows of tabs on it. */
    private const val HIGH = 54
}
