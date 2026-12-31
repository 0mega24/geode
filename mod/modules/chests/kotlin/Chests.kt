package dev.omega24.geode.module.chests

import dev.omega24.geode.core.Dates
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket
import net.minecraft.network.protocol.game.ClientboundSoundPacket
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.ChestBlockEntity
import net.minecraft.world.level.block.state.BlockState

/**
 * Which chests are yours and when they go; after PowderChestTimer of SkyHanni (LGPL-2.1). A chest is yours when the game
 * said so within a moment of it: by the line that only you get, as in CrystalsChestHighlighter of Skyblocker (LGPL-3.0),
 * or by the sound that only you hear. The chests of nature have neither.
 */
class Chests {
    /** When each one is gone, in milliseconds. */
    val ends = LinkedHashMap<BlockPos, Long>()

    /** Those that came a moment ago and that nothing was said about. */
    private val fresh = LinkedHashMap<BlockPos, Long>()
    private var told: Long? = null

    fun clear() {
        ends.clear()
        fresh.clear()
        told = null
    }

    fun hear(packet: Packet<*>) {
        when (packet) {
            is ClientboundBlockUpdatePacket -> {
                change(packet.pos, packet.blockState)
            }

            is ClientboundSectionBlocksUpdatePacket -> {
                packet.runUpdates { at, state -> change(at.immutable(), state) }
            }

            is ClientboundSoundPacket -> {
                val found = packet.sound.value() == SoundEvents.PLAYER_LEVELUP && packet.pitch == 1f
                if (found && packet.volume == 1f) found(Dates.now())
            }
        }
    }

    private fun change(at: BlockPos, state: BlockState) {
        if (state.block !== Blocks.CHEST) return gone(at)
        val me = Minecraft.getInstance().player ?: return
        if (at.closerToCenterThan(me.position(), REACH)) came(at, Dates.now())
    }

    fun gone(at: BlockPos) {
        ends.remove(at)
        fresh.remove(at)
    }

    fun came(at: BlockPos, now: Long) {
        if (at in ends) return
        if (told?.let { now - it < MOMENT } == true) {
            told = null
            ends[at] = now + LASTS
        } else {
            fresh[at] = now
        }
    }

    /** You dug one out. The line and the sound come before or after the chest, and both are about the same one. */
    fun found(now: Long) {
        fresh.values.removeIf { now - it >= MOMENT }
        val chest = fresh.keys.lastOrNull()
        if (chest != null) {
            fresh.clear()
            ends[chest] = now + LASTS
        } else if (ends.values.none { now + LASTS - it < MOMENT }) {
            told = now
        }
    }

    /** Forgets those that are open or gone. */
    fun look(game: Minecraft) {
        val level = game.level ?: return clear()
        val now = Dates.now()
        ends.entries.removeIf { (at, end) ->
            now > end || ((level.getBlockEntity(at) as? ChestBlockEntity)?.getOpenNess(1f) ?: 0f) > 0f
        }
    }

    private companion object {
        const val REACH = 15.0
        const val MOMENT = 500L
        const val LASTS = 60_000L
    }
}
