package dev.omega24.geode.game

import dev.omega24.geode.core.Signal
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.sounds.SoundEvents

/** Something you should know now. The alerts module decides how it looks and sounds; without it there is silence. */
data class Alert(val text: String, val isLoud: Boolean = true)

object Alerts {
    val raised = Signal<Alert>()

    fun raise(coded: String, isLoud: Boolean = true) = raised.send(Alert(coded, isLoud))

    fun ding(pitch: Float = 1f) =
        Minecraft
            .getInstance()
            .soundManager
            .play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), pitch))
}
