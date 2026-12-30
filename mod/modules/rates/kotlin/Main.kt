package dev.omega24.geode.module.rates

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.NpcPrices
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Kills
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.Stats
import dev.omega24.geode.game.Tally
import dev.omega24.geode.game.roman
import dev.omega24.geode.game.short
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Row
import dev.omega24.geode.hud.Rows
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.show

/** What you get while you play, per hour or in total. */
class Main : Module() {
    override val page = Page.TRACKERS
    override val title = "Session rates"

    override fun Scope.start() {
        lateinit var rates: Rates
        val shown = switch("shown", "Show the running session", false)
        val items = setting("items", "Items at most", 3, Kind.Number(0..8)) { rates.read() }
        val view = setting("view", "Show per", "hour", VIEWS) { rates.read() }
        val unit =
            setting("unit", "Count items as", "received", UNITS) { rates.read() }
        val levels = switch("levels", "Time to next collection level") { rates.read() }
        val coins = setting("coins", "Coins from", "npc", COINS) { rates.read() }
        val kills = setting("kills", "Mobs at most", 1, Kind.Number(0..5)) { rates.read() }
        val next by setting("next", "Next view key", "key.keyboard.k", Kind.Key)
        rates = Rates(
            object : Options {
                override val items by items
                override val view by view
                override val coins by coins
                override val kills by kills
                override val unit by unit
                override val levels by levels
                override val isShown by shown
            },
        )
        NpcPrices.open()
        var ticks = 0
        Incoming.tick.listen { if (++ticks % 20 == 0) rates.read() }
        Theme.changed.listen { rates.read() }
        Incoming.key.listen { key ->
            if (key == next && rates.visible) {
                view.value = VIEWS.choices[(VIEWS.choices.indexOf(view.value) + 1) % VIEWS.choices.size]
            }
        }
        Stats.tabRead.listen { tab ->
            tab.section("Collection")?.let { rates.collections = Collected.read(it.lines) }
        }
        val spent = Spent()
        Incoming.tick.listen {
            if (ticks % 20 == 0 && Boards.place.inSkyBlock && !Session.isPaused) {
                spent.add(if (Menus.title.isEmpty()) Boards.place.area else Spent.MENUS)
            }
        }
        command("times", "where the time of this session went") { spent.list() }
        val sessions = Sessions()

        fun renew() {
            sessions.renew()
            spent.clear()
            Session.isPaused = false
            rates.read()
        }

        fun begin(): String {
            renew()
            shown.value = true
            return "§7Your session starts now. §f/geode session stop§7 ends it"
        }
        val pause by setting("pause", "Start and pause session key", "", Kind.Key)
        Incoming.key.listen {
            if (it == pause && Boards.place.inSkyBlock) Chats.tell(if (shown.value) pause(rates) else begin())
        }
        Incoming.tick.listen { if (ticks % MINUTE == 0) sessions.save() }
        onStop(sessions::save)
        val help = "what you got; start, stop, pause, name Rubies, new, compare 1 2, remove 3"
        command("session", help, ::next) { line ->
            val rest = line.substringAfter(' ', "").trim()
            when (line.substringBefore(' ')) {
                "" -> {
                    list(sessions.all())
                }

                "start" -> {
                    begin()
                }

                "stop" -> {
                    sessions.save()
                    shown.value = false
                    "§7The session is over. §f/geode session§7 has all of them"
                }

                "pause" -> {
                    pause(rates)
                }

                "name" -> {
                    if (rest.isEmpty()) "§cWhich name?" else "§7It is §f$rest§7 now".also { sessions.call(rest) }
                }

                "new" -> {
                    "§7A new session. The old one is kept".also {
                        renew()
                    }
                }

                "compare" -> {
                    compare(sessions.all(), rest)
                }

                "remove" -> {
                    remove(sessions, rest)
                }

                else -> {
                    "§cOne of: ${WORDS.joinToString()}"
                }
            }
        }
        val slain = Slain()
        Kills.killed.listen(slain::add)
        Incoming.tick.listen { if (ticks % MINUTE == 0) slain.save() }
        onStop(slain::save)
        val log by switch("log", "Log to geode/events")
        val events = EventLog()
        Session.gained.listen { if (log) events.add(it) }
        Incoming.tick.listen { if (ticks % MINUTE == 0) events.save() }
        onStop(events::save)
        command("kills", "the mobs you killed on this profile since Geode counts; a name shows only those") {
            slain.list(it)
        }
        show(rates)
    }

    private fun next(typed: List<String>) = if (typed.isEmpty()) WORDS else emptyList()

    private fun pause(rates: Rates): String {
        Session.isPaused = !Session.isPaused
        rates.read()
        return if (Session.isPaused) "§7The session is paused" else "§7The session goes on"
    }

    private fun list(all: List<Run>) = all.take(LISTED).withIndex().joinToString("\n") { (i, run) ->
        val most = run.totals.entries
            .maxByOrNull { it.value.hour ?: 0.0 }
            ?.let { " §8${it.key} ${it.value.hour?.let(::short) ?: "-"}/h" }
        "§b$i §f${run.title} §7${time(run.busy)}${most.orEmpty()}" + if (i == 0) " §8runs" else ""
    }

