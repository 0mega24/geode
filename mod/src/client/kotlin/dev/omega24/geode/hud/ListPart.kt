package dev.omega24.geode.hud

import dev.omega24.geode.core.plain

/** A card with a list. It draws the form that it has room for. */
abstract class ListPart(name: String, home: Zone, order: Int) : HudPart(name, home, order) {
    /** All that it would like to say; empty for no card. */
    protected abstract val lines: List<CardRow>

    final override val kind get() = PartKind.LIST
    override val hasCard get() = true
    override val comes get() = COMES
    override val hasForms get() = true
    private val way get() = layout.way?.value
    override val forms: Int get() {
        read()
        return most
    }
    override val width get() = wide(CardRows.CARD) + 2 * SIDE
    override val height: Int get() {
        read()
        return high + 2 * SIDE - 3
    }
    override val least get() = CardRows.LEAST
    override val visible get() = left.isNotEmpty()

    /** Whether you can hide single lines of it. One that has its own list of lines says no. */
    open val hidesLines get() = true

    /** The lines without those that you hid, made anew only when one of the two changes. */
    private val left: List<CardRow> get() {
        val lines = lines
        val hidden = layout.without?.value.orEmpty()
        if (hidden.isEmpty()) return lines
        if (lines !== all || hidden != without) {
            all = lines
            without = hidden
            val groups = Sections.of(lines.filterNot { hides(it.left) })
            shown = groups.flatMap { listOf(CardRow.SPACE) + it }.drop(1)
        }
        return shown
    }
    private var all: List<CardRow>? = null
    private var without = ""
    private var shown = emptyList<CardRow>()

    /** Whether you hid the line with this [name]. */
    fun hides(name: String) = layout.without?.run { nameIn(name, value) } == true

    private fun nameIn(name: String, hidden: String) =
        hidden.isNotEmpty() && Layout.LINES.split(hidden).any { it.equals(written(name), ignoreCase = true) }

    /** As it stands in the list, where a comma would make two of it. */
    private fun written(name: String) = name.plain.replace(',', ' ').trim()

    /** What you can do with the line that you point at, and with those that are away. */
    fun lineActions(row: CardRow?): List<PartAction> {
        val setting = layout.without ?: return emptyList()
        val name = written(row?.left.orEmpty())
        val hide = PartAction("Hide: $name") {
            setting.value = Layout.LINES.join(Layout.LINES.split(setting.value) + name)
        }
        val back = PartAction("Show all lines") { setting.value = "" }
        return listOfNotNull(hide.takeIf { name.isNotEmpty() }, back.takeIf { setting.value.isNotEmpty() })
    }

    // Asked for more than once in a frame, and other lines come only now and then.
    private var of: List<CardRow>? = null
    private var ofForm = 0
    private var ofWay: String? = null
    private var ofLook: PartStyle? = null
    private var short = emptyList<CardRow>()
    private var rows: CardRows? = null
    private var most = 0
    private var high = 0
    private var drawn: CardRows? = null

    /** [down] is how far down in the card, from 0 to 1. */
    fun rowAt(down: Float) = drawn?.let { it.rowAt((down * (it.height + 2 * SIDE - 3)).toInt() - SIDE) }

    private fun read() {
        val lines = left
        if (of !== lines || ofWay != way) most = Sections.forms(lines, way)
        if (of === lines && ofForm == form && ofWay == way && ofLook === look) return
        of = lines
        ofForm = form
        ofWay = way
        ofLook = look
        rows = null
        short = Sections.short(lines, form, way)
        high = short.sumOf { CardRows.high(it, look) }
    }

    override fun Canvas.draw() {
        read()
        val rows = (rows ?: CardRows(short, wide(CardRows.CARD), look).also { rows = it }).within(room - 2 * SIDE + 3)
        if (card) tile(width, rows.height + 2 * SIDE - 3)
        rows.draw(this, SIDE, SIDE)
        drawn = rows
    }

    private companion object {
        const val SIDE = 6
        val COMES = mapOf<Trait<*>, String>(
            Style.NUMBERS to "full",
            Style.VALUES to "at the edge",
            Style.WIDE to "100",
            Style.TALL to "100",
        )
    }
}
