package dev.omega24.geode.module.rates

import dev.omega24.geode.core.Dates
import dev.omega24.geode.data.NpcPrices
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.Times
import dev.omega24.geode.game.short
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.short
import dev.omega24.geode.module.rates.DropTable.Column
import dev.omega24.geode.ui.CanvasScreen
import dev.omega24.geode.ui.Clickable
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.MenuPage
import dev.omega24.geode.ui.components.PageFit
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.controls
import dev.omega24.geode.ui.components.field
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
    private val search = EditBox(Minecraft.getInstance().font, 0, 0, 10, 9, Component.literal("Find an item")).apply {
        setBordered(false)
        setResponder {
            table.words = it
            read()
        }
    }
    private val page =
        MenuPage(widths = WIDE..WIDE, side = { recent() }, top = { head() }, fit = PageFit(isFull = true)) {
            if (rows.isEmpty()) {
                text(if (table.words.isEmpty()) "§7Nothing yet" else "§7No item with this name")
            } else {
                controls({ rows.size * CardRow.LINE }) { _, width ->
                    rows.forEachIndexed { i, row -> row(row, i, width) }
                }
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
        controls({ CardRow.LINE }) { clicks, width ->
            columns.forEachIndexed { i, column -> title(column, i, width, clicks) }
        },
    )

    /** The right edge of the column [i]; the name has the room that is left. */
    private fun right(i: Int, width: Int) = width - (columns.size - 1 - i) * COLUMN

    private fun Canvas.title(column: Column, i: Int, width: Int, clicks: Clickable) {
        val right = right(i, width)
        val left = if (i == 0) 0 else right - COLUMN
        val isLit = clicks.over(left, 0, right - left, CardRow.LINE)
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
        if (i == 0) text(words, 0, 0, color) else textRight(words, right, 0, color)
        clicks.spot(left, 0, right - left, CardRow.LINE) {
            table.sort(column)
            read()
        }
    }

    private fun Canvas.row(row: DropTable.Row, line: Int, width: Int) {
        val y = line * CardRow.LINE
        with(icons.getOrPut(row.name) { Icon(row.name) }) { draw(y) }
        text(font.short(Theme.paint(row.name), right(0, width) - ICON), ICON, y)
        for ((i, column) in columns.withIndex()) {
            val (number, color) = when (column) {
                Column.NAME -> continue
                Column.TOTAL -> row.total to Theme.text
                Column.HOUR -> row.hour to Theme.text
                Column.COINS -> row.coins.takeIf { it > 0 } to Theme.title
            }
            textRight(number?.let(::short) ?: "-", right(i, width), y, color)
        }
    }

    /** As wide as a side can be, so it stays so when a longer name comes. */
    private fun StyledComponents.recent(): Box {
        val now = Dates.now()
        val rows = drops.map { ends(row(it.name), row("§a+${short(it.count)} §8${ago(now - it.time)}")) }
        val all = list("Recent", rows.ifEmpty { listOf(text("§7Nothing yet")) })
        return Box(ANY, 0) { all.lay(it) }
    }

    companion object {
        /** Minutes are enough, so the line stays still while you read it. */
        fun ago(ms: Long) = if (ms < MINUTE) "now" else Times.minutes(ms)

        private const val MINUTE = 60_000L
        private const val WIDE = 290
        private const val COLUMN = 58
        private const val ICON = 8 + Space.APART
        private const val DROPS = 15
        private const val ANY = 10_000
    }
}
