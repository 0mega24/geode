package dev.omega24.geode.hud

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
    override val visible get() = lines.isNotEmpty()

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
        val lines = lines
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
