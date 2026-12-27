package dev.omega24.geode.module.scoreboard

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.SidebarLine.Kind
import dev.omega24.geode.game.Sidebars
import dev.omega24.geode.game.Stats
import dev.omega24.geode.game.TabList
import dev.omega24.geode.game.plain
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.hide
import dev.omega24.geode.hud.show
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.network.chat.Component
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** The sidebar in the Geode look, without the lines that another part shows. */
class Main : Module() {
    override val help = "the scoreboard as a card at the left"

    override fun Scope.start() {
        val board = Board()
        hide(VanillaHudElements.SCOREBOARD)
        Stats.sidebarRead.listen { board.changed() }
        Boards.tabChanged.listen { board.changed() }
        Boards.placeChanged.listen { board.changed() }
        Theme.changed.listen { board.changed() }
        show(board)
    }
}

private class Board : HudPart("scoreboard", Zone.LEFT, 0) {
    private class Row(
        val left: Component,
        val right: Component,
        val height: Int = LINE,
        val icon: ItemStack? = null,
        /** How full the line below the text is; negative for no line. */
        val meter: Float = -1f,
    )

    private fun row(left: String, right: String = "", icon: ItemStack? = null) =
        Row(Theme.paint(left), Theme.paint(right), icon = icon)

    override val hasCard get() = true
    override val width get() = 134
    override val height get() = refresh().sumOf { it.height } + 2 * TOP - 3
    override val visible get() = refresh().isNotEmpty()

    private var rows = emptyList<Row>()
    private var stale = true
    private var owners = -1

    fun changed() {
        stale = true
    }

    private fun refresh(): List<Row> {
        if (!stale && owners == Sidebars.version) return rows
        stale = false
        owners = Sidebars.version
        val tab = Boards.tab.map { it.plain }
        val groups = mutableListOf(listOfNotNull(header(tab)) + powder(tab), commissions(tab))
        // The sidebar has its own groups, with an empty line between them.
        val group = mutableListOf<Row>()
        for (line in Stats.sidebar) {
            if (line.kind == Kind.BLANK) {
                groups += group.toList()
                group.clear()
            } else if (line.kind !in NEVER && !Sidebars.isOwned(line.kind) && powderName(line.text) == null) {
                group += read(line.text)
            }
        }
        groups += group
        rows = groups.filter { it.isNotEmpty() }.flatMap { listOf(SPACE) + it }.drop(1)
        return rows
    }

    /** The island in its own colour, and how full the lobby is. */
    private fun header(tab: List<String>): Row? {
        val island = Boards.place.island
        if (island.isEmpty()) return null
        return row("§${ISLAND_COLORS[island] ?: 'e'}$island", "§a${TabList.players(tab, island)}")
    }

    /** From the sidebar, or from the tab list on islands where the sidebar does not have it. */
    private fun powder(tab: List<String>): List<Row> {
        val sidebar = Stats.sidebar.map { it.text }.filter { powderName(it) != null }
        return sidebar.ifEmpty { TabList.section(tab, "Powders") }.mapNotNull { line ->
            val powder = POWDERS[powderName(line)] ?: return@mapNotNull null
            row(
                "§f${powderName(line)}",
                "§${powder.color}${line.substringAfterLast(": ").replace(CODES, "")}",
                powder.icon,
            )
        }
    }

    private fun powderName(line: String) = POWDER.find(line.replace(CODES, ""))?.groupValues?.get(1)

    private fun commissions(tab: List<String>): List<Row> {
        val all = TabList.commissions(tab)
        if (all.isEmpty()) return emptyList()
        val (done, open) = all.partition { it.percent >= 100 }
        return listOf(row("§eCommissions", "§7${done.size} of ${all.size}")) +
            open.map {
                val percent = "%.1f".format(it.percent).removeSuffix(".0")
                Row(Theme.paint("§f${it.name}"), Theme.paint("§f$percent%"), LINE + 5, meter = it.percent / 100)
            }
    }

    private fun read(line: String): Row {
        val text = line.trim()
        val cut = text.indexOf(": ")
        if (cut < 0) return row(text)
        // The value goes to the right edge and keeps the colour that was running.
        val color = CODES
            .findAll(text.substring(0, cut + 2))
            .lastOrNull()
            ?.value
            .orEmpty()
        return row(text.substring(0, cut), color + text.substring(cut + 2))
    }

    override fun Canvas.draw() {
        if (card) tile(width, height)
        var y = TOP
        for (row in rows) {
            var x = SIDE
            row.icon?.let {
                at(x.toFloat(), y.toFloat(), 0.5f) { graphics.item(it, 0, 0) }
                x += 11
            }
            text(row.left, x, y)
            textRight(row.right, width - SIDE, y)
            if (row.meter >= 0) meter(SIDE, y + 10, width - 2 * SIDE, row.meter, Theme.pink)
            y += row.height
        }
    }

    private class Powder(val color: Char, item: Item) {
        // Items are not ready yet when the modules start.
        val icon by lazy { ItemStack(item) }
    }

    private companion object {
        const val SIDE = 6
        const val TOP = 6
        const val LINE = 11
        val SPACE = Row(Component.empty(), Component.empty(), 6)
        val NEVER = setOf(Kind.TITLE, Kind.LOBBY, Kind.ADDRESS)
        val CODES = Regex("§.")
        val POWDER = Regex("""^\W*(Gemstone|Mithril|Glacite)(?: Powder)?: [\d,]+""")

        // shortcut: the nearest vanilla items, until the user's own icons exist.
        val POWDERS =
            mapOf(
                "Gemstone" to Powder('d', Items.DYE.red()),
                "Mithril" to Powder('a', Items.IRON_INGOT),
                "Glacite" to Powder('b', Items.PRISMARINE_CRYSTALS),
            )
        val ISLAND_COLORS =
            mapOf(
                "Crystal Hollows" to 'd',
                "Dwarven Mines" to 'a',
                "Mineshaft" to 'b',
                "Hub" to 'b',
                "Private Island" to 'a',
                "Garden" to 'a',
                "The Park" to 'a',
                "The End" to 'd',
                "The Rift" to 'd',
                "Crimson Isle" to 'c',
                "Catacombs" to 'c',
                "Spider's Den" to 'c',
            )
    }
}
