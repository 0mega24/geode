package dev.omega24.geode.module.scoreboard

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.SidebarLine.Kind
import dev.omega24.geode.game.Sidebars
import dev.omega24.geode.game.Stats
import dev.omega24.geode.game.TabList
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Cards
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Row
import dev.omega24.geode.hud.Rows
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.hide
import dev.omega24.geode.hud.show
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import dev.omega24.geode.core.Kind as SettingKind

/** The sidebar in the Geode look, without the lines that another part shows and with what the island is about. */
class Main : Module() {
    override val page = Page.HUD
    override val title = "Scoreboard"
    override val help = "Island, powder, commissions and quests at the left"

    override fun Scope.start() {
        val lines by setting("lines", "Most lines", 18, SettingKind.Number(6..40))
        val board = Board { lines }
        hide(VanillaHudElements.SCOREBOARD)
        Stats.sidebarRead.listen { board.changed() }
        Stats.tabRead.listen { board.changed() }
        Boards.placeChanged.listen { board.changed() }
        Theme.changed.listen { board.changed() }
        show(board)
    }
}

private class Board(private val most: () -> Int) : HudPart("scoreboard", Zone.LEFT, 0) {
    override val hasCard get() = true
    override val width get() = refresh().width + 2 * SIDE
    override val height get() = refresh().height + 2 * TOP - 3
    override val visible get() = refresh().height > 0

    private var rows: Rows? = null
    private var owners = -1

    fun changed() {
        rows = null
    }

    private fun refresh(): Rows {
        rows?.takeIf { owners == Sidebars.version }?.let { return it }
        owners = Sidebars.version
        val all = read()
        return Rows(all, Rows.wish(all).coerceIn(NARROW, WIDE)).also { rows = it }
    }

    private fun read(): List<Row> {
        val tab = Stats.tab
        val island = Boards.place.island
        val groups = mutableListOf(header(tab, island), powder(tab), Cards.commissions(tab))
        // The sidebar has its own groups, with an empty line between them.
        val group = mutableListOf<Row>()
        for (line in Stats.sidebar) {
            if (line.kind == Kind.BLANK) {
                groups += short(group)
                group.clear()
            } else if (line.kind !in NEVER && !Sidebars.isOwned(line.kind) && Cards.powder(line.text) == null) {
                group += if (": " in line.text) Row.of(line.text) else Row(line.text.trim())
            }
        }
        groups += short(group)
        groups += PINNED[island].orEmpty().mapNotNull { pinned(tab, it) }
        val rows = groups.filter { it.isNotEmpty() }.flatMap { listOf(Row.SPACE) + it }.drop(1)
        val hidden = rows.count { it !== Row.SPACE } - most()
        if (hidden <= 0) return rows
        // The last blocks are what the tab list has too.
        var left = most()
        val shown = rows.takeWhile { it === Row.SPACE || left-- > 0 }.dropLastWhile { it === Row.SPACE }
        return shown + Row("§8$hidden more in the tab list")
    }

    /** `Slayer Quest`, the boss and how far it is, in one line. */
    private fun short(group: List<Row>) =
        if (group.size == 3 &&
            group[0].left.endsWith("Slayer Quest")
        ) {
            listOf(Row(group[1].left, group[2].left))
        } else {
            group.toList()
        }

    /** The island in its own colour, how full the lobby is, and what goes on there. */
    private fun header(tab: TabList, island: String): List<Row> {
        if (island.isEmpty()) return emptyList()
        val info = tab.info.map(Row::of).filter { row ->
            row.left.drop(2) !in ELSEWHERE && !Cards.isIdle(row.right) &&
                (island == "Hub" || "Fairy Souls" !in row.left)
        }
        return listOf(Row(Cards.island(island), "§a${tab.lobby(island)}")) + info
    }

    /** From the sidebar, or from the tab list on islands where the sidebar does not have it. */
    private fun powder(tab: TabList) =
        Stats.sidebar
            .mapNotNull { Cards.powder(it.text) }
            .ifEmpty {
                tab
                    .section("Powders")
                    ?.lines
                    .orEmpty()
                    .mapNotNull(Cards::powder)
            }

    private fun pinned(tab: TabList, title: String): List<Row>? {
        val section = tab.section(title) ?: return null
        if (Cards.isIdle(section.value)) return null
        val rows = Cards.of(tab, section)
        // Minions that work are not news.
        return if (title == "Minions") rows.filter { !it.right.endsWith("active") } else rows.take(MOST_PINNED)
    }

    override fun Canvas.draw() {
        if (card) tile(width, height)
        refresh().draw(this, SIDE, TOP)
    }

    private companion object {
        const val SIDE = 6
        const val TOP = 6
        const val NARROW = 122
        const val WIDE = 158
        const val MOST_PINNED = 7
        val NEVER = setOf(Kind.TITLE, Kind.LOBBY, Kind.ADDRESS)

        // The server is on the tab list and the gems are on the strip.
        val ELSEWHERE = setOf("Server", "Gems")

        /** The blocks of the tab list that matter while you are on an island. */
        val PINNED =
            mapOf(
                "Private Island" to listOf("Minions", "Pet", "Event"),
                "Hub" to listOf("Election", "Event"),
                "Garden" to listOf("Visitors", "Pests", "Jacob's Contest", "Composter"),
                "Dwarven Mines" to listOf("Forges", "Mining Event"),
                "The Park" to listOf("Forest Whispers", "Collection"),
                "Moonglade Marsh" to listOf("Forest Whispers", "Moonglade Beacon", "Shard Traps"),
                "Jerry's Workshop" to listOf("Event"),
            )
    }
}
