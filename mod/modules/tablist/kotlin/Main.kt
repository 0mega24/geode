package dev.omega24.geode.module.tablist

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Party
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.TabList
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.CardRows
import dev.omega24.geode.hud.Cards
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.approach
import dev.omega24.geode.hud.hide
import dev.omega24.geode.hud.show
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundSetTimePacket
import net.minecraft.network.protocol.game.ClientboundTabListPacket
import net.minecraft.util.Util
import java.util.Locale

/** The tab list as one panel: players at the left, everything else in columns of cards. */
class Main : Module() {
    override val page = SettingsPage.HUD
    override val title = "Tab list"

    override fun Scope.start() {
        val pace = Pace()
        val panel = Panel(pace)
        hide(VanillaHudElements.PLAYER_LIST)
        ScreenTextReader.tabRead.listen { panel.changed() }
        Boards.placeChanged.listen { panel.changed() }
        Theme.changed.listen { panel.changed() }
        GameEvents.world.listen { pace.clear() }
        GameEvents.packet.listen {
            if (it is ClientboundTabListPacket) panel.footer(it.footer().string)
            if (it is ClientboundSetTimePacket) {
                pace.tell(Util.getNanos() / 1_000_000)
                if (panel.visible) panel.changed()
            }
        }
        show(panel)
    }
}

/** How fast the server runs: it tells the time once in 20 of its ticks. */
class Pace {
    private val times = ArrayDeque<Long>()

    /** Null until there is enough to say it. */
    val ticks: Double? get() {
        if (times.size < LEAST) return null
        return ((times.size - 1) * 20_000.0 / (times.last() - times.first())).coerceAtMost(20.0)
    }

    fun tell(now: Long) {
        times += now
        if (times.size > MOST) times.removeFirst()
    }

    fun clear() = times.clear()

    private companion object {
        const val LEAST = 4
        const val MOST = 11
    }
}

private class Panel(private val pace: Pace) : HudPart("tablist", Zone.OVER, 0) {
    override val kind get() = PartKind.PICTURE
    override val width get() = 0
    override val height get() = 0
    override val hasCard get() = true

    override val visible: Boolean
        get() {
            val down = Minecraft
                .getInstance()
                .options.keyPlayerList.isDown && ScreenTextReader.tab.sections.isNotEmpty()
            if (!down) open = 0f
            return down
        }

    private class Placed(val rows: CardRows, val x: Int, val y: Int, val card: Boolean)

    private var placed: List<Placed>? = null
    private var heading = Component.empty() as Component
    private var facts = Component.empty() as Component
    private var bottom = 0
    private var effects = emptyList<CardRow>()

    /** Goes from 0 to 1 while the panel slides in. */
    private var open = 0f

    fun changed() {
        placed = null
    }

    fun footer(text: String) {
        effects = buildList {
            GOD_POTION.find(text)?.let { add(CardRow("§fGod Potion", "§f${it.groupValues[1]}")) }
            COOKIE.find(text)?.let {
                val time = it.groupValues[1]
                add(CardRow("§fCookie Buff", if (time.startsWith("Not")) "§coff" else "§f$time"))
            }
        }
        changed()
    }

    override fun Canvas.draw() {
        val all = placed ?: layOut(ScreenTextReader.tab).also { placed = it }
        open = approach(open, 1f, seconds, 18f)
        // One layout for every window; a small one shows it smaller.
        val room = graphics.guiHeight() - Hud.STRIP_HEIGHT - 2 * EDGE
        val scale = minOf(1f, (graphics.guiWidth() - 2f * EDGE) / WIDTH, room / bottom.toFloat())
        at((graphics.guiWidth() - WIDTH * scale) / 2, EDGE - (1 - open) * SLIDE, scale) {
            if (card) tile(WIDTH, bottom, look.fill(Theme.panel))
            at(SIDE.toFloat(), 7f, 1.5f) { text(heading, 0, 0) }
            textRight(facts, WIDTH - SIDE, 10)
            for (block in all) {
                if (block.card && card) {
                    at(block.x - 5f, block.y - 5f) {
                        fill(0, 0, block.rows.width + 10, block.rows.height + 7, Theme.slot)
                    }
                }
                block.rows.draw(this, block.x, block.y)
            }
        }
    }

