package dev.omega24.geode.game

/** Reads the parts of the tab list. Each part is a heading with indented lines below it. */
object TabList {
    data class Commission(val name: String, val percent: Float)

    private val PLAYERS = Regex("""^\s*Players \((\d+)\)""")
    private val COMMISSION = Regex("""^\s*(.+): (?:([\d.]+)%|DONE)\s*$""")

    /** Lobby sizes that differ from the usual 24. */
    private val sizes =
        mapOf(
            "Hub" to 26,
            "Dwarven Mines" to 26,
            "The End" to 28,
            "Jerry's Workshop" to 27,
            "Backwater Bayou" to 16,
            "Lotus Atoll" to 16,
            "Moonglade Marsh" to 12,
            "Dark Auction" to 12,
            "Catacombs" to 5,
            "Kuudra" to 4,
            "Mineshaft" to 4,
            "Critter Safari" to 4,
        )

    fun section(tab: List<String>, heading: String) =
        tab.dropWhile { it.trim() != "$heading:" }.drop(1).takeWhile { it.startsWith(" ") && it.isNotBlank() }

    fun commissions(tab: List<String>) =
        section(tab, "Commissions").mapNotNull { line ->
            COMMISSION.find(line)?.let { Commission(it.groupValues[1], it.groupValues[2].toFloatOrNull() ?: 100f) }
        }

    /** Such as `19/24`; empty when the list does not say it. */
    fun players(tab: List<String>, island: String): String {
        val now = tab.firstNotNullOfOrNull { PLAYERS.find(it)?.groupValues?.get(1) } ?: return ""
        val size = if (tab.any { "Server: mega" in it }) 60 else sizes[island] ?: 24
        return if (island in OWN) now else "$now/$size"
    }

    private val OWN = setOf("Private Island", "Garden")
}
