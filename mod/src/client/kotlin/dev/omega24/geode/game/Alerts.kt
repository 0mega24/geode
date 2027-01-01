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

/**
 * Something you should know now. The alerts module decides how it looks and sounds; without it there is silence.
 * The next one [about] the same thing takes its place. With [isWhole] a long text has more rows and not smaller letters.
 */
data class Alert(
    val text: String,
    val weight: Weight = Weight.BIG,
    val about: String = text,
    val isWhole: Boolean = false,
)

object Alerts {
    val raised = Signal<Alert>()

    /** The text of each toast, for what would say the same. */
    val toasted = Signal<String>()

    fun raise(coded: String, weight: Weight = Weight.BIG) {
        if (weight != Weight.OFF) raised.send(Alert(coded, weight))
    }

    /** What would be a line in the chat, as a small one. */
    fun toast(coded: String, about: String) {
        raised.send(Alert(coded, Weight.SMALL, about, isWhole = true))
        toasted.send(coded)
    }

    fun ding(pitch: Float = 1f) =
        Minecraft
            .getInstance()
            .soundManager
            .play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), pitch))
}
