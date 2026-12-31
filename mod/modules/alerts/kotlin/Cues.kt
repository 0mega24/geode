package dev.omega24.geode.module.alerts

import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Alerts
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.WorldRenderTweaks.look
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SoundInstance
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.entity.decoration.ArmorStand
import kotlin.math.abs

/**
 * Our sound for each bite, in place of the pling of Hypixel. The server hangs `!!!` over your own bobber then; it is
 * looked up only while you fish. After FishingHelper of Skyblocker (LGPL-3.0).
 *
 * The pling comes before or after the `!!!`, and Hypixel uses it for other things too. So one waits for the `!!!`, and
 * without it plays a moment late.
 */
fun Scope.bites(isOn: () -> Boolean) {
    var bites = false
    var ticks = 0
    var kept: SoundInstance? = null
    var keptAt = 0
    // Until then the pling of a bite that has sounded already can still come.
    var dueUntil = 0
    var plays = false

    fun giveBack() {
        val sound = kept ?: return
        kept = null
        plays = true
        Minecraft.getInstance().soundManager.play(sound)
        plays = false
    }
    look(WorldRenderTweaks::keepsSound) { sound: SoundInstance ->
        if (plays || !isOn() || Minecraft.getInstance().player?.fishing == null || !isPling(sound)) return@look false
        if (ticks < dueUntil) {
            dueUntil = 0
        } else {
            giveBack()
            kept = sound
            keptAt = ticks
        }
        true
    }
    GameEvents.tick.listen { game ->
        ticks++
        val now = isOn() && isBiting(game)
        if (now && !bites) {
            if (kept == null) dueUntil = ticks + WAIT
            kept = null
            Alerts.ding(BITE)
        }
        bites = now
        if (ticks - keptAt >= WAIT) giveBack()
    }
}

/** The one of a bite: full volume and normal pitch, which ours never has. */
private fun isPling(sound: SoundInstance): Boolean {
    if (sound.identifier != SoundEvents.NOTE_BLOCK_PLING.value().location) return false
    // The game does it only after this question, and the numbers need it.
    sound.getOrResolve(Minecraft.getInstance().soundManager) ?: return false
    return abs(sound.pitch - 1) < SAME && abs(sound.volume - 1) < SAME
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
private const val SAME = 0.01f

/** Ticks. In the recordings a pling was up to 0.3 s ahead of the `!!!`. */
private const val WAIT = 7