    private fun layOut(tab: TabList): List<Placed> {
        val island = Boards.place.island
        heading = Theme.paint(Cards.island(island))
        val lobby = tab.lobby(island).replace("/", " of ")
        facts =
            Theme.paint(
                listOf(if (lobby.isEmpty()) "" else "§7$lobby players", ping(), ticks(), "§8${tab.info("Server")}")
                    .filter { it.isNotEmpty() }
                    .joinToString("   "),
            )
        val out = mutableListOf(Placed(CardRows(players(tab), PLAYERS), SIDE + 5, TOP, true))
        val sections = tab.sections.sortedBy { ORDER.indexOf(it.title).let { at -> if (at < 0) ORDER.size else at } }
        val cards =
            sections.filter { it.title !in ISLAND && !Cards.isIdle(it.value) }.map { short(Cards.of(tab, it)) } +
                listOf(
                    // The effects are not in the list but below it.
                    if (effects.isEmpty()) effects else listOf(Cards.head("Effects")) + effects,
                )
        val info = tab.info.map(CardRow::of).filter { it.left != "§fServer" }
        val ends = IntArray(COLUMNS) { TOP }
        for (card in cards + listOf(listOf(Cards.head("Island")) + info)) {
            if (card.size < 2 && card
                    .firstOrNull()
                    ?.right
                    .orEmpty()
                    .length < 3
            ) {
                continue
            }
            val column = ends.indices.minBy { ends[it] }
            val rows = CardRows(card, CARD)
            out += Placed(rows, SIDE + PLAYERS + 20 + column * (CARD + 15), ends[column], true)
            ends[column] += rows.height + 12
        }
        bottom = maxOf(ends.max(), TOP + out[0].rows.height + 12) + 3
        return out
    }

    /** Hypixel says 1 where it does not want to tell. */
    private fun ping(): String {
        val game = Minecraft.getInstance()
        val ms = game.connection?.getPlayerInfo(game.user.profileId)?.latency ?: 0
        return if (ms <= 1) "" else "§7$ms ms"
    }

    private fun ticks() = pace.ticks
        ?.let {
            val color = if (it > 19) {
                "§7"
            } else if (it > 15) {
                "§e"
            } else {
                "§c"
            }
            "$color${"%.1f".format(Locale.ROOT, it)} TPS"
        }.orEmpty()

    private fun players(tab: TabList): List<CardRow> {
        val me = Minecraft.getInstance().user.name
        val rows = tab.groups.filter { it.count > 0 }.flatMap { group ->
            val lines = group.players.sortedByDescending { it.name == me || it.name in Party.names }.map {
                val color = if (it.name == me) {
                    "§e"
                } else if (it.name in Party.names) {
                    "§d"
                } else {
                    "§f"
                }
                val name = "$color${it.name}"
                CardRow(if (it.level.isEmpty()) name else "${it.level} $name", "§8${it.note}", 10)
            }
            // A full hub has more players than the panel has lines.
            val hidden = group.count - minOf(lines.size, MOST_PLAYERS)
            listOf(CardRow.SPACE, Cards.head(group.title, "${group.count}")) + lines.take(MOST_PLAYERS) +
                if (hidden > 0) listOf(CardRow("§7and $hidden more")) else emptyList()
        }
        return rows.drop(1)
    }

    private fun short(rows: List<CardRow>) =
        if (rows.size <= MOST_ROWS) rows else rows.take(MOST_ROWS) + CardRow("§7and ${rows.size - MOST_ROWS} more")

    private companion object {
        const val EDGE = 11
        const val SLIDE = 14
        const val SIDE = 7
        const val TOP = 34
        const val PLAYERS = 116
        const val CARD = 144
        const val COLUMNS = 3
        const val WIDTH = SIDE * 2 + PLAYERS + 20 + COLUMNS * (CARD + 15) - 10
        const val MOST_PLAYERS = 24
        const val MOST_ROWS = 13
        val ISLAND = setOf("Area", "Dungeon")
        val ORDER =
            listOf(
                "Commissions",
                "Powders",
                "Forges",
                "Minions",
                "Profile",
                "Pet",
                "Skills",
                "Stats",
                "Event",
                "Election",
            )
        val GOD_POTION by HypixelValues.pattern("tab_list.god_potion")
        val COOKIE by HypixelValues.pattern("tab_list.booster_cookie")
    }
}
