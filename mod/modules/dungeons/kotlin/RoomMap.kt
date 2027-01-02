package dev.omega24.geode.module.dungeons

import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes
import net.minecraft.world.level.saveddata.maps.MapId

/** What stands in the middle of a room, by the number of its colour. */
enum class RoomSign(val color: Int) {
    /** All mobs are dead. */
    CLEARED(34),

    /** All secrets are found too. */
    DONE(30),
    FAILED(18),

    /** Behind a door that nobody went through yet. */
    UNKNOWN(119),
}

/** Where a field goes on in the same room. */
enum class Joint(val right: Int, val down: Int) { RIGHT(1, 0), BELOW(0, 1), ACROSS(1, 1) }

/** One of the 6 x 6 fields, in the [color] that the map has there. A large room is many fields that are joined. */
data class RoomField(val x: Int, val y: Int, val color: Int, val sign: RoomSign?, val joints: Set<Joint>)

/** [x] and [y] are the field at its left or above it. */
data class RoomDoor(val x: Int, val y: Int, val isBelow: Boolean, val color: Int)

/** Where the fields stand on the map, in its dots. */
data class RoomGrid(val left: Int, val top: Int, val size: Int) {
    /** From one field to the next. */
    val step get() = size + GAP

    fun x(field: Int) = left + field * step

    fun y(field: Int) = top + field * step

    /** All rooms start at -200 in the world, and each field is 32 blocks wide. */
    fun x(block: Double) = (left + (block + START) * step / BLOCKS).toFloat()

    fun y(block: Double) = (top + (block + START) * step / BLOCKS).toFloat()

    companion object {
        /** Dots between two fields. */
        const val GAP = 4
        private const val START = 200
        private const val BLOCKS = 32
        private const val ENTRANCE = 30
        private val SIZES = setOf(16, 18)

        /** The green room of the entrance is there from the start, and it tells the size of all. */
        fun find(colors: ByteArray): RoomGrid? {
            var at = 0
            while (at < colors.size) {
                val from = at
                while (at < colors.size && colors[at].toInt() == ENTRANCE) at++
                val size = at - from
                if (size in SIZES) return RoomGrid(first(from % Rooms.SIDE, size), first(from / Rooms.SIDE, size), size)
                if (size == 0) at++
            }
            return null
        }

        /** On the smallest floors the first field stands one whole step further in. */
        private fun first(at: Int, size: Int) = (at % (size + GAP)).takeIf { it > 0 } ?: (size + GAP)
    }
}

/** The rooms as the map shows them, and nothing that it does not show. After MapScan of Odin (BSD-3-Clause). */
data class Rooms(val grid: RoomGrid, val fields: List<RoomField>, val doors: List<RoomDoor>) {
    /** The part of the map that has rooms, in its dots. */
    val left = grid.x(fields.minOf { it.x })
    val top = grid.y(fields.minOf { it.y })
    val width = grid.x(fields.maxOf { it.x }) + grid.size - left
    val height = grid.y(fields.maxOf { it.y }) + grid.size - top

    companion object {
        /** Dots in a row of the map. */
        const val SIDE = 128
        private const val FIELDS = 6

        /** From the middle of a side to where no door is. */
        private const val ASIDE = 4

        /**
         * Null for a picture without rooms. The green of the entrance is that of a sign too. A door is narrow, and a room
         * that goes on is as wide as the field.
         */
        fun read(colors: ByteArray, grid: RoomGrid): Rooms? {
            fun dot(x: Int, y: Int) = if (x in 0 until SIDE && y in 0 until SIDE) colors[y * SIDE + x].toInt() else 0
            val middle = grid.size / 2
            val between = grid.size + RoomGrid.GAP / 2
            val fields = ArrayList<RoomField>()
            val doors = ArrayList<RoomDoor>()
            for (y in 0 until FIELDS) {
                for (x in 0 until FIELDS) {
                    val left = grid.x(x)
                    val top = grid.y(y)
                    val color = dot(left, top)
                    if (color != 0) {
                        val sign = dot(left + middle, top + middle).takeIf { it != color }
                        val joints = Joint.entries.filter {
                            dot(left + it.right * between, top + it.down * between) == color
                        }
                        fields += RoomField(x, y, color, RoomSign.entries.find { it.color == sign }, joints.toSet())
                    }
                    val right = dot(left + between, top + middle)
                    if (right != 0 &&
                        dot(left + between, top + middle - ASIDE) == 0
                    ) {
                        doors += RoomDoor(x, y, false, right)
                    }
                    val below = dot(left + middle, top + between)
                    if (below != 0 &&
                        dot(left + middle - ASIDE, top + between) == 0
                    ) {
                        doors += RoomDoor(x, y, true, below)
                    }
                }
            }
            return if (fields.isEmpty()) null else Rooms(grid, fields, doors)
        }
    }
}

/** Someone of the party. [x] and [y] are dots of the map, [turn] is in degrees as of a player. */
class Mate(val x: Float, val y: Float, val turn: Float)

/** The map in your last slot, read each time that the server changes it. */
class RoomMap {
    private var id: MapId? = null
    private var grid: RoomGrid? = null

    /** Null until the map is there. */
    var rooms: Rooms? = null
        private set
    var mates = emptyList<Mate>()
        private set

    fun forget() {
        id = null
        grid = null
        rooms = null
        mates = emptyList()
    }

    /**
     * With a bow in the hand Hypixel puts an arrow in the slot, so the number of the map is kept. A score screen has a
     * colour in its corner. Most packets only move the marks: their places go from -128 to 127, and yours is a frame.
     */
    fun read(packet: ClientboundMapItemDataPacket) {
        val game = Minecraft.getInstance()
        val item = game.player?.inventory?.getItem(SLOT)
        item?.get(DataComponents.MAP_ID)?.let { id = it }
        if (packet.mapId() != id) return
        val map = game.level?.getMapData(packet.mapId()) ?: return
        if (map.colors[0].toInt() != 0) return
        val grid = grid ?: RoomGrid.find(map.colors)?.also { grid = it } ?: return
        if (rooms == null || packet.colorPatch().isPresent) rooms = Rooms.read(map.colors, grid)
        mates = map.decorations
            .filter { it.type.value() != MapDecorationTypes.FRAME.value() }
            .map { Mate((it.x + Rooms.SIDE) / 2f, (it.y + Rooms.SIDE) / 2f, it.rot * TURN) }
    }

    private companion object {
        const val SLOT = 8
        const val TURN = 360 / 16f
    }
}
