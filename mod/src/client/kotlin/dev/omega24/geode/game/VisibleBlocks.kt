package dev.omega24.geode.game

import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.tags.BlockTags
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3

/** Blocks near you. What [near] finds may only be shown when [isSeen] says so: nothing behind walls. */
object VisibleBlocks {
    /**
     * Whether it is a carpet that does not break. Hypixel hides them in the veins, after CarpetHighlighter of Skyblocker
     * (LGPL-3.0). In the Glacite Tunnels the light gray one is hard stone, say Skyblocker and FishMod.
     */
    fun isStuck(state: BlockState, place: Location = Boards.place) = state.`is`(BlockTags.WOOL_CARPETS) &&
        !(state.block === Blocks.CARPET.lightGray() && Routes.fileOf(place) == Routes.TUNNELS)

    /** A part of the world of 16 blocks says at once whether it may have the block, so most are never searched. */
    fun near(level: ClientLevel, middle: BlockPos, far: Int, fits: (BlockState) -> Boolean): List<BlockPos> {
        val found = ArrayList<BlockPos>()
        SectionPos
            .betweenClosedStream(
                SectionPos.blockToSectionCoord(middle.x - far),
                SectionPos.blockToSectionCoord(middle.y - far),
                SectionPos.blockToSectionCoord(middle.z - far),
                SectionPos.blockToSectionCoord(middle.x + far),
                SectionPos.blockToSectionCoord(middle.y + far),
                SectionPos.blockToSectionCoord(middle.z + far),
            ).forEach { at ->
                val index = level.getSectionIndexFromSectionY(at.y())
                val chunk = level.getChunk(at.x(), at.z())
                if (index !in chunk.sections.indices) return@forEach
                val section = chunk.sections[index]
                if (section.hasOnlyAir() || !section.maybeHas(fits)) return@forEach
                for (y in 0..15) {
                    for (z in 0..15) {
                        for (x in 0..15) {
                            if (fits(section.getBlockState(x, y, z))) {
                                found += BlockPos(at.minBlockX() + x, at.minBlockY() + y, at.minBlockZ() + z)
                            }
                        }
                    }
                }
            }
        return found
    }

    /**
     * Whether the block at that side hides all of it, as the game itself decides it. A carpet, a slab or snow stands
     * in front of a part only.
     */
    fun isCovered(level: BlockGetter, pos: BlockPos, side: Direction) =
        Block.isShapeFullBlock(level.getBlockState(pos.relative(side)).getFaceOcclusionShape(side.opposite))

    /** Whether you see one of its sides from where you stand. */
    fun isSeen(level: ClientLevel, player: Player, pos: BlockPos): Boolean {
        val eye = player.eyePosition
        return Direction.entries.any { side ->
            if (isCovered(level, pos, side)) return@any false
            // What stands in front may hide the middle but not the corners.
            val spots = if (level.getBlockState(pos.relative(side)).isAir) MIDDLE else SPOTS
            spots.any { (a, b) ->
                // On that side, a bit outside.
                val face = Vec3.atCenterOf(pos).add(
                    if (side.stepX != 0) side.stepX * OUT else a,
                    if (side.stepY != 0) {
                        side.stepY * OUT
                    } else if (side.stepX != 0) {
                        a
                    } else {
                        b
                    },
                    if (side.stepZ != 0) side.stepZ * OUT else b,
                )
                val way = ClipContext(eye, face, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player)
                level.clip(way).type == HitResult.Type.MISS
            }
        }
    }

    private const val OUT = 0.55

    /** Places on a side, from its middle. Snow of seven layers and a path leave a thin strip free. */
    private const val EDGE = 0.45
    private val MIDDLE = listOf(0.0 to 0.0)
    private val SPOTS = MIDDLE + listOf(EDGE to EDGE, -EDGE to EDGE, EDGE to -EDGE, -EDGE to -EDGE)
}
