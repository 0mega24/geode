package dev.omega24.geode.game

import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.log
import it.unimi.dsi.fastutil.objects.Reference2ByteOpenHashMap
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.util.Util
import net.minecraft.world.level.block.Block
import java.util.concurrent.CompletableFuture

/** Which room of the Catacombs you stand in, by the blocks near you. Nothing is looked at while no module asks. */
object DungeonRooms {
    private val changed = Signal<DungeonRoom?>()
    private val known = HashMap<RoomCell, DungeonRoom>()
    private var askers = 0
    private var plans: CompletableFuture<RoomPlans>? = null
    private var isSearching = false
    private var cell: RoomCell? = null
    private val kinds by lazy {
        Reference2ByteOpenHashMap<Block>().apply {
            RoomPlans.KINDS.forEachIndexed { i, name ->
                BuiltInRegistries.BLOCK
                    .getOptional(Identifier.withDefaultNamespace(name))
                    .ifPresent { put(it, (i + 1).toByte()) }
            }
        }
    }

    /** Null while it is not found, when nobody knows the room, and outside of the rooms. */
    var here: DungeonRoom? = null
        private set

    /** Runs [entered] when [here] is another one. */
    fun Scope.dungeonRooms(entered: (DungeonRoom?) -> Unit) {
        askers++
        onStop { askers-- }
        changed.listen(entered)
    }

    internal fun start(scope: Scope) = with(scope) {
        GameEvents.world.listen { forget() }
        GameEvents.tick.listen { game ->
            val level = game.level
            val player = game.player
            if (askers == 0 || level == null || player == null || Boards.place.island != Island.DUNGEON.title) {
                if (plans != null) forget()
            } else if (level.gameTime % EVERY == 0L) {
                look(level, player.blockPosition())
            }
        }
    }

    private fun forget() {
        known.clear()
        plans = null
        isSearching = false
        cell = null
        enter(null)
    }

    private fun enter(room: DungeonRoom?) {
        if (room == here) return
        here = room
        changed.send(room)
    }

    /** In a door you are still in the room that you came from. */
    private fun look(level: ClientLevel, feet: BlockPos) {
        val plans = plans ?: load().also { plans = it }
        if (!RoomCell.isBetween(feet.x, feet.z)) cell = RoomCell.of(feet.x, feet.z)
        val cell = cell?.takeIf { it.isInside } ?: return enter(null)
        enter(known[cell])
        if (here == null && !isSearching) search(plans) { it.find(cell, near(level, feet, cell)) }
    }

    private fun load() = CompletableFuture.supplyAsync(
        { Perf.work("Loading dungeon rooms", RoomPlans::read) },
        Util.backgroundExecutor(),
    )

    /**
     * Reads the blocks and compares them beside the game: that takes up to 5 ms. A file that cannot be read stays so,
     * so after a fault there is no second try in this dungeon.
     */
    private fun search(from: CompletableFuture<RoomPlans>, find: (RoomPlans) -> DungeonRoom?) {
        isSearching = true
        from
            .thenApplyAsync(find, Util.backgroundExecutor())
            .whenCompleteAsync({ room: DungeonRoom?, error: Throwable? ->
                if (from !== plans) return@whenCompleteAsync
                isSearching = error != null
                if (error != null) log.error("The room of the dungeon was not found", error)
                if (room != null) found(room)
            }, Minecraft.getInstance())
    }

    private fun found(room: DungeonRoom) {
        log.info("Dungeon room {} {} at {} {}", room.id, room.turn, room.cornerX, room.cornerZ)
        room.cells.forEach { known[it] = room }
        enter(known[cell])
    }

    /** What changes stays out: the way through a door, and all that is not in [RoomPlans.KINDS]. */
    private fun near(level: ClientLevel, feet: BlockPos, cell: RoomCell): List<NearBlock> {
        val found = ArrayList<NearBlock>()
        for (pos in BlockPos.betweenClosed(feet.offset(-FAR, -FAR, -FAR), feet.offset(FAR, FAR, FAR))) {
            val isHere = !RoomCell.isBetween(pos.x, pos.z) && RoomCell.of(pos.x, pos.z) == cell
            if (!isHere || isInDoor(pos.x - cell.west, pos.y, pos.z - cell.north)) continue
            val kind = kinds.getByte(level.getBlockState(pos).block)
            if (kind != RoomPlan.NONE) found += NearBlock(pos.immutable(), kind)
        }
        return found
    }

    /** From `notInDoorway` of Skyblocker (LGPL-3.0), counted from the corner of the cell. */
    private fun isInDoor(x: Int, y: Int, z: Int): Boolean {
        val isAtSide = (x in DOOR && z !in INSIDE) || (z in DOOR && x !in INSIDE)
        return isAtSide && y in DOOR_LAYERS
    }

    private val DOOR_LAYERS = 66..73
    private val DOOR = 13..17
    private val INSIDE = 3..27
    private const val EVERY = 5L

    /**
     * How far around you it looks. With 7 blocks no stored room was taken for another one in 12,000 places, also when
     * it was left out of the list.
     */
    private const val FAR = 7
}