    private fun compare(all: List<Run>, typed: String): String {
        val numbers = typed.split(' ').filter { it.isNotEmpty() }.map { it.toIntOrNull() ?: -1 }
        val old = all.getOrNull(numbers.firstOrNull() ?: 1)
        val new = all.getOrNull(numbers.getOrNull(1) ?: 0)
        if (old == null || new == null) return "§cWhich? §f/geode session§7 has the numbers; 0 is the one that runs"
        return "§f${old.title} §8> §f${new.title}\n" +
            Run.compare(old, new).joinToString("\n").ifEmpty { "§7Nothing yet" }
    }

    private fun remove(sessions: Sessions, typed: String): String {
        val run = typed.toIntOrNull()?.takeIf { it > 0 }?.let(sessions.all()::getOrNull) ?: return "§cWhich number?"
        sessions.remove(run)
        return "§f${run.title} §7is gone"
    }

    private companion object {
        val WORDS = listOf("start", "stop", "pause", "name", "new", "compare", "remove")
        const val MINUTE = 1200
        const val LISTED = 12
    }
}

private fun time(ms: Long): String {
    val minutes = ms / 60_000
    return if (minutes < 60) "${minutes}m" else "${minutes / 60}h ${minutes % 60}m"
}

private val VIEWS = Kind.Choice(listOf("hour", "minute", "total", "both"))
private val UNITS = Kind.Choice(listOf("received", "raw", "enchanted", "coins"))
private val COINS = Kind.Choice(listOf("npc", "purse", "both", "off"))

private interface Options {
    val items: Int
    val view: String
    val coins: String
    val kills: Int
    val unit: String
    val levels: Boolean
    val isShown: Boolean
}

private class Rates(private val options: Options) : HudPart("rates", Zone.NOTES, 1) {
    private var rows: Rows? = null
    var collections = emptyList<Collected>()

    override val hasCard get() = true
    override val hasMenuChoice get() = true
    override val inMenus get() = false
    override val width get() = (rows?.width ?: 0) + 2 * SIDE
    override val height get() = (rows?.height ?: 0) + 2 * SIDE - 3
    override val least get() = Rows.LEAST
    override val visible get() = options.isShown && rows != null

    fun read() {
        val now = Dates.now()
        val all = Session.all
        if (!Session.isPaused && all.all { it.isIdle(now) }) {
            rows = null
            return
        }
        val lines = mutableListOf<Row>()

        fun add(name: String, tally: Tally, total: Double, color: String) {
            if (total > 0) show(tally, total)?.let { lines += Row(name, color + it) }
        }
        val items = Session.items
        val units = Units(SkyItems.catalog)
        val color = if (options.unit == "coins") "§6" else "§f"
        for ((name, total) in units.read(items, options.unit).take(options.items)) add(name, items, total, color)
        if (options.levels) lines += levels(units)
        if (options.coins == "npc" || options.coins == "both") {
            add("§7NPC value", items, items.names().sumOf { items.total(it) * NpcPrices.of(it) }, "§6")
        }
        if (options.coins == "purse" || options.coins == "both") {
            add("§7Purse", Session.coins, Session.coins.total("Coins"), "§6")
        }
        for (name in Session.points.names()) {
            add("§7$name", Session.points, Session.points.total(name), if ("XP" in name) "§b" else "§d")
        }
        val kills = Session.kills
        for (name in kills.names().take(options.kills)) add("§7$name", kills, kills.total(name), "§c")
        if (lines.isEmpty()) return
        val head = Row(if (Session.isPaused) "§ePaused" else "§eSession", "§7" + time(all.maxOf { it.busy }))
        val shown = listOf(head) + lines
        rows = Rows(shown, Rows.CARD)
    }

    private fun levels(units: Units): List<Row> {
        if (collections.isEmpty()) return emptyList()
        val got = HashMap<String, Double>()
        for (name in Session.items.names()) {
            val (raw, count) = units.raw(name, Session.items.total(name))
            got.merge(raw.replace(CODE, ""), count, Double::plus)
        }
        return collections.mapNotNull { one ->
            val hourly = got[one.name]?.let(Session.items::perHour)?.takeIf { it > 0 } ?: return@mapNotNull null
            val level = (roman(one.level) ?: 0) + 1
            Row("§7to ${one.name} $level", "§a" + time((one.hours(hourly) * Tally.HOUR).toLong()))
        }
    }

    /** Null while there is too little time to say it. */
    private fun show(tally: Tally, total: Double): String? {
        val hour = tally.perHour(total)
        return when (options.view) {
            "total" -> short(total)
            "minute" -> hour?.let { "${short(it / 60)}/m" }
            "both" -> short(total) + hour?.let { " §8${short(it)}/h" }.orEmpty()
            else -> hour?.let { "${short(it)}/h" }
        }
    }

    override fun Canvas.draw() {
        val rows = rows?.within(room - 2 * SIDE + 3) ?: return
        if (card) tile(width, rows.height + 2 * SIDE - 3)
        rows.draw(this, SIDE, SIDE)
    }

    private companion object {
        val CODE = Regex("§.")
        const val SIDE = 6
    }
}
