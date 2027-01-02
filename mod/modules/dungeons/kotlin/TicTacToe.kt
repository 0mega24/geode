package dev.omega24.geode.module.dungeons

import dev.omega24.geode.game.Brush
import dev.omega24.geode.game.DungeonRoom
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.world.entity.decoration.ItemFrame
import net.minecraft.world.phys.AABB

/** The best button for your next sign. The places and colours are from Skyblocker (LGPL-3.0). */
class TicTacToe(level: ClientLevel, room: DungeonRoom) : PuzzleSolver(level, room) {
    private val buttons = List(9) { AABB(world(8, 72 - it / 3, 17 - it % 3)) }
    private var board: String? = null
    private var next: Int? = null

    override fun look() {
        val now = read()
        if (now == board) return
        board = now
        next = null
        if (now == null) return
        beside({ Signs(now).best() ?: NONE }) { if (board == now) next = it?.takeIf { best -> best != NONE } }
    }

    /** Null while a sign is there whose picture has not come yet. */
    private fun read(): String? {
        val board = CharArray(9) { ' ' }
        for (frame in level.getEntitiesOfClass(ItemFrame::class.java, space(70, 72)) { it.hasFramedMap() }) {
            val own = room.own(frame.blockPosition())
            val row = 72 - own.y
            val column = 17 - own.z
            if (row !in 0..2 || column !in 0..2) continue
            val picture = frame.getFramedMapId(frame.item)?.let(level::getMapData)
            board[row * 3 + column] = SIGNS[picture?.colors?.get(MIDDLE)?.toInt()] ?: return null
        }
        return String(board)
    }

    override fun Brush.draw() {
        next?.let { now(buttons[it], "Click") }
    }

    private companion object {
        /** The dot in the middle of a map, and its colour. */
        const val MIDDLE = 8256
        val SIGNS = mapOf(114 to 'X', 33 to 'O')
        const val NONE = -1
    }
}

/** A board row after row: `X` is the enemy, who begins, `O` is you and a blank is free. */
class Signs(board: String) {
    private val board = board.toCharArray()
    private val free get() = board.indices.filter { board[it] == ' ' }

    /** Null when it is not your turn, and when the game is over. */
    fun best(): Int? {
        if (hasWinner() || board.count { it == 'X' } <= board.count { it == 'O' }) return null
        return free.maxByOrNull { after(it, isYou = true, depth = 1) }
    }

    private fun hasWinner() = LINES.any { (a, b, c) ->
        board[a] != ' ' && board[a] == board[b] && board[a] == board[c]
    }

    /** What it is worth to put a sign there. */
    private fun after(at: Int, isYou: Boolean, depth: Int): Int {
        board[at] = if (isYou) 'O' else 'X'
        return worth(isYou, depth).also { board[at] = ' ' }
    }

    /** A win is better the sooner it comes, and a loss the later. */
    private fun worth(isYou: Boolean, depth: Int): Int {
        if (hasWinner()) return if (isYou) 10 - depth else depth - 10
        val all = free.map { after(it, !isYou, depth + 1) }
        return (if (isYou) all.minOrNull() else all.maxOrNull()) ?: 0
    }

    private companion object {
        val LINES =
            listOf("012", "345", "678", "036", "147", "258", "048", "246").map { it.map(Char::digitToInt) }
    }
}
