package dev.omega24.geode.module.rates

import dev.omega24.geode.core.Dates
import dev.omega24.geode.data.NpcPrices
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.Times
import dev.omega24.geode.game.short
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.short
import dev.omega24.geode.module.rates.DropTable.Column
import dev.omega24.geode.ui.CanvasScreen
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.LayoutBuilder
import dev.omega24.geode.ui.components.MenuPage
import dev.omega24.geode.ui.components.NumberAt
import dev.omega24.geode.ui.components.PageFit
import dev.omega24.geode.ui.components.SideCard
import dev.omega24.geode.ui.components.Sides
import dev.omega24.geode.ui.components.StillParts
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.controls
import dev.omega24.geode.ui.components.exact
import dev.omega24.geode.ui.components.field
import dev.omega24.geode.ui.components.told
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

/** The items of this session as a table, and beside it what came last. Without [hasValue] no coins stand in it. */
class TableScreen(private val recent: Recent, hasValue: Boolean, private val parent: Screen?) :
    CanvasScreen("Session items"),
    CoversHud {
    private class Icon(name: String) {
        private val stack = SkyItems.named(name, 1)
        private val picture = ItemPicture()

        fun Canvas.draw(y: Int) = at(0f, y.toFloat(), 0.5f) { picture.draw(graphics, stack, 0, 0) }
    }

    private val table = DropTable()
    private val columns = Column.entries.filter { hasValue || it != Column.COINS }
    private val icons = HashMap<String, Icon>()
    private var rows = emptyList<DropTable.Row>()
    private var drops = emptyList<Recent.Drop>()
    private val search = EditBox(Minecraft.getInstance().font, 0, 0, 10, 9, Component.literal("Search items")).apply {
        setBordered(false)
        setResponder {
            table.words = it
            read()
        }
    }
    private val page =
        MenuPage(
            widths = WIDE..WIDE,
            sides = Sides(right = SideCard { recent() }),
            still = StillParts(top = { head() }),
            fit = PageFit(isFull = true),
        ) {
            if (rows.isEmpty()) {
                text(if (table.words.isEmpty()) "§7Nothing yet" else "§7No item with this name")
            } else {
                table()
            }
        }

    override fun init() = read()

    /** The game would go on to the next field when the window changes while you write. */
    override fun setInitialFocus() {
        focused = search
    }

    override fun onClose() = minecraft.gui.setScreen(parent)

    override fun tick() = read()

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double) = page.wheel(amount)

    private fun read() {
        val items = Session.items
        rows = table.read(
            items.names().map { name ->
                val total = items.total(name)
                DropTable.Row(name, total, items.perHour(total), total * NpcPrices.of(name))
            },
        )
        drops = recent.last(DROPS) { items.total(it) <= 0 }
        page.renew()
    }

    override fun Canvas.draw() = page.draw(this, clicks)

    private fun StyledComponents.head() = groups(
        ends(text("Session items"), text("§7${rows.size} in ${Times.minutes(Session.items.busy)}")),
        field(search, "Search items"),
        controls({ LayoutBuilder.LETTER }) { clicks, width ->
            val shown = shown(width)
            shown.forEachIndexed { i, column -> title(column, right(i, shown, width), clicks) }
        },
    )

    /** The name keeps its room: in a small window the columns at the end are left out. */
    private fun shown(width: Int) = columns.take(1 + ((width - NAME) / COLUMN).coerceAtLeast(1))

    /** The right edge of the column [i]; the name has the room that is left. */
    private fun right(i: Int, shown: List<Column>, width: Int) = width - (shown.size - 1 - i) * COLUMN

    private fun Canvas.title(column: Column, right: Int, clicks: Clickable) {
        val isName = column == Column.NAME
        val left = if (isName) 0 else right - COLUMN
        val isLit = clicks.over(left, 0, right - left, LayoutBuilder.LETTER)
        val isChosen = column == table.column
        val words = column.title + if (!isChosen) {
            ""
        } else if (table.isDown) {
            " ▼"
        } else {
            " ▲"
        }
        val color = if (isChosen) {
            Theme.title
        } else if (isLit) {
            Theme.text
        } else {
            Theme.quiet
        }
        if (isName) text(words, 0, 0, color) else textRight(words, right + 1, 0, color)
        clicks.spot(left, 0, right - left, LayoutBuilder.LETTER) {
            table.sort(column)
            read()
        }
    }

    private fun StyledComponents.table(): Box {
        val lines = controls({ rows.size * LINE }) { _, width ->
            val shown = shown(width)
            rows.forEachIndexed { i, row -> row(row, i, shown, width) }
        }
        return told(lines) { width ->
            val shown = shown(width)
            rows.flatMapIndexed { line, row ->
                shown.mapIndexedNotNull { i, column ->
                    val words = exact(row, column) ?: return@mapIndexedNotNull null
                    NumberAt(right(i, shown, width) - COLUMN, line * LINE, COLUMN, LayoutBuilder.LETTER, words)
                }
            }
        }
    }

    private fun exact(row: DropTable.Row, column: Column) = when (column) {
        Column.NAME -> null
        Column.TOTAL -> exact(row.total.toLong(), row.name)
        Column.HOUR -> row.hour?.let { "${exact(it.toLong(), row.name)} an hour" }
        Column.COINS -> if (row.coins > 0) exact(row.coins.toLong(), "coins") else null
    }

    private fun Canvas.row(row: DropTable.Row, line: Int, shown: List<Column>, width: Int) {
        val y = line * LINE
        with(icons.getOrPut(row.name) { Icon(row.name) }) { draw(y) }
        text(font.short(Theme.paint(row.name), right(0, shown, width) - ICON), ICON, y)
        for ((i, column) in shown.withIndex()) {
            val (number, color) = when (column) {
                Column.NAME -> continue
                Column.TOTAL -> row.total to Theme.text
                Column.HOUR -> row.hour to Theme.text
                Column.COINS -> row.coins.takeIf { it > 0 } to Theme.title
            }
            textRight(number?.let(::short) ?: "-", right(i, shown, width) + 1, y, color)
        }
    }

    /** As wide as a side can be, so it stays so when a longer name comes. */
    private fun StyledComponents.recent(): Box {
        val now = Dates.now()
        val rows = drops.map {
            val came = told(row("§a+${short(it.count)} §r${it.name}"), exact(it.count.toLong(), it.name))
            ends(came, row("§8${ago(now - it.time)}"))
        }
        val all = list("Recent", rows.ifEmpty { listOf(text("§7Nothing yet")) })
        return Box(ANY, 0) { all.lay(it) }
    }

    companion object {
        /** Minutes are enough, so the line stays still while you read it. */
        fun ago(ms: Long) = if (ms < MINUTE) "now" else Times.minutes(ms)

        private const val MINUTE = 60_000L
        private const val WIDE = 290
        private const val LINE = LayoutBuilder.LETTER + Space.NEAR
        private const val NAME = 64
        private const val COLUMN = 58
        private const val ICON = 8 + Space.APART
        private const val DROPS = 15
        private const val ANY = 10_000
    }
}
