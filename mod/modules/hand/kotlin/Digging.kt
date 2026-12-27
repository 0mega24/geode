package dev.omega24.geode.module.hand

import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult

/**
 * Watches how long your blocks take. The server breaks them in SkyBlock, so the game itself does not know; what the
 * last ones of a kind took is the best guess for the next.
 */
class Digging {
    private val pace = Pace()
    private val known = HashMap<Block, Float>()
    private var at: BlockPos? = null
    private var state: BlockState? = null
    private var ticks = 0
    private var isOver = true

    fun tick(game: Minecraft) {
        val level = game.level ?: return stop()
        val old = at
        val was = state
        if (old != null && was != null && level.getBlockState(old).block != was.block) {
            known.merge(was.block, ticks.coerceAtLeast(1).toFloat()) { a, b -> (a + b) / 2 }
            at = null
        }
        val new = target(game)
        if (new == null) {
            at = null
            if (!isOver) isOver = pace.finish()
            return
        }
        if (new != at) {
            at = new
            state = level.getBlockState(new)
            ticks = 0
            pace.block(known[state!!.block])
        }
        isOver = false
        ticks++
        pace.tick()
    }

    private fun stop() {
        at = null
        isOver = true
    }

    private fun target(game: Minecraft): BlockPos? {
        val hit = game.hitResult as? BlockHitResult ?: return null
        val isDigging = game.options.keyAttack.isDown && game.gui.screen() == null && game.player?.isUsingItem == false
        if (!isDigging || hit.type != HitResult.Type.BLOCK) return null
        return hit.blockPos.takeIf { game.level?.getBlockState(it)?.isAir == false }
    }

    /** Null while you do not dig: then it is the swing of the game. */
    fun swing(partial: Float) = if (isOver) null else pace.at(partial)
}
