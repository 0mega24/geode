package dev.omega24.geode.module.scoreboard

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.SidebarLine.SidebarLineKind
import dev.omega24.geode.game.Sidebars
import dev.omega24.geode.game.TabList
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
    override val page = SettingsPage.HUD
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

    private var all: List<CardRow>? = null
    private var owners = -1

    /** While you gather, Hypixel puts powder or whispers in the place of your coins; they stay as they were. */
    private val money = HashMap<SidebarLineKind, String>()

    fun changed() {
        for (line in ScreenTextReader.sidebar) if (line.kind in MONEY) money[line.kind] = line.value.orEmpty()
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
        val groups = mutableListOf(
            header(tab, island),
            if (options.powder) powder(tab) else emptyList(),
            if (options.commissions) Cards.commissions(tab, options.bars, options.done) else emptyList(),
        )
        // The sidebar has its own groups, with an empty line between them.
        val group = mutableListOf<CardRow>()
        for (line in if (options.quests) ScreenTextReader.sidebar else emptyList()) {
            if (line.kind == SidebarLineKind.BLANK) {
                groups += short(group)
                group.clear()
            } else if (line.kind !in NEVER && line.kind !in YOU && !Sidebars.isOwned(line.kind) &&
                Cards.powder(line.text) == null
            ) {
                group += if (": " in line.text) CardRow.of(line.text) else CardRow(line.text.trim())
            }
        }
        groups += short(group)
        if (options.blocks) groups += PINNED[island].orEmpty().filter(::isFree).mapNotNull { pinned(tab, it) }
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

    /** The island in its own colour, how full the lobby is, and what goes on there. */
    private fun header(tab: TabList, island: String): List<CardRow> {
        if (island.isEmpty()) return emptyList()
        val info = tab.info.map(CardRow::of).filter { row ->
            options.info && row.left.drop(2) !in ELSEWHERE && !Cards.isIdle(row.right) &&
                (island == "Hub" || "Fairy Souls" !in row.left)
        }
        return listOf(CardRow(Cards.island(island), "§a${tab.lobby(island)}")) + you() + info
    }

    /** Where and when you are and what you have, when there is no status bar that says it. */
    private fun you(): List<CardRow> {
        fun line(
            kind: SidebarLineKind,
        ) = ScreenTextReader.sidebar.firstOrNull { it.kind == kind && !Sidebars.isOwned(kind) }

        fun coins(kind: SidebarLineKind, name: String, color: Char) =
            money[kind]?.takeIf { options.quests && !Sidebars.isOwned(kind) }?.let { CardRow("§f$name", "§$color$it") }
        val date = line(SidebarLineKind.DATE)?.value.orEmpty()
        val time = line(SidebarLineKind.TIME)?.value.orEmpty()
        return listOfNotNull(
            line(SidebarLineKind.AREA)?.let { CardRow(it.text.trim().replace(INDENT, "$1")) },
            CardRow("§7$date", "§7$time").takeIf { date.isNotEmpty() || time.isNotEmpty() },
            coins(SidebarLineKind.PURSE, "Purse", '6'),
            coins(SidebarLineKind.BITS, "Bits", 'b'),
        )
    }

    /** From the sidebar, or from the tab list on islands where the sidebar does not have it. */
    private fun powder(tab: TabList) =
        ScreenTextReader.sidebar
            .mapNotNull { Cards.powder(it.text) }
            .ifEmpty {
                tab
                    .section("Powders")
                    ?.lines
                    .orEmpty()
                    .mapNotNull(Cards::powder)
            }

    private fun isFree(title: String) = title !in EVENTS || !Sidebars.isOwned(SidebarLineKind.HAPPENING)

    private fun pinned(tab: TabList, title: String): List<CardRow>? {
        val section = tab.section(title) ?: return null
        if (Cards.isIdle(section.value)) return null
        val rows = Cards.of(tab, section).let { if (options.merge) CardRow.merge(it) else it }
        // Minions that work are not news.
        return if (title == "Minions") rows.filter { !it.right.endsWith("active") } else rows
    }

    private companion object {
        val MONEY = setOf(SidebarLineKind.PURSE, SidebarLineKind.BITS)

        /** They stand at the top. */
        val YOU = MONEY + setOf(SidebarLineKind.AREA, SidebarLineKind.DATE, SidebarLineKind.TIME)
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
