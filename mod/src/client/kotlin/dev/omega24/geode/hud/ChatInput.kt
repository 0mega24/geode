package dev.omega24.geode.hud

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.ChatComponent
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.math.ceil

/**
 * Where the line that you write stands: right below the lines of the chat, over the status bar or beside the hearts of the
 * game. Nothing of the HUD moves when you open the chat.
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

    /** The same for where the line ends. */
    private var end = Int.MAX_VALUE

    /** Where it starts. Counting the tabs takes time, so nobody asks while the chat is closed. */
    internal val top get() = (bottom - wanted).coerceAtLeast(HudPositions.GAP)

    internal fun clear() {
        floor = 0
        overParts = 0
        right = Int.MAX_VALUE
    }

    /** Whether it takes the place of the status bar. */
    internal val isOnStrip get() = ChatBox.isOurs && ChatBox.isOpen && Hud.hasStrip && floor < Hud.STRIP_HEIGHT

    /**
     * Looked at in each frame, also while the chat is closed: it must not jump in the first one that it is open. The lines
     * are above what starts left of their end, and the line that you write is beside that where it has the room.
     */
    internal fun look(frame: HudFrame) {
        val height = frame.height
        var overPlaced = 0
        for ((part, at) in Hud.drawn) {
            if (isUnder(part, at, height)) overPlaced = maxOf(overPlaced, height - at.top() + HudPositions.GAP)
        }
        overParts = maxOf(if (Hud.hasStrip) Hud.STRIP_HEIGHT else 0, ChatRoom.overMiddle, overPlaced)
        floor = if (ChatBox.isOurs && fitsBelow(overParts, frame)) overParts - HIGH else overParts
        bottom = height - floor
        val beside = lefts(frame, floor).filter { it >= ChatRoom.ENOUGH_WIDE }
        right = beside.minOrNull() ?: Int.MAX_VALUE
        end = right
    }

    /** Whether it has enough room below the lines, when these stand on [parts] of this height. */
    internal fun fitsBelow(parts: Int, frame: HudFrame) =
        parts >= HIGH && lefts(frame, parts - HIGH).all { it >= ChatRoom.ENOUGH_WIDE }

    /** Where it has to end for each thing at its height that stays, when it stands on [floor]. */
    private fun lefts(frame: HudFrame, floor: Int): List<Int> {
        val (top, low) = frame.height - floor - HIGH to frame.height - floor
        val ofGame = Hud.drawn.filterKeys { it is GamePart && it.holdsChat }.values
        val parts = Hud.taken.filterKeys { !it.givesWayToChat && it.zone !in HudDrawing.UNDER_CHAT }.values
        return (ChatRoom.bars(frame) + ofGame + parts)
            .filter { it.height() > 0 && it.top() < low && it.bottom() > top }
            .map { it.left() - HudPositions.GAP }
    }

    /** The open chat with [lines] of this height, the tabs and the line that you write. */
    private fun all(lines: Int) = HIGH + OpenTabs.high + ceil(lines * ChatBox.scale).toInt()

    private val wanted get() = all(linesHeight) + hintBesideTabs

    /** How high the hint or the list of commands is that the game has above the line that you write; 0 without one. */
    var hint = 0

    private val lowTabs get() = if (OpenTabs.areShown && !OpenTabs.areOnTop) OpenTabs.high else 0

    /** What stands between the line that you write and the messages: tabs go away for a command. */
    internal val overLine get() = maxOf(hint, lowTabs)
    private val hintBesideTabs get() = overLine - lowTabs

    /** How high the lines of the open chat are in the game, however few there are. */
    internal val heightOfGame: Int get() {
        val options = Minecraft.getInstance().options
        val names = if (ChatBox.hasBoxes) (ChatTab.PITCH / ChatBox.scale).toInt() else 0
        return ChatComponent.getHeight(options.chatHeightFocused().get()) + names
    }

    private var held: Int? = null

    /** While you are on the tabs the lines keep their height, or the tabs would go away from the mouse. */
    fun hold(isOnTabs: Boolean) {
        held = if (isOnTabs) held ?: linesHeight else null
    }

    /** No higher than the messages need, so nothing is empty between them and the tabs. */
    internal val linesHeight: Int get() {
        val room = ((bottom - HudPositions.GAP - HIGH - OpenTabs.high - hintBesideTabs) / ChatBox.scale).toInt()
        return held?.coerceAtMost(room) ?: ChatRows.height(minOf(heightOfGame, room))
    }

    /** Where the lines of the open chat start: below the tabs, when those are on top. */
    internal val linesTop get() = top + if (OpenTabs.areShown && OpenTabs.areOnTop) OpenTabs.high else 0

    /** A bar of the game near the bottom, or a part that you put so low that all of the open chat is above it. */
    private fun isUnder(part: HudPart, at: ScreenRectangle, height: Int): Boolean {
        if (at.left() - HudPositions.GAP >= ChatRoom.wide || at.height() == 0) return false
        if (part is GamePart && part.isOfGame) return part.holdsChat && at.top() > height / 2
        return part.layout.free != null && at.top() > height / 2 && at.top() >= all(heightOfGame) + 2 * HudPositions.GAP
    }

    /** Whether the open chat needs the room of a part that stands [at] this place. */
    internal fun covers(at: ScreenRectangle): Boolean {
        if (!ChatBox.isOurs || !ChatBox.isTall) return false
        val left = at.left() - HudPositions.GAP
        val isOnLines = left < ChatBox.right && at.top() < bottom - HIGH && at.bottom() > top
        return isOnLines || (left < minOf(ChatBox.right, end) && at.top() < bottom && at.bottom() > bottom - HIGH)
    }

    /** The line that you write, with its ground. */
    internal const val HIGH = 14

    /** The ground of that line ends so far above its end. */
    internal const val BELOW = 2
}
