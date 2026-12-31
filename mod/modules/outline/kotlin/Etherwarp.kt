package dev.omega24.geode.module.outline

import dev.omega24.geode.game.Mobs
import dev.omega24.geode.game.hidden
import dev.omega24.geode.game.skyId
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.EmptyBlockGetter
import net.minecraft.world.level.block.AbstractBannerBlock
import net.minecraft.world.level.block.AbstractCauldronBlock
import net.minecraft.world.level.block.BasePressurePlateBlock
import net.minecraft.world.level.block.BubbleColumnBlock
import net.minecraft.world.level.block.ButtonBlock
import net.minecraft.world.level.block.ChestBlock
import net.minecraft.world.level.block.ComparatorBlock
import net.minecraft.world.level.block.EnderChestBlock
import net.minecraft.world.level.block.FlowerPotBlock
import net.minecraft.world.level.block.HopperBlock
import net.minecraft.world.level.block.LadderBlock
import net.minecraft.world.level.block.LeverBlock
import net.minecraft.world.level.block.NetherWartBlock
import net.minecraft.world.level.block.RedstoneTorchBlock
import net.minecraft.world.level.block.RepeaterBlock
import net.minecraft.world.level.block.SignBlock
import net.minecraft.world.level.block.SkullBlock
import net.minecraft.world.level.block.TrapDoorBlock
import net.minecraft.world.level.block.TripWireHookBlock
import net.minecraft.world.level.block.WallSkullBlock
import net.minecraft.world.level.block.piston.PistonHeadBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sign

/**
 * The block that an etherwarp hits, and whether there is room on it. The walk from block to block and the list of
 * blocks that it goes through are from Etherwarp of Odin (BSD-3-Clause). It only shows; it never aims or clicks.
 */
object Etherwarp {
    class Target(val at: BlockPos, val works: Boolean)

    private const val REACH = 57
    private const val SNEAKING_EYES = 1.27

    /** Null when the item in the hand would not do an etherwarp now. */
    fun target(player: Player, level: ClientLevel, hit: HitResult?): Target? {
        val stack = player.mainHandItem
        val isConduit = stack.skyId == "ETHERWARP_CONDUIT"
        if (!isConduit && !player.isShiftKeyDown) return null
        val data = stack.hidden ?: return null
        if (!isConduit && data.getIntOr("ethermerge", 0) != 1) return null
        val reach = REACH + data.getIntOr("tuned_transmission", 0)
        val start = player.position().add(0.0, SNEAKING_EYES, 0.0)
        val target = walk(level, start, start.add(player.lookAngle.scale(reach.toDouble())))
        return if (target != null && takesClick(level, hit)) Target(target.at, works = false) else target
    }

    /** What is within your reach gets the click before the item does. The list is from TeleportUtils of NoammAddons. */
    private fun takesClick(level: ClientLevel, hit: HitResult?) = when (hit) {
        is EntityHitResult -> Mobs.isNpc(hit.entity)
        is BlockHitResult -> hit.type == HitResult.Type.BLOCK && takesClick(level.getBlockState(hit.blockPos))
        else -> false
    }

    fun takesClick(state: BlockState) = when (state.block) {
        is ChestBlock, is EnderChestBlock, is HopperBlock, is AbstractCauldronBlock, is LeverBlock, is ButtonBlock,
        is TrapDoorBlock,
        -> true

        else -> false
    }

    fun walk(level: BlockGetter, start: Vec3, end: Vec3): Target? {
        val way = end.subtract(start)
        val from = doubleArrayOf(start.x, start.y, start.z)
        val direction = doubleArrayOf(way.x, way.y, way.z)
        val at = IntArray(3) { floor(from[it]).toInt() }
        val last = intArrayOf(floor(end.x).toInt(), floor(end.y).toInt(), floor(end.z).toInt())
        val step = IntArray(3) { sign(direction[it]).toInt() }
        val each = DoubleArray(3) { abs(1.0 / direction[it]) }
        val next = DoubleArray(3) { (if (step[it] < 0) from[it] - at[it] else at[it] + 1 - from[it]) * each[it] }
        var left = (0..2).sumOf { abs(last[it] - at[it]) }
        while (true) {
            val pos = BlockPos(at[0], at[1], at[2])
            val state = level.getBlockState(pos)
            if (!state.isPassable) {
                val feet = pos.above(state.height)
                return Target(
                    pos,
                    !level.getBlockState(feet).isInTheWay && !level.getBlockState(feet.above()).isInTheWay,
                )
            }
            if (left-- == 0) return null
            val axis = (0..2).minBy { next[it] }
            next[axis] += each[axis]
            at[axis] += step[axis]
        }
    }

    private val BlockState.shape get() = getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)
    private val BlockState.height get() = max(1, ceil(shape.max(Direction.Axis.Y)).toInt())

    private val BlockState.hasNoBody
        get() = block.let {
            it is SignBlock || it is AbstractBannerBlock || it is TripWireHookBlock || it is BasePressurePlateBlock
        }

    private val BlockState.isPassable: Boolean
        get() = !hasNoBody && when (block) {
            is ButtonBlock, is SkullBlock, is WallSkullBlock, is LadderBlock, is BubbleColumnBlock, is FlowerPotBlock,
            is PistonHeadBlock, is LeverBlock, is NetherWartBlock, is ComparatorBlock, is RedstoneTorchBlock,
            is RepeaterBlock,
            -> true

            else -> shape.isEmpty
        }

    private val BlockState.isInTheWay: Boolean
        get() = (!isPassable && !hasNoBody) || when (block) {
            is SkullBlock, is WallSkullBlock, is ComparatorBlock,
            is RepeaterBlock, is FlowerPotBlock, is LadderBlock,
            -> true

            else -> false
        }
}
