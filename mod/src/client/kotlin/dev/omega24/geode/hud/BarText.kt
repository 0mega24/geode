package dev.omega24.geode.hud

/** How the bars of health and mana are drawn and written; the module of the bars asks for it. */
object BarText {
    /** Where a bar is full last. */
    enum class Fill(val word: String) { LEFT("from the left"), RIGHT("from the right"), MIDDLE("from the middle") }

    /** What stands between the amount and its maximum. */
    enum class Between(val word: String, val text: String?) {
        SLASH("/", "/"),
        SPACED("spaced /", " / "),
        LINE("|", " | "),
        NONE("no maximum", null),
    }

    var fill = Fill.LEFT
    var between = Between.SLASH

    /** Whether the health has its maximum behind it as well. */
    var hasHealthMaximum = false
    var isSmooth = false

    /** Names for [Theme.named]; an unknown one is the colour of the theme. */
    var healthColor = ""
    var manaColor = ""
    val health get() = Theme.named(healthColor) ?: Theme.health
    val mana get() = Theme.named(manaColor) ?: Theme.mana

    /** Where a filled part of [size] starts in a bar of [room]. */
    fun start(room: Int, size: Int) = when (fill) {
        Fill.LEFT -> 0
        Fill.RIGHT -> room - size
        Fill.MIDDLE -> (room - size) / 2
    }

    fun write(now: String, most: String) = between.text?.let { "$now$it$most" } ?: now

    fun reset() {
        fill = Fill.LEFT
        between = Between.SLASH
        hasHealthMaximum = false
        isSmooth = false
        healthColor = ""
        manaColor = ""
    }
}
