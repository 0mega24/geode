package dev.omega24.geode.game

/**
 * The key press or click that the game handles at this moment. Hypixel wants one action of the player behind each
 * thing that a mod sends, so whoever sends takes the press, and it is gone.
 */
object OneActionPerPress {
    private var isFree = false
    private var kept = ""

    fun begin() {
        isFree = true
    }

    fun end() {
        isFree = false
    }

    internal fun take() = isFree.also { isFree = false }

    /** Saves this press for the moment when you let go of [key]. It is still one press: nothing else can use it. */
    fun keep(key: String) {
        kept = if (take()) key else ""
    }

    /** The kept press is lost, such as when a menu opened in between. */
    fun drop() {
        kept = ""
    }

    internal fun wasKept(key: String) = (kept == key && key.isNotEmpty()).also { if (it) kept = "" }
}
