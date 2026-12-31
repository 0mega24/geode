package dev.omega24.geode.module.scoreboard

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.SidebarLine.SidebarLineKind
import dev.omega24.geode.game.Sidebars
import dev.omega24.geode.game.TabList
import dev.omega24.geode.hud.BoardLines
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.Cards
import dev.omega24.geode.hud.ListPart
import dev.omega24.geode.hud.Sections
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.hide
import dev.omega24.geode.hud.show
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import dev.omega24.geode.core.Kind as SettingKind

/** The sidebar in the Geode look, without the lines that another part shows and with what the island is about. */
class Main : Module() {
    override val title = "Scoreboard"

    override fun Scope.start() {
        lateinit var board: Board

        fun option(name: String, title: String) = switch(name, title) { board.changed() }
        val info = option("info", "Weather, events and lobby")
        val powder = option("powder", "Powder")
        val commissions = option("commissions", "Commissions")
        val done = option("done", "Finished commissions")
        val bars = setting("bars", "Commission bars", "started", BARS) { board.changed() }
        val quests = option("quests", "Quests and purse")
        val slayer = option("slayer", "Slayer quest")
        val blocks = option("blocks", "Island sections")
        val merge = option("merge", "Combine repeated lines")
        val gaps = option("gaps", "Space between sections")
        val lines = setting("lines", "Lines at most (0 = all)", 0, SettingKind.Number(0..40)) { board.changed() }
        board = Board(
            object : Options {
                override val info by info
                override val powder by powder
                override val commissions by commissions
                override val done by done
                override val bars by bars
                override val quests by quests
                override val slayer by slayer
                override val blocks by blocks
                override val merge by merge
                override val gaps by gaps
                override val lines by lines
            },
        )
        hide(VanillaHudElements.SCOREBOARD)
        ScreenTextReader.sidebarRead.listen { board.changed() }
        ScreenTextReader.tabRead.listen { board.changed() }
        Boards.placeChanged.listen { board.changed() }
        Theme.changed.listen { board.changed() }
        BoardLines.changed.listen { board.changed() }
        show(board)
    }
}

private val BARS = SettingKind.Choice(listOf("all", "started", "none"))

private interface Options {
    val info: Boolean
    val powder: Boolean
    val commissions: Boolean
    val done: Boolean
    val bars: String
    val quests: Boolean
    val slayer: Boolean
    val blocks: Boolean
    val merge: Boolean
    val gaps: Boolean
    val lines: Int
}

private class Board(private val options: Options) : ListPart("scoreboard", Zone.LEFT, 0) {
    override val hasMenuChoice get() = true
    override val inMenus get() = false
    override val visible get() = !BoardLines.isHidden && super.visible

    private var all: List<CardRow>? = null
    private var owners = -1

    fun changed() {
        all = null
    }

    override val lines: List<CardRow> get() {
        all?.takeIf { owners == Sidebars.version }?.let { return it }
        owners = Sidebars.version
        return read().also { all = it }
    }

    private fun read(): List<CardRow> {
        val tab = ScreenTextReader.tab
        val island = Boards.place.island
        val groups = mutableListOf<List<CardRow>>()
        var wasTop = false
        for (name in BoardLines.order) {
            val top = top(name, tab, island)
            // The lines about you are one block for as long as nothing else stands between them.
            if (top == null) {
                groups += blocks(name, tab, island)
            } else if (wasTop) {
                groups[groups.lastIndex] += top
            } else {
                groups.add(top)
            }
            wasTop = top != null
        }
        val rows =
            Sections
                .once(groups.filter { it.isNotEmpty() })
                .flatMap { if (options.gaps) listOf(CardRow.SPACE) + it else it }
                .dropWhile { it === CardRow.SPACE }
        if (options.lines == 0) return rows
        val hidden = rows.count { it !== CardRow.SPACE } - options.lines
        if (hidden <= 0) return rows
        var left = options.lines
        val shown = rows.takeWhile { it === CardRow.SPACE || left-- > 0 }.dropLastWhile { it === CardRow.SPACE }
        return shown + CardRow("§8$hidden more")
    }

    /** `Slayer Quest`, the boss and how far it is, in one line. */
    private fun short(group: List<CardRow>) =
        if (options.slayer && group.size == 3 &&
            group[0].left.endsWith("Slayer Quest")
        ) {
            listOf(CardRow(group[1].left, group[2].left))
        } else {
            group.toList()
        }

