package dev.omega24.geode.module.dungeons

import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.DungeonRoom
import dev.omega24.geode.game.DungeonRooms
import dev.omega24.geode.game.DungeonRooms.dungeonRooms
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.WorldDrawing.scenery
import dev.omega24.geode.game.packet
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.network.protocol.common.ClientboundPingPacket
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket

private typealias MakeSolver = (ClientLevel, DungeonRoom) -> PuzzleSolver

/** The puzzles by the ids of their rooms. Each has a [setting] of its own. */
enum class Puzzle(val setting: String, private val rooms: List<String>, val solver: MakeSolver) {
    WEIRDOS("weirdos", listOf("three-chests"), ::ThreeWeirdos),
    TIC_TAC_TOE("ticTacToe", listOf("tic-tac-toe-1"), ::TicTacToe),
    BEAMS("beams", listOf("creeper-room"), ::CreeperBeams),
    WATER("water", listOf("water-puzzle"), ::WaterBoard),
    BLAZE("blaze", listOf("blaze-room-1-high", "blaze-room-1-low"), ::BlazeOrder),
    QUIZ("quiz", listOf("trivia-room"), ::Quiz),
    BOULDER("boulder", listOf("boxes-room"), ::Boulder),
    ICE_FILL("iceFill", listOf("ice-path"), ::IceFill),
    ICE_PATH("icePath", listOf("ice-silverfish-room"), ::IcePath),
    MAZE("maze", listOf("teleport-pad-room"), ::TeleportMaze),
    ;

    companion object {
        private val BY_ROOM = entries.flatMap { puzzle -> puzzle.rooms.map { it to puzzle } }.toMap()

        fun of(room: DungeonRoom) = BY_ROOM[room.id]
    }
}

/** The solver of the room that you are in. It is kept when you leave, as you may come back in the middle of it. */
class PuzzleRooms(private val isOn: (Puzzle) -> Boolean) {
    private val known = HashMap<DungeonRoom, PuzzleSolver>()
    private var here: PuzzleSolver? = null

    fun start(scope: Scope) = with(scope) {
        dungeonRooms { }
        GameEvents.world.listen {
            known.clear()
            here = null
        }
        GameEvents.tick.listen { game ->
            here = game.level?.let(::solver)
            here?.run {
                tick()
                if (game.level?.gameTime?.rem(EVERY) == 0L) look()
            }
        }
        GameEvents.usedBlock.listen { at -> here?.used(at) }
        Chats.heard.listen { line -> known.values.forEach { it.heard(line.plain) } }
        packet<ClientboundPlayerPositionPacket> { here?.jumped(it.change()) }
        var last = 0
        packet<ClientboundPingPacket> { ping ->
            if (ping.id != 0 && ping.id != last) known.values.forEach(PuzzleSolver::serverTick)
            last = ping.id
        }
        scenery { here?.run { draw() } }
    }

    private fun solver(level: ClientLevel): PuzzleSolver? {
        val room = DungeonRooms.here ?: return null
        val puzzle = Puzzle.of(room) ?: return null
        if (isOn(puzzle)) return known.getOrPut(room) { puzzle.solver(level, room) }
        known -= room
        return null
    }

    private companion object {
        const val EVERY = 4L
    }
}
