package dev.omega24.geode.module.chat

import dev.omega24.geode.hud.Voice

/** How much of a kind of message you want to see. With a [voice] all of them have that one. */
enum class Show(val voice: Voice? = null) {
    FULL,

    /** Short, and as loud as the kind of each line is. */
    AUTO,
    LOUD(Voice.LOUD),
    NORMAL(Voice.NORMAL),
    QUIET(Voice.QUIET),
    HIDDEN,

    /** As a small alert in place of the line. */
    TOAST,
    ;

    val word = name.lowercase()

    companion object {
        /** What the quiet voice was called when it was a size. */
        const val SMALL = "small"

        fun of(word: String) = if (word == SMALL) QUIET else entries.find { it.word == word } ?: AUTO
    }
}
