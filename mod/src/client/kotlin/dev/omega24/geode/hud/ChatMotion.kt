package dev.omega24.geode.hud

import dev.omega24.geode.core.Dates
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.chat.GuiMessage

/**
 * New lines of the chat slide in from the left, where nothing else stands. When you open it, so do the lines that were
 * gone from the screen, and what you write comes up from below.
 */
object ChatMotion {
    /** How many seconds go by in one; null when nothing moves. */
    var speed: Float? = null
    private var opened = 0L

    fun open() {
        opened = Dates.now()
    }

    /** What is left of a movement that began at [start]: all of it is 1. */
    private fun left(start: Long): Float {
        val time = (Dates.now() - start) / LENGTH_MS * (speed ?: return 0f)
        return if (time in 0f..1f) (1 - time) * (1 - time) * (1 - time) else 0f
    }

    /** How far [line] stands from its place. */
    fun slide(line: GuiMessage.Line): Float {
        if (speed == null || !ChatBox.isOurs) return 0f
        val opens = left(opened)
        if (opens == 0f && left(ChatBox.newest) == 0f) return 0f
        val age = Minecraft
            .getInstance()
            .gui.hud.guiTicks - line.parent().addedTime
        val wasGone = ChatBox.isOpen && age > GONE
        return -(ChatBox.wide + AROUND) * maxOf(ChatBox.came(line)?.let(::left) ?: 0f, if (wasGone) opens else 0f)
    }

    /** How far below its place the line stands that you write; on the bottom line it would come up through that. */
    fun input() = if (speed != null && ChatBox.isOurs && ChatInput.overParts == 0) INPUT * left(opened) else 0f

    private const val LENGTH_MS = 200f

    /** Ticks after which the game does not show a line any more. */
    internal const val GONE = 200

    /** The ground goes further than the letters. */
    private const val AROUND = 12
    private const val INPUT = 14
}
