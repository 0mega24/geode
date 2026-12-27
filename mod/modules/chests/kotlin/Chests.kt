package dev.omega24.geode.module.chests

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

/** Which chests are yours and when they go; after PowderChestTimer of SkyHanni (LGPL-2.1). */
class Chests {
    /** When each one is gone, in milliseconds. */
    val ends = LinkedHashMap<BlockPos, Long>()
    private var sound = 0L

    fun clear() = ends.clear()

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
                if (found && packet.volume == 1f) sound = System.currentTimeMillis()
            }
        }
    }

    private fun change(at: BlockPos, state: BlockState) {
        if (state.block !== Blocks.CHEST) {
            ends.remove(at)
            return
        }
        val game = Minecraft.getInstance()
        val me = game.player ?: return
        if (at in ends || !at.closerToCenterThan(me.position(), REACH)) return
        val now = System.currentTimeMillis()
        // With others around, only the sound that you alone hear says whose it is.
        val alone = game.level?.players()?.none { it !== me && it.closerThan(me, OTHERS) } == true
        if (alone || now - sound < SOUND) ends[at] = now + LASTS
    }

    /** Forgets those that are open or gone. */
    fun look(game: Minecraft) {
        val level = game.level ?: return clear()
        val now = System.currentTimeMillis()
        ends.entries.removeIf { (at, end) ->
            now > end || ((level.getBlockEntity(at) as? ChestBlockEntity)?.getOpenNess(1f) ?: 0f) > 0f
        }
    }

    private companion object {
        const val REACH = 15.0
        const val OTHERS = 25.0
        const val SOUND = 200L
        const val LASTS = 60_000L
    }
}
