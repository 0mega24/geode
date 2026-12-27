package dev.omega24.geode.game

/**
 * The key press or click that the game handles at this moment. Hypixel wants one action of the player behind each
 * thing that a mod sends, so whoever sends takes the press, and it is gone.
 */
object Press {
    private var isFree = false

    fun begin() {
        isFree = true
    }

    fun end() {
        isFree = false
    }

    internal fun take() = isFree.also { isFree = false }
}
