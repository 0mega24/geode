package dev.omega24.geode.module.chests

import dev.omega24.geode.core.Dates
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.ChestBlockEntity
import net.minecraft.world.level.block.state.BlockState

/**
 * Which chests are yours and when they go; after PowderChestTimer of SkyHanni (LGPL-2.1). A chest is yours when a line
 * that only you get says so within a moment of it, as in CrystalsChestHighlighter of Skyblocker (LGPL-3.0). Each line is
 * about one chest, and those of nature and of others have none.
 */
class Chests {
    /** When each one is gone, in milliseconds. */
    val ends = LinkedHashMap<BlockPos, Long>()

    /** Those that came a moment ago and that nothing was said about. */
    private val fresh = LinkedHashMap<BlockPos, Long>()

    /** When the lines came whose chest is not there yet. */
    private val told = ArrayDeque<Long>()

    fun clear() {
        ends.clear()
        fresh.clear()
        told.clear()
    }

    fun hear(packet: Packet<*>) {
        when (packet) {
            is ClientboundBlockUpdatePacket -> {
                change(packet.pos, packet.blockState)
            }

            is ClientboundSectionBlocksUpdatePacket -> {
                packet.runUpdates { at, state -> change(at.immutable(), state) }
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
        told.removeAll { now - it >= MOMENT }
        if (told.removeFirstOrNull() == null) fresh[at] = now else ends[at] = now + LASTS
    }

    /** You dug one out. This comes before or after the chest itself. */
    fun found(now: Long) {
        fresh.values.removeIf { now - it >= MOMENT }
        val chest = fresh.keys.lastOrNull()
        if (chest == null) {
            told += now
        } else {
            fresh -= chest
            ends[chest] = now + LASTS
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
        const val MOMENT = 1000L
        const val LASTS = 60_000L
    }
}
