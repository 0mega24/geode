package dev.omega24.geode.module.scoreboard

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.grouped
import dev.omega24.geode.core.plain
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.OwnPet
import dev.omega24.geode.game.Party
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.SidebarLine.SidebarLineKind
import dev.omega24.geode.game.Sidebars
import dev.omega24.geode.game.SkyClock
import dev.omega24.geode.game.TabList
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.Cards
import dev.omega24.geode.hud.ListPart
import dev.omega24.geode.hud.PartAction
import dev.omega24.geode.hud.Sections
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.hide
import dev.omega24.geode.hud.show
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import dev.omega24.geode.core.Kind as SettingKind

/** The sidebar in the Geode look, without the lines that another part shows and with what the island is about. */
class Main : Module() {
    override val title = "Scoreboard"

    override fun Scope.start() {
        lateinit var board: Board

        fun option(name: String, title: String) = switch(name, title) { board.changed() }
        val order = setting("order", "Lines and their order", BoardLines.USUAL.joinToString(), BoardLines.LIST) {
            board.changed()
        }
        val amount = setting("amount", "Amount of powder", BoardLines.AVAILABLE, BoardLines.AMOUNTS) { board.changed() }
        val done = option("done", "Finished commissions")
        val bars = setting("bars", "Commission bars", "started", BARS) { board.changed() }
        val slayer = option("slayer", "Slayer quest")
        val merge = option("merge", "Combine repeated lines")
        val gaps = option("gaps", "Space between sections")
        val lines = setting("lines", "Lines at most (0 = all)", 0, SettingKind.Number(0..40)) { board.changed() }
        val heading = setting("title", "Own title", "", SettingKind.Text) { board.changed() }
        val footer = setting("footer", "Own footer", "", SettingKind.Text) { board.changed() }
        val sides = SettingKind.Choice(BoardLines.SIDES.keys.toList())
        val align = setting("align", "Place of title and footer", "middle", sides) { board.changed() }
        val spent = SpentPowder { board.changed() }
        spent.start(this)
        val seen = SeenInMenus { board.changed() }
        seen.start(this)
        val mayor = Mayor { board.changed() }
        board = Board(
            Sources(spent, seen, mayor),
            object : Options {
                override val order by order
                override val amount by amount
                override val done by done
                override val bars by bars
                override val slayer by slayer
                override val merge by merge
                override val gaps by gaps
                override val lines by lines
                override val title by heading
                override val footer by footer
                override val align by align
            },
        )
        board.offers = { row ->
            listOfNotNull(row?.section?.ifEmpty { null }).map { section ->
                PartAction("Hide: $section") { order.value = (BoardLines.read(order.value) - section).joinToString() }
            }
        }
        hide(VanillaHudElements.SCOREBOARD)
        ScreenTextReader.sidebarRead.listen { board.changed() }
        ScreenTextReader.tabRead.listen { board.changed() }
        OwnPet.changed.listen { board.changed() }
        Boards.placeChanged.listen { board.changed() }
        Theme.changed.listen { board.changed() }
        show(board)
    }
}

private val BARS = SettingKind.Choice(listOf("all", "started", "none"))

private interface Options {
    val order: String
    val amount: String
    val done: Boolean
    val bars: String
    val slayer: Boolean
    val merge: Boolean
    val gaps: Boolean
    val lines: Int
    val title: String
    val footer: String
    val align: String
}

/** What the scoreboard says that stands neither in the sidebar nor in the tab list. */
private class Sources(val spent: SpentPowder, val seen: SeenInMenus, val mayor: Mayor)

