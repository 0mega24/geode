package dev.omega24.geode.module.alerts

import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Alerts
import dev.omega24.geode.game.Incoming
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.decoration.ArmorStand

/**
 * A sound for each bite. The server hangs `!!!` over your own bobber then; it is looked up only while you fish.
 * After FishingHelper of Skyblocker (LGPL-3.0).
 */
fun Scope.bites(isOn: () -> Boolean) {
    var bites = false
    Incoming.tick.listen { game ->
        val now = isOn() && isBiting(game)
        if (now && !bites) Alerts.ding(BITE)
        bites = now
    }
}

private fun isBiting(game: Minecraft): Boolean {
    val hook = game.player?.fishing ?: return false
    return hook
        .level()
        .getEntitiesOfClass(ArmorStand::class.java, hook.boundingBox.inflate(NEAR)) {
            it.customName?.string?.contains("!!!") == true
        }.any { stand ->
            // Somebody may fish right beside you: the text belongs to the bobber that is nearest.
            game.level!!
                .players()
                .mapNotNull { it.fishing }
                .minByOrNull { it.distanceToSqr(stand) } === hook
        }
}

private const val NEAR = 2.0
private const val BITE = 1.6f
