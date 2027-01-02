package dev.omega24.geode.test

import dev.omega24.geode.game.Brush
import dev.omega24.geode.game.DungeonRooms
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.RoomCell
import dev.omega24.geode.game.RoomTurn
import dev.omega24.geode.game.WorldDrawing
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.core.BlockPos
import net.minecraft.gizmos.CuboidGizmo
import net.minecraft.gizmos.Gizmo
import net.minecraft.gizmos.Gizmos
import net.minecraft.gizmos.LineGizmo
import net.minecraft.gizmos.SimpleGizmoCollector
import net.minecraft.gizmos.TextGizmo
import net.minecraft.network.protocol.Packet
import net.minecraft.util.ARGB
import net.minecraft.world.phys.Vec3

/** One puzzle room with what stands in it, and what Geode shows there. All places are those of the stored room. */
class PuzzleStage(
    private val context: ClientGameTestContext,
    private val world: TestSingleplayerContext,
    id: String,
    turn: RoomTurn,
    cell: RoomCell,
) {
    private val made = MadeRoom(world, id, turn, cell).also(MadeRoom::build)
    val room = made.room

    fun block(x: Int, y: Int, z: Int, block: String) = fill(BlockPos(x, y, z), BlockPos(x, y, z), block)

    fun fill(from: BlockPos, to: BlockPos, block: String) = run("fill ${at(from)} ${at(to)} $block")

    fun summon(what: String, x: Int, y: Int, z: Int, data: String = "NoAI:1b,Silent:1b") {
        val at = Vec3.atBottomCenterOf(room.place(BlockPos(x, y, z)))
        run("summon $what ${at.x} ${at.y} ${at.z} {$data}")
    }

    /** A name that floats, as Hypixel makes it: a stand right after the one that it is for. */
    fun name(text: String, x: Int, y: Int, z: Int) =
        summon("armor_stand", x, y, z, "Invisible:1b,NoGravity:1b,CustomNameVisible:1b,CustomName:\"$text\"")

    fun run(line: String) = world.server.runCommand(line)

    private fun at(own: BlockPos) = room.place(own).run { "$x $y $z" }

    /** You walk in at the door, and then stand where you see it well. */
    fun enter(at: BlockPos, look: BlockPos) {
        made.stand(DOOR, BlockPos(15, 69, 15))
        waitFor(context, { "${room.id}: ${DungeonRooms.here}" }) { DungeonRooms.here?.id == room.id }
        made.stand(at, look)
        context.settle()
    }

    fun click(x: Int, y: Int, z: Int) = context.on { GameEvents.usedBlock.send(room.place(BlockPos(x, y, z))) }

    /** As if the server had sent it: one of a real server would not fit this world. */
    fun hear(packet: Packet<*>) = context.on { GameEvents.handled(packet) }

    private fun drawn(): List<Gizmo> = context.on { game ->
        val drawn = SimpleGizmoCollector()
        val eye = game.gameRenderer.mainCamera().position()
        Gizmos.withCollector(drawn).use { WorldDrawing.draw(Brush(game, checkNotNull(game.level), eye)) }
        drawn.drainGizmos().map { it.gizmo() }
    }

    /** Each box as `now x y z` or, when it is dim, `after x y z`. */
    fun boxes() = drawn()
        .filterIsInstance<CuboidGizmo>()
        .map {
            val own = room.own(BlockPos.containing(it.aabb().center))
            val isNow = ARGB.alpha(it.style().fill()) > BRIGHT
            "${if (isNow) "now" else "after"} ${own.x} ${own.y} ${own.z}"
        }.sorted()

    fun texts() = drawn().filterIsInstance<TextGizmo>().map { it.text() }

    /** The heights of the way that is shown. */
    fun heights() = drawn().filterIsInstance<LineGizmo>().map { it.start().y.toInt() }.distinct()

    fun shows(what: String, vararg boxes: String) =
        waitFor(context, { "${room.id}, $what: ${boxes()} ${texts()}" }) { boxes() == boxes.sorted() }

    fun shot() {
        world.connection.waitForChunksRender()
        context.takeScreenshot("puzzle-${room.id}")
    }

    private companion object {
        val DOOR = BlockPos(15, 69, 3)
        const val BRIGHT = 60
    }
}
