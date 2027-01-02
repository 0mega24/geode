package dev.omega24.geode.hud

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.math.ceil

/**
 * Where the line that you write stands: right below the lines of the chat, which are where the game has them or above what
 * is at the bottom. Nothing of the HUD moves when you open the chat.
 */
object ChatInput {
    /** From the bottom of the screen to where it stands on. */
    var floor = 0
        private set

    /** How high the bars and parts are that it stands above; 0 without any. */
    internal var overParts = 0
        private set

    /** Where it ends, from the left edge of the screen. */
    var right = Int.MAX_VALUE
        private set

    /** Where the open chat ends, from the top of the screen. Parts that it covers ask for it before it is known anew. */
    private var bottom = 0

    /** Where it starts. Counting the tabs takes time, so nobody asks while the chat is closed. */
    internal val top get() = (bottom - wanted).coerceAtLeast(HudPositions.GAP)

    internal fun clear() {
        floor = 0
        overParts = 0
        right = Int.MAX_VALUE
    }

    /**
     * Looked at in each frame, also while the chat is closed: it must not jump in the first one that it is open. What
     * starts left of its end is below all of it, and the rest is beside the line.
     */
    internal fun look(height: Int) {
        overParts = maxOf(if (Hud.hasStrip) Hud.STRIP_HEIGHT else 0, ChatRoom.overMiddle)
        for ((part, at) in Hud.drawn) {
            if (isUnder(part, at, height)) overParts = maxOf(overParts, height - at.top() + HudPositions.GAP)
        }
        floor = if (ChatBox.isOurs) maxOf(overParts, ChatRoom.ofGame - HIGH) else overParts
        right = ChatRoom.right
        for ((part, at) in Hud.drawn) if (isBeside(part, at, height)) right = minOf(right, at.left() - HudPositions.GAP)
        bottom = height - floor
    }

    /** The open chat with [lines] of this height, the tabs and the line that you write. */
    private fun all(lines: Int) = HIGH + OpenTabs.high + ceil(lines * ChatBox.scale).toInt()

    private val wanted get() = all(linesHeight)

    /** How high the lines of the open chat are in the game, however few there are. */
    internal val heightOfGame: Int get() {
        val options = Minecraft.getInstance().options
        val names = if (ChatBox.hasBoxes) (ChatTab.PITCH / ChatBox.scale).toInt() else 0
        return ChatComponent.getHeight(options.chatHeightFocused().get()) + names
    }

    /** No higher than the messages need, so nothing is empty between them and the tabs. */
    internal val linesHeight: Int get() {
        val room = (bottom - HudPositions.GAP - HIGH - OpenTabs.high) / ChatBox.scale
        return ChatRows.height(minOf(heightOfGame, room.toInt()))
    }

    /** Where the lines of the open chat start: below the tabs, when those are on top. */
    internal val linesTop get() = top + if (OpenTabs.areShown && OpenTabs.areOnTop) OpenTabs.high else 0

    /** A bar of the game near the bottom, or a part that you put so low that all of the open chat is above it. */
    private fun isUnder(part: HudPart, at: ScreenRectangle, height: Int): Boolean {
        if (at.left() - HudPositions.GAP >= ChatRoom.wide || at.height() == 0) return false
        if (part is GamePart && part.isOfGame) return at.top() > height / 2
        return part.layout.free != null && at.top() > height / 2 && at.top() >= all(heightOfGame) + 2 * HudPositions.GAP
    }

    private fun isBeside(part: HudPart, at: ScreenRectangle, height: Int) =
        at.bottom() > height - floor - HIGH && at.top() < height - floor &&
            part.zone != Zone.OVER && at.left() - HudPositions.GAP >= ChatRoom.wide

    /** Whether the open chat needs the room of a part that stands [at] this place. */
    internal fun covers(at: ScreenRectangle) = ChatBox.isOurs && ChatBox.isTall &&
        at.left() < ChatBox.right && at.top() < bottom && at.bottom() > top

    /** The line that you write, with its ground. */
    internal const val HIGH = 14
}
