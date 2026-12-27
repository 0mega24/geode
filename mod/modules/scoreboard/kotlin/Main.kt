package dev.omega24.geode.module.scoreboard

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.SidebarLine
import dev.omega24.geode.game.SidebarLine.Kind
import dev.omega24.geode.game.Sidebars
import dev.omega24.geode.game.Stats
import dev.omega24.geode.game.plain
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.hide
import dev.omega24.geode.hud.show
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.network.chat.Component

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
    private class Row(val left: Component, val right: Component, val color: Int, val height: Int)

    private fun row(left: String, right: String, color: Int = Theme.text, height: Int = 11) =
        Row(Theme.paint(left), Theme.paint(right), color, height)

    override val hasCard get() = true
    override val width get() = 134
    override val height get() = refresh().sumOf { it.height } + 7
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
        val lines = Stats.sidebar.filterNot { it.kind in NEVER || Sidebars.isOwned(it.kind) }
        val body = lines.dropWhile { it.kind == Kind.BLANK }.dropLastWhile { it.kind == Kind.BLANK }
        rows =
            listOfNotNull(header()) +
            body.filterIndexed { i, line -> line.kind != Kind.BLANK || body[i - 1].kind != Kind.BLANK }.map(::read)
        return rows
    }

    /** The island and how many players are on it. */
    private fun header(): Row? {
        if (Boards.place.island.isEmpty()) return null
        val players = Boards.tab.firstNotNullOfOrNull { PLAYERS.find(it.plain)?.groupValues?.get(1) }
        return row(Boards.place.island, players?.let { "§a$it" }.orEmpty(), Theme.title)
    }

    private fun read(line: SidebarLine): Row {
        if (line.kind == Kind.BLANK) return row("", "", height = 5)
        val text = line.text.trim()
        val cut = text.indexOf(": ")
        if (line.kind != Kind.PAIR || cut < 0) return row(text, "")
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
        var y = 4
        for (row in rows) {
            text(row.left, INSET, y, row.color)
            textRight(row.right, width - INSET, y)
            y += row.height
        }
    }

    private companion object {
        const val INSET = 6
        val NEVER = setOf(Kind.TITLE, Kind.LOBBY, Kind.ADDRESS)
        val PLAYERS = Regex("""^\s*Players \((\d+)\)""")
        val CODES = Regex("§.")
    }
}
