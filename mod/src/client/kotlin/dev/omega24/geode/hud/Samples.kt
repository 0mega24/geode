package dev.omega24.geode.hud

import kotlin.math.roundToInt

/** Made-up values for the parts that have nothing to say while you edit the HUD; they stand in `data/settings`. */
object Samples {
    /** Whether empty parts show them now. */
    var isOn: () -> Boolean = { false }

    private class Made(val look: PartStyle, val rows: CardRows)

    private val all: Map<String, List<CardRow>> by lazy {
        checkNotNull(Samples::class.java.getResource("/geode-settings/samples.txt")) { "no samples" }
            .readText()
            .lines()
            .filter { '=' in it && !it.startsWith('#') }
            .associate { line ->
                line.substringBefore('=').trim() to line.substringAfter('=').split(';').map(::row)
            }
    }
    private val made = HashMap<HudPart, Made>()

    fun of(name: String) = all[name].orEmpty()

    /** What [part] shows in place of nothing; null when it shows only its frame. */
    fun card(part: HudPart): CardRows? {
        if (!isOn()) return null
        made[part]?.takeIf { it.look === part.look }?.let { return it.rows }
        val rows = of(part.name).ifEmpty { return null }
        val width = if (part.hasCard) {
            (CardRows.CARD * part.look.wide).roundToInt()
        } else {
            minOf(
                CardRows.CARD,
                CardRows.wish(rows),
            )
        }
        return CardRows(rows, width, part.look).also { made[part] = Made(part.look, it) }
    }

    private fun row(text: String) = CardRow(text.substringBefore('|').trim(), text.substringAfter('|', "").trim())
}
