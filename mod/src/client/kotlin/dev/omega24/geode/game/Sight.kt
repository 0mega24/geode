package dev.omega24.geode.game

import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.tags.BlockTags
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3

/** Blocks near you. What [near] finds may only be shown when [isSeen] says so: nothing behind walls. */
object Sight {
    /**
     * Whether it is a carpet that does not break. Hypixel hides them in the veins, after CarpetHighlighter of Skyblocker
     * (LGPL-3.0). In the Glacite Tunnels the light gray one is hard stone, say Skyblocker and FishMod.
     */
    fun isStuck(state: BlockState, place: Place = Boards.place) = state.`is`(BlockTags.WOOL_CARPETS) &&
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

    /** Whether you see one of its sides from where you stand. */
    fun isSeen(level: ClientLevel, player: Player, pos: BlockPos): Boolean {
        val eye = player.eyePosition
        return Direction.entries.any { side ->
            if (level.getBlockState(pos.relative(side)).canOcclude()) return@any false
            // The middle of that side, a bit outside.
            val face = Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(side.unitVec3i).scale(0.55))
            val way = ClipContext(eye, face, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player)
            level.clip(way).type == HitResult.Type.MISS
        }
    }
}
