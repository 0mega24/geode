package dev.omega24.geode.module.outline

import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import kotlin.math.abs

/**
 * The spot of the perk Precision Mining on the block that you mine. After PrecisionMiningHighlight of SkyHanni
 * (LGPL-2.1): a single crit particle, or a green one while you aim at it. In recordings it stands 0.1 before a side
 * and comes again after 5 ticks at most. Without the perk there is no particle, and so no mark.
 */
class Precise {
    /** A flat square on the side of the block; null when there is none. */
    var mark: AABB? = null
        private set
    var isHit = false
        private set
    private var at = BlockPos.ZERO
    private var state: BlockState? = null
    private var left = 0

    fun hear(packet: Packet<*>, game: Minecraft) {
        if (packet !is ClientboundLevelParticlesPacket || packet.count() != 1 || packet.xDist() != 0f) return
        val kind = packet.particle().type
        if (kind != ParticleTypes.CRIT && kind != ParticleTypes.HAPPY_VILLAGER) return
        // Only that of your own block: those beside you have theirs.
        val hit = game.hitResult as? BlockHitResult ?: return
        if (!game.options.keyAttack.isDown || hit.type == HitResult.Type.MISS) return
        val now = game.level?.getBlockState(hit.blockPos) ?: return
        val shape = now.getShape(game.level!!, hit.blockPos)
        if (shape.isEmpty) return
        mark = on(shape.bounds().move(hit.blockPos), Vec3(packet.x(), packet.y(), packet.z())) ?: return
        isHit = kind == ParticleTypes.HAPPY_VILLAGER
        at = hit.blockPos
        state = now
        left = LASTS
    }

    /** It goes with the block, and when you stop. */
    fun tick(level: ClientLevel?) {
        if (mark != null && (--left < 0 || level?.getBlockState(at) !== state)) mark = null
    }

    companion object {
        /** Ticks: a bit longer than from one particle to the next. */
        private const val LASTS = 8

        /** Blocks: how far the particle is from the side, half of the mark, and how far the mark stands out. */
        private const val BEFORE = 0.1
        private const val SIZE = 0.13
        private const val OUT = 0.004
        private const val EXACT = 0.02

        /** The mark on the side of this block that the particle stands before; null when it is at another block. */
        fun on(block: AABB, at: Vec3): AABB? {
            val side = Direction.entries.firstOrNull { side ->
                val out = if (side.axisDirection == Direction.AxisDirection.POSITIVE) {
                    at.get(side.axis) - block.max(side.axis)
                } else {
                    block.min(side.axis) - at.get(side.axis)
                }
                abs(out - BEFORE) < EXACT
            } ?: return null
            val point = at.subtract(Vec3.atLowerCornerOf(side.unitVec3i).scale(BEFORE))
            if (!block.inflate(EXACT).contains(point)) return null
            // Near an edge it is cut, so that nothing of it hangs in the air.
            return AABB.ofSize(point, SIZE * 2, SIZE * 2, SIZE * 2).intersect(block.inflate(OUT)).let {
                when (side) {
                    Direction.UP -> it.setMinY(block.maxY)
                    Direction.DOWN -> it.setMaxY(block.minY)
                    Direction.SOUTH -> it.setMinZ(block.maxZ)
                    Direction.NORTH -> it.setMaxZ(block.minZ)
                    Direction.EAST -> it.setMinX(block.maxX)
                    Direction.WEST -> it.setMaxX(block.minX)
                }
            }
        }
    }
}
