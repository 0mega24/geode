package dev.omega24.geode.game

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Signal
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.sounds.SoundEvents

/** How much an alert may disturb you. */
enum class Weight {
    OFF,

    /** Good to know: a small card without a sound. */
    SMALL,

    /** Do something now, or be happy: large, with a sound. */
    BIG,
    ;

    val word = name.lowercase()

    companion object {
        val KIND = Kind.Choice(entries.map { it.word })

        fun of(word: String) = entries.first { it.word == word }
    }
}

/** Something you should know now. The alerts module decides how it looks and sounds; without it there is silence. */
data class Alert(val text: String, val weight: Weight = Weight.BIG)

object Alerts {
    val raised = Signal<Alert>()

    fun raise(coded: String, weight: Weight = Weight.BIG) {
        if (weight != Weight.OFF) raised.send(Alert(coded, weight))
    }

    fun ding(pitch: Float = 1f) =
        Minecraft
            .getInstance()
            .soundManager
            .play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), pitch))
}