private class Board(private val sources: Sources, private val options: Options) :
    ListPart("scoreboard", Zone.LEFT, 0) {
    override val comes get() = super.comes + (Style.CLOCK to "12 h") + (Style.MINUTES to "every ten")
    override val hasMenuChoice get() = true
    override val inMenus get() = false

    /** The list of its lines and their order says it. */
    override val hidesLines get() = false

    private var all: List<CardRow>? = null
    private var owners = -1
    private var minute = -1
    private var hasTime = false

    fun changed() {
        all = null
    }

    override val lines: List<CardRow> get() {
        val now = if (hasTime && look.hasEachMinute) SkyClock.minute() else -1
        all?.takeIf { owners == Sidebars.version && now == minute }?.let { return it }
        owners = Sidebars.version
        minute = now
        hasTime = false
        return framed(read()).also { all = it }
    }

    /** A title or footer of yours; nothing for an empty [text]. */
    private fun own(text: String): List<CardRow> {
        if (text.isBlank()) return emptyList()
        val words = text.replace(BoardLines.HEAD, "").trim()
        val head = if (BoardLines.HEAD in
            text
        ) {
            Minecraft.getInstance().player?.let { SkyItems.head(it.gameProfile) }
        } else {
            null
        }
        val row = CardRow(BoardLines.colored(words.replace(BoardLines.FADE, "")), icon = head)
        row.align = BoardLines.SIDES.getValue(options.align)
        if (BoardLines.FADE in words) {
            val (before, behind) = words.split(BoardLines.FADE, limit = 2).map(BoardLines::colored)
            row.name = Component.empty().append(Theme.paint(before)).append(Theme.fade(behind.plain))
        }
        return listOf(row)
    }

    /** With your own title above and your footer below. They do not count for the most lines. */
    private fun framed(rows: List<CardRow>): List<CardRow> {
        if (rows.isEmpty()) return rows
        val gap = if (options.gaps) listOf(CardRow.SPACE) else emptyList()
        val title = own(options.title).let { if (it.isEmpty()) it else it + gap }
        val footer = own(options.footer).let { if (it.isEmpty()) it else gap + it }
        return title + rows + footer
    }

    /** The lines about you are one block for as long as nothing else stands between them. */
    private fun read(): List<CardRow> {
        val tab = ScreenTextReader.tab
        val island = Boards.place.island
        val groups = mutableListOf<List<CardRow>>()
        var wasTop = false
        for (name in BoardLines.read(options.order)) {
            val top = top(name, tab, island)?.leadTo(name)
            if (top == null) {
                groups += blocks(name, tab, island).onEach { it.leadTo(name) }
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

    private fun List<CardRow>.leadTo(name: String) = onEach { row ->
        row.section = name
        if (row.command.isEmpty()) row.command = BoardLines.COMMANDS[name].orEmpty()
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
                ours(name) ?: return null
            }
        }
        return if (island.isEmpty()) emptyList() else rows
    }

    /** Those that Hypixel says only in a menu; null when [name] is none of them. */
    private fun ours(name: String): List<CardRow>? = when (name) {
        BoardLines.BITS_LEFT -> {
            listOf(CardRow("§fBits left", "§b${sources.seen.bits ?: "?"}"))
        }

        BoardLines.POWER -> {
            val strength = sources.seen.strength
                ?.let { " §7(§6$it§7)" }
                .orEmpty()
            listOf(CardRow("§fPower", "§a${sources.seen.power ?: "?"}$strength"))
        }

        else -> {
            null
        }
    }

    private fun blocks(name: String, tab: TabList, island: String): List<List<CardRow>> = when (name) {
        BoardLines.POWDER -> {
            listOf(powder(tab))
        }

        BoardLines.COMMISSIONS -> {
            listOf(Cards.commissions(tab, options.bars, options.done))
        }

        BoardLines.QUESTS -> {
            quests()
        }

        BoardLines.SECTIONS -> {
            (PINNED[island].orEmpty() - BoardLines.read(options.order).toSet()).mapNotNull { pinned(tab, it) }
        }

        BoardLines.MAYOR -> {
            listOf(sources.mayor.rows())
        }

        BoardLines.PARTY -> {
            listOf(pinned(tab, name) ?: party())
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
                val row = if (": " in line.text) CardRow.of(line.text) else CardRow(line.text.trim())
                if (line.kind == SidebarLineKind.OBJECTIVE) row.command = "/quests"
                if (line.kind == SidebarLineKind.UNKNOWN) row.unknown = line.text.plain.trim()
                group += row.withGain()
            }
        }
        return groups.apply { add(short(group)) }
    }

    /** What goes on on the island, without the sign behind it that only the resource pack of Hypixel has. */
    private fun info(tab: TabList, island: String) = tab.info.map { CardRow.of(it.replace(SIGN, "")) }.filter { row ->
        row.left.drop(2) !in ELSEWHERE && !Cards.isIdle(row.right) &&
            (island == "Hub" || "Fairy Souls" !in row.left)
    }

    /** Null when a status bar says it. */
    private fun line(kind: SidebarLineKind) =
        ScreenTextReader.sidebar.firstOrNull { it.kind == kind && !Sidebars.isOwned(kind) }

    private fun date(): List<CardRow> {
        val date = line(SidebarLineKind.DATE)?.value.orEmpty()
        val time = line(SidebarLineKind.TIME)?.value.orEmpty()
        if (date.isEmpty() && time.isEmpty()) return emptyList()
        hasTime = time.isNotEmpty()
        val exact = if (look.hasEachMinute) SkyClock.exact(time) else time
        return listOf(CardRow("§7$date", "§7${look.clock(exact)}"))
    }

    private fun coins(kind: SidebarLineKind, value: String?, name: String, color: Char) = listOfNotNull(
        value?.takeIf { !Sidebars.isOwned(kind) }?.let { CardRow("§f$name", "§$color$it") }?.withGain(),
    )

    private fun CardRow.withGain() = apply { aside = Sidebars.gains[left.plain].orEmpty() }

    private fun amount(kind: String, now: String) = BoardLines.amount(options.amount, now, sources.spent.of(kind))

    /** Who is with you. The tab list has it in some places only. */
    private fun party(): List<CardRow> {
        val names = Party.names
        if (names.isEmpty()) return emptyList()
        return listOf(Cards.head("Party", "${names.size + 1}")) + names.map { CardRow("§f$it") }
    }

    /** From the sidebar, or from the tab list on islands where the sidebar does not have it. */
    private fun powder(tab: TabList) =
        ScreenTextReader.sidebar
            .mapNotNull { Cards.powder(it.text, ::amount) }
            .ifEmpty {
                tab
                    .section("Powders")
                    ?.lines
                    .orEmpty()
                    .mapNotNull { Cards.powder(it, ::amount) }
            }.onEach { row ->
                sources.spent.of(row.left.plain)?.let { row.hint = listOf("§7In the tree §f${grouped(it)}") }
            }

    private fun pinned(tab: TabList, title: String): List<CardRow>? {
        if (title in Sidebars.blocks || (title in EVENTS && Sidebars.isOwned(SidebarLineKind.HAPPENING))) return null
        val section = tab.section(title) ?: return null
        if (Cards.isIdle(section.value)) return null
        val rows = Cards.of(tab, section).let { if (options.merge) CardRow.merge(it) else it }
        // Minions that work are not news.
        rows.leadTo(title)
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
        val SIGN = Regex("""\s*(?:§.)*[\uE000-\uF8FF]\s*$""")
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
