package dev.omega24.geode.module.chests

import dev.omega24.geode.core.Dates
import net.minecraft.core.BlockPos
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.phys.Vec3

/**
 * Where to look at to pick the lock of a chest: the middle of its sparks. And how many turns are done, of as many as the
 * last chest had. After CrystalsChestHighlighter of Skyblocker (LGPL-3.0).
 */
class Lock {
    private val sparks = HashMap<Vec3, Long>()
    private var done = 0
    private var needed = 0

    /** Such as `2/5`; empty before the first chest was open. */
    val turns get() = if (needed == 0) "" else "${done.coerceAtMost(needed)}/$needed"

    fun clear() {
        sparks.clear()
        done = 0
    }

    /** A turn is done only while you look at a chest ([isAtChest]). */
    fun hear(packet: Packet<*>, isAtChest: Boolean) {
        when (packet) {
            is ClientboundLevelParticlesPacket -> {
                if (packet.particle().type == ParticleTypes.CRIT) {
                    spark(Vec3(packet.x(), packet.y(), packet.z()), Dates.now())
                }
            }

            is ClientboundSoundPacket -> {
                when (packet.sound.value()) {
                    SoundEvents.EXPERIENCE_ORB_PICKUP -> if (isAtChest && packet.pitch == 1f) turned()
                    SoundEvents.VILLAGER_NO -> clear()
                    SoundEvents.CHEST_OPEN -> opened()
                }
            }
        }
    }

    fun spark(at: Vec3, now: Long) {
        sparks[at] = now
    }

    fun turned() {
        done++
        sparks.clear()
    }

    fun opened() {
        needed = done.coerceAtMost(MOST)
        clear()
    }

    /** Null while there are no sparks at [chest]. */
    fun spot(chest: BlockPos, now: Long): Vec3? {
        sparks.values.removeIf { now - it > GLOWS }
        val near = sparks.keys.filter { it.closerThan(Vec3.atCenterOf(chest), NEAR) }
        if (near.isEmpty()) return null
        return near.fold(Vec3.ZERO, Vec3::add).scale(1.0 / near.size)
    }

    private companion object {
        const val MOST = 5
        const val GLOWS = 250L
        const val NEAR = 0.8
    }
}
