package dev.omega24.geode.game

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import net.minecraft.core.BlockPos
import java.io.DataInputStream
import java.util.zip.InflaterInputStream

/** How many blocks a stored room is long, deep and high, and its lowest layer. */
class RoomSize(val length: Int, val depth: Int, val height: Int, val low: Int)

/**
 * A stored room. [kind] is the folder of Skyblocker, such as `1x1`, `l-shape` or `puzzle`. [odin] is the name that Odin
 * has for it, null where the pair is not sure. In [blocks] are only kinds that stay, by their place in [RoomPlans.KINDS].
 */
class RoomPlan(
    val id: String,
    val kind: String,
    val name: String,
    val odin: String?,
    private val size: RoomSize,
    private val blocks: ByteArray,
) {
    /** The squares that it fills: an L has nothing in one of four. */
    val cells = (0..size.length / RoomCell.STEP)
        .flatMap { x -> (0..size.depth / RoomCell.STEP).map { z -> RoomCell(x, z) } }
        .filter(::isFilled)

    private fun isFilled(cell: RoomCell) = (size.low until size.low + size.height).any { y ->
        (0 until RoomCell.SIZE).any { x ->
            (0 until RoomCell.SIZE).any { z ->
                block(cell.x * RoomCell.STEP + x, y, cell.z * RoomCell.STEP + z) != NONE
            }
        }
    }

    fun block(x: Int, y: Int, z: Int): Byte {
        val layer = y - size.low
        val isInside = x in 0 until size.length && z in 0 until size.depth && layer in 0 until size.height
        return if (isInside) blocks[(layer * size.length + x) * size.depth + z] else NONE
    }

    companion object {
        const val NONE: Byte = 0
    }
}

/** A block that you have near you, by its place in [RoomPlans.KINDS] from 1 on. */
class NearBlock(val pos: BlockPos, val kind: Byte)

/** All rooms that Skyblocker knows (LGPL-3.0). They take 12 MB, so they are only there while you look for a room. */
class RoomPlans(private val all: List<RoomPlan>) {
    /**
     * The room around these blocks of [cell]; null when none fits, when two do, and when there are too few to tell.
     * Each block must be the same as in the stored room, as in `Room` of Skyblocker. It asks the map how large the room
     * is, here all sizes are tried.
     */
    fun find(cell: RoomCell, blocks: List<NearBlock>): DungeonRoom? {
        if (blocks.size < ENOUGH) return null
        return all
            .asSequence()
            .flatMap { plan -> plan.cells.asSequence().map { plan to it } }
            .flatMap { (plan, own) -> RoomTurn.entries.asSequence().map { DungeonRoom.at(plan, it, own, cell) } }
            .filter { room -> blocks.all { room.block(it.pos) == it.kind } }
            .take(2)
            .toList()
            .singleOrNull()
    }

    fun without(id: String) = RoomPlans(all.filter { it.id != id })

    fun named(id: String) = all.first { it.id == id }

    companion object {
        private const val ENOUGH = 100

        /** The blocks that tell rooms apart, from `NUMERIC_ID` of Skyblocker. */
        val KINDS = listOf(
            "stone",
            "diorite",
            "polished_diorite",
            "andesite",
            "polished_andesite",
            "grass_block",
            "dirt",
            "coarse_dirt",
            "cobblestone",
            "bedrock",
            "oak_leaves",
            "gray_wool",
            "double_stone_slab",
            "mossy_cobblestone",
            "clay",
            "stone_bricks",
            "mossy_stone_bricks",
            "chiseled_stone_bricks",
            "gray_terracotta",
            "cyan_terracotta",
            "black_terracotta",
        )

        private class RoomNames(val name: String, val odin: String?)

        private fun open(file: String) =
            requireNotNull(RoomPlans::class.java.getResourceAsStream("/assets/geode/dungeon/$file")) { "no $file" }

        fun read(): RoomPlans {
            val names: Map<String, RoomNames> = open("rooms.json").reader().use {
                Gson().fromJson(it, object : TypeToken<Map<String, RoomNames>>() {}.type)
            }
            return DataInputStream(InflaterInputStream(open("rooms.bin")).buffered()).use { file ->
                RoomPlans(List(file.readUnsignedShort()) { file.plan(names) })
            }
        }

        private fun DataInputStream.plan(names: Map<String, RoomNames>): RoomPlan {
            val id = readUTF()
            val kind = readUTF()
            val size = RoomSize(readUnsignedByte(), readUnsignedByte(), readUnsignedByte(), readUnsignedByte())
            val blocks = readNBytes(size.length * size.depth * size.height)
            val name = names.getValue(id)
            return RoomPlan(id, kind, name.name, name.odin, size, blocks)
        }
    }
}