    /** One of the lines about where and when you are and what you have; null when [name] is none of them. */
    private fun top(name: String, tab: TabList, island: String): List<CardRow>? {
        val rows = when (name) {
            BoardLines.ISLAND -> {
                listOf(CardRow(Cards.island(island), "§a${tab.lobby(island)}"))
            }

            BoardLines.AREA -> {
                listOfNotNull(
                    line(SidebarLineKind.AREA)?.let { CardRow(it.text.trim().replace(INDENT, "$1")) },
                )
            }

            BoardLines.DATE -> {
                date()
            }

            BoardLines.PURSE -> {
                coins(SidebarLineKind.PURSE, ScreenTextReader.purse, "Purse", '6')
            }

            BoardLines.BITS -> {
                coins(SidebarLineKind.BITS, ScreenTextReader.bits, "Bits", 'b')
            }

            BoardLines.INFO -> {
                info(tab, island)
            }

            else -> {
                return null
            }
        }
        return if (island.isEmpty()) emptyList() else rows
    }

    private fun blocks(name: String, tab: TabList, island: String): List<List<CardRow>> = when (name) {
        BoardLines.POWDER -> {
            if (options.powder) listOf(powder(tab)) else emptyList()
        }

        BoardLines.COMMISSIONS -> {
            if (options.commissions) {
                listOf(Cards.commissions(tab, options.bars, options.done))
            } else {
                emptyList()
            }
        }

        BoardLines.QUESTS -> {
            if (options.quests) quests() else emptyList()
        }

        BoardLines.SECTIONS -> {
            if (options.blocks) {
                (PINNED[island].orEmpty() - BoardLines.order.toSet()).mapNotNull { pinned(tab, it) }
            } else {
                emptyList()
            }
        }

        else -> {
            listOfNotNull(pinned(tab, name))
        }
    }

    /** The rest of the sidebar. It has its own groups, with an empty line between them. */
    private fun quests(): List<List<CardRow>> {
        val groups = mutableListOf<List<CardRow>>()
        val group = mutableListOf<CardRow>()
        for (line in ScreenTextReader.sidebar) {
            if (line.kind == SidebarLineKind.BLANK) {
                groups += short(group)
                group.clear()
            } else if (line.kind !in NEVER && line.kind !in YOU && !Sidebars.isOwned(line.kind) &&
                Cards.powder(line.text) == null
            ) {
                group += if (": " in line.text) CardRow.of(line.text) else CardRow(line.text.trim())
            }
        }
        return groups.apply { add(short(group)) }
    }

    /** What goes on on the island. */
    private fun info(tab: TabList, island: String) = tab.info.map(CardRow::of).filter { row ->
        options.info && row.left.drop(2) !in ELSEWHERE && !Cards.isIdle(row.right) &&
            (island == "Hub" || "Fairy Souls" !in row.left)
    }

    /** Null when a status bar says it. */
    private fun line(kind: SidebarLineKind) =
        ScreenTextReader.sidebar.firstOrNull { it.kind == kind && !Sidebars.isOwned(kind) }

    private fun date(): List<CardRow> {
        val date = line(SidebarLineKind.DATE)?.value.orEmpty()
        val time = line(SidebarLineKind.TIME)?.value.orEmpty()
        return if (date.isEmpty() && time.isEmpty()) emptyList() else listOf(CardRow("§7$date", "§7$time"))
    }

    private fun coins(kind: SidebarLineKind, value: String?, name: String, color: Char) = listOfNotNull(
        value?.takeIf { options.quests && !Sidebars.isOwned(kind) }?.let { CardRow("§f$name", "§$color$it") },
    )

    /** From the sidebar, or from the tab list on islands where the sidebar does not have it. */
    private fun powder(tab: TabList) =
        ScreenTextReader.sidebar
            .mapNotNull { Cards.powder(it.text, BoardLines::amount) }
            .ifEmpty {
                tab
                    .section("Powders")
                    ?.lines
                    .orEmpty()
                    .mapNotNull { Cards.powder(it, BoardLines::amount) }
            }

    private fun pinned(tab: TabList, title: String): List<CardRow>? {
        if (title in EVENTS && Sidebars.isOwned(SidebarLineKind.HAPPENING)) return null
        val section = tab.section(title) ?: return null
        if (Cards.isIdle(section.value)) return null
        val rows = Cards.of(tab, section).let { if (options.merge) CardRow.merge(it) else it }
        // Minions that work are not news.
        return if (title == "Minions") rows.filter { !it.right.endsWith("active") } else rows
    }

    private companion object {
        /** They stand at the top. */
        val YOU = setOf(
            SidebarLineKind.PURSE,
            SidebarLineKind.BITS,
            SidebarLineKind.AREA,
            SidebarLineKind.DATE,
            SidebarLineKind.TIME,
        )
        val INDENT = Regex("""^((?:§.)*) +""")
        val NEVER = setOf(SidebarLineKind.TITLE, SidebarLineKind.LOBBY, SidebarLineKind.ADDRESS)

        // The server is on the tab list and the gems are on the strip.
        val ELSEWHERE = setOf("Server", "Gems")

        val EVENTS = setOf("Event", "Mining Event")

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
