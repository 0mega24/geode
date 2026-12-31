package dev.omega24.geode.module.chat

import dev.omega24.geode.core.Dates
import net.minecraft.client.Minecraft

/**
 * Who was near you a moment ago: one that died is away at once. The idea, the blocks and the time are from
 * PlayerDeathMessages of SkyHanni (LGPL-2.1).
 */
class Seen {
    private val last = HashMap<String, Long>()

    fun look(game: Minecraft) {
        val you = game.player ?: return
        val now = Dates.now()
        last.values.removeIf { now - it > KEPT_MS }
        for (player in game.level?.players().orEmpty()) {
            if (player.distanceToSqr(you) < BLOCKS * BLOCKS) last[player.gameProfile.name] = now
        }
    }

    fun has(name: String) = last[name].let { it != null && Dates.now() - it <= KEPT_MS }

    private companion object {
        const val BLOCKS = 25.0
        const val KEPT_MS = 30_000L
    }
}
