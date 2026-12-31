package dev.omega24.geode.hud

/** A card whose module writes each row as `left|right`, as often as it likes; empty for no card. */
class NoteCard(name: String, order: Int) : ListPart(name, Zone.NOTES, order) {
    private var shown = emptyList<String>()
    override var lines = emptyList<CardRow>()
        private set
    override val hasMenuChoice get() = true
    override val inMenus get() = false

    fun set(rows: List<String>) {
        if (rows == shown) return
        shown = rows
        lines = rows.map { CardRow(it.substringBefore('|'), it.substringAfter('|')) }
    }
}
