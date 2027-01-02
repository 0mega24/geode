package dev.omega24.geode.game

import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult

/** What you want to show to others: far away too, as it is what you see and not what you reach. */
object LookedAt {
    private const val FAR = 120.0
    const val NOTHING = "§cNothing there within 120 blocks"

    fun block(): BlockPos? {
        val hit = Minecraft.getInstance().player?.pick(FAR, 1f, false) as? BlockHitResult
        return hit?.takeIf { it.type != HitResult.Type.MISS }?.blockPos
    }
}
