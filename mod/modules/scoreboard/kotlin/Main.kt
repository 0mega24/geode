package dev.omega24.geode.module.scoreboard

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.SidebarLine.Kind
import dev.omega24.geode.game.Sidebars
import dev.omega24.geode.game.Stats
import dev.omega24.geode.game.TabList
import dev.omega24.geode.hud.Cards
import dev.omega24.geode.hud.ListPart
import dev.omega24.geode.hud.Row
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
        Stats.sidebarRead.listen { board.changed() }
        Stats.tabRead.listen { board.changed() }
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

    private var all: List<Row>? = null
    private var owners = -1

    fun changed() {
        all = null
    }

    override val lines: List<Row> get() {
        all?.takeIf { owners == Sidebars.version }?.let { return it }
        owners = Sidebars.version
        return read().also { all = it }
    }

    private fun read(): List<Row> {
        val tab = Stats.tab
        val island = Boards.place.island
        val groups = mutableListOf(
            header(tab, island),
            if (options.powder) powder(tab) else emptyList(),
            if (options.commissions) Cards.commissions(tab, options.bars, options.done) else emptyList(),
        )
        // The sidebar has its own groups, with an empty line between them.
        val group = mutableListOf<Row>()
        for (line in if (options.quests) Stats.sidebar else emptyList()) {
            if (line.kind == Kind.BLANK) {
                groups += short(group)
                group.clear()
            } else if (line.kind !in NEVER && !Sidebars.isOwned(line.kind) && Cards.powder(line.text) == null) {
                group += if (": " in line.text) Row.of(line.text) else Row(line.text.trim())
            }
        }
        groups += short(group)
        if (options.blocks) groups += PINNED[island].orEmpty().filter(::isFree).mapNotNull { pinned(tab, it) }
        val rows =
            once(groups.filter { it.isNotEmpty() })
                .flatMap { if (options.gaps) listOf(Row.SPACE) + it else it }
                .dropWhile { it === Row.SPACE }
        if (options.lines == 0) return rows
        val hidden = rows.count { it !== Row.SPACE } - options.lines
        if (hidden <= 0) return rows
        var left = options.lines
        val shown = rows.takeWhile { it === Row.SPACE || left-- > 0 }.dropLastWhile { it === Row.SPACE }
        return shown + Row("§8$hidden more")
    }

    /** `Slayer Quest`, the boss and how far it is, in one line. */
    private fun short(group: List<Row>) =
        if (options.slayer && group.size == 3 &&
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
            options.info && row.left.drop(2) !in ELSEWHERE && !Cards.isIdle(row.right) &&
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

    private fun isFree(title: String) = title !in EVENTS || !Sidebars.isOwned(Kind.HAPPENING)

    private fun pinned(tab: TabList, title: String): List<Row>? {
        val section = tab.section(title) ?: return null
        if (Cards.isIdle(section.value)) return null
        val rows = Cards.of(tab, section).let { if (options.merge) Row.merge(it) else it }
        // Minions that work are not news.
        return if (title == "Minions") rows.filter { !it.right.endsWith("active") } else rows
    }

    /**
     * `Forest Whispers 101.4k` of the tab list says the same as `Whispers 101.4k (+24)` of the sidebar, which comes first.
     * Only the names are compared: the tab list is some seconds behind.
     */
    private fun once(groups: List<List<Row>>): List<List<Row>> {
        val counts = groups.filter { it.size == 1 && COUNT.containsMatchIn(it[0].right) }
        return groups.filterNot { group ->
            val name = plain(group[0].left)
            group in counts &&
                counts.takeWhile { it !== group }.map { plain(it[0].left) }.any {
                    name.endsWith(it) || it.endsWith(name)
                }
        }
    }

    private fun plain(text: String) = text.replace(CODES, "").trim()

    private companion object {
        val CODES = Regex("§.")
        val COUNT = Regex("""^(?:§.)*\d""")
        val NEVER = setOf(Kind.TITLE, Kind.LOBBY, Kind.ADDRESS)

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
