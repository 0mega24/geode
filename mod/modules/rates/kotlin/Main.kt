package dev.omega24.geode.module.rates

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Setting
import dev.omega24.geode.data.NpcPrices
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Kills
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.Tally
import dev.omega24.geode.game.Times
import dev.omega24.geode.game.roman
import dev.omega24.geode.game.short
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.ListPart
import dev.omega24.geode.hud.PartAction
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.show
import dev.omega24.geode.hud.turned
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen

/** What you get while you play, per hour or in total. */
class Main : Module() {
    override val title = "Session rates"
    override val screen: (Screen?) -> Screen = { parent ->
        TableScreen(recent, source.value == "npc" || source.value == "both", parent)
    }
    private val recent = Recent()
    private lateinit var source: Setting<String>

    override fun Scope.start() {
        lateinit var rates: Rates
        val shown = switch("shown", "Show the running session", false)
        val items = setting("items", "Items at most", 3, Kind.Number(0..8)) { rates.read() }
        val view = setting("view", "Show per", "hour", VIEWS) { rates.read() }
        val unit =
            setting("unit", "Count items as", "received", UNITS) { rates.read() }
        val levels = switch("levels", "Time to next collection level") { rates.read() }
        val coins = setting("coins", "Coins from", "npc", COINS) { rates.read() }
        source = coins
        val kills = setting("kills", "Mobs at most", 1, Kind.Number(0..5)) { rates.read() }
        val procs = setting("procs", "Procs at most", 3, Kind.Number(0..8)) { rates.read() }
        val latest = setting("recent", "Recent drops at most", 0, Kind.Number(0..8)) { rates.read() }
        val next by setting("next", "Next view key", "key.keyboard.u", Kind.Key)
        rates = Rates(
            object : Options {
                override val items by items
                override val view by view
                override val coins by coins
                override val kills by kills
                override val procs by procs
                override val hasPowderCard get() = Hud.drawn.keys.any { it.name == "powder" } &&
                    settings.of("powder").any { it.name == "powder" && it.value == true }
                override val unit by unit
                override val levels by levels
                override val isShown by shown
                override val latest by latest
            },
            recent,
        )
        NpcPrices.open()
        var ticks = 0
        GameEvents.tick.listen { if (++ticks % 20 == 0) rates.read() }
        Theme.changed.listen { rates.read() }
        GameEvents.key.listen { key ->
            if (key == next && rates.visible) {
                view.value = VIEWS.choices[(VIEWS.choices.indexOf(view.value) + 1) % VIEWS.choices.size]
            }
        }
        ScreenTextReader.tabRead.listen { tab ->
            tab.section("Collection")?.let { rates.collections = Collected.read(it.lines) }
        }
        val spent = Spent()
        GameEvents.tick.listen {
            if (ticks % 20 == 0 && Boards.place.inSkyBlock && !Session.isPaused) {
                spent.add(if (Menus.title.isEmpty()) Boards.place.area else Spent.MENUS)
            }
        }
        command("times", "where the time of this session went") { spent.list() }
        val sessions = Sessions()

        fun renew() {
            sessions.renew()
            spent.clear()
            recent.clear()
            Session.isPaused = false
            rates.read()
        }

        fun begin(): String {
            renew()
            shown.value = true
            return "§7Your session starts now. §f/geode session stop§7 ends it"
        }
        val pause by setting("pause", "Start and pause session key", "", Kind.Key)
        GameEvents.key.listen {
            if (it == pause && Boards.place.inSkyBlock) Chats.tell(if (shown.value) pause(rates) else begin())
        }
        GameEvents.tick.listen { if (ticks % MINUTE == 0) sessions.save() }
        onStop(sessions::save)
        Session.gained.listen {
            if (it.kind == "item" && !Session.isPaused) recent.add(it.name, it.amount, Dates.now())
        }

        fun table(parent: Screen?): String {
            val game = Minecraft.getInstance()
            game.schedule { game.gui.setScreen(screen(parent)) }
            return "§7Opening the items of this session"
        }
        rates.offers = {
            val all = PartAction("All items") { table(Minecraft.getInstance().gui.screen()) }
            listOf(view.turned(), all, PartAction("New session", asks = true, run = ::renew))
        }
        val help = "what you got; table, start, stop, pause, name Rubies, new, compare 1 2, remove 3, drop Coal"
        command("session", help, ::next) { line ->
            val rest = line.substringAfter(' ', "").trim()
            when (line.substringBefore(' ')) {
                "" -> {
                    list(sessions.all())
                }

                "table" -> {
                    table(null)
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

                "drop" -> {
                    drop(rest, unit.value).also {
                        sessions.save()
                        rates.read()
                    }
                }

                else -> {
                    "§cOne of: ${WORDS.joinToString()}"
                }
            }
        }
        val slain = Slain()
        Kills.killed.listen(slain::add)
        GameEvents.tick.listen { if (ticks % MINUTE == 0) slain.save() }
        onStop(slain::save)
        val log by switch("log", "Log to geode/events")
        val events = EventLog()
        Session.gained.listen { if (log) events.add(it) }
        GameEvents.tick.listen { if (ticks % MINUTE == 0) events.save() }
        onStop(events::save)
        command("kills", "the mobs you killed on this profile since Geode counts; a name shows only those") {
            slain.list(it)
        }
        show(rates)
    }

    private fun next(typed: List<String>) = when (typed) {
        emptyList<String>() -> WORDS
        listOf("drop") -> Session.all.flatMap(Tally::names).map { it.withoutColors }
        else -> emptyList()
    }

    private fun pause(rates: Rates): String {
        Session.isPaused = !Session.isPaused
        rates.read()
        return if (Session.isPaused) "§7The session is paused" else "§7The session goes on"
    }

    private fun list(all: List<Run>) = all.take(LISTED).withIndex().joinToString("\n") { (i, run) ->
        val most = run.totals.entries
            .maxByOrNull { it.value.hour ?: 0.0 }
            ?.let { " §8${it.key} ${it.value.hour?.let(::short) ?: "-"}/h" }
        "§b$i §f${run.title} §7${Times.minutes(run.busy)}${most.orEmpty()}" + if (i == 0) " §8runs" else ""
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

    private fun drop(typed: String, unit: String): String {
        val units = Units(SkyItems.catalog)
        val isGone = Session.remove { units.isIn(it, typed, unit) }
        return if (isGone) "§f$typed §7is out of this session" else "§cNothing in this session has that name"
    }

    private companion object {
        val WORDS = listOf("table", "start", "stop", "pause", "name", "new", "compare", "remove", "drop")
        const val MINUTE = 1200
        const val LISTED = 12
    }
}

private val VIEWS = Kind.Choice(listOf("hour", "minute", "total", "both"))
private val UNITS = Kind.Choice(listOf("received", "raw", "enchanted", "coins"))
private val COINS = Kind.Choice(listOf("npc", "purse", "both", "off"))

private interface Options {
    val items: Int
    val view: String
    val coins: String
    val kills: Int
    val procs: Int
    val hasPowderCard: Boolean
    val unit: String
    val levels: Boolean
    val isShown: Boolean
    val latest: Int
}

private class Rates(private val options: Options, private val recent: Recent) : ListPart("rates", Zone.NOTES, 1) {
    override val comes get() = super.comes + (Style.NUMBERS to "short")
    override var lines = emptyList<CardRow>()
        private set
    var collections = emptyList<Collected>()

    override val hasMenuChoice get() = true
    override val inMenus get() = false
    override val visible get() = options.isShown && super.visible

    fun read() {
        val now = Dates.now()
        val all = Session.all
        if (!Session.isPaused && all.all { it.isIdle(now) }) {
            lines = emptyList()
            return
        }
        val lines = mutableListOf<CardRow>()

        fun add(name: String, tally: Tally, total: Double, color: String) {
            if (total > 0) show(tally, total)?.let { lines += CardRow(name, color + it) }
        }
        val items = Session.items
        val units = Units(SkyItems.catalog)
        val color = if (options.unit == "coins") "§6" else "§f"
        for ((name, total) in units.read(items, options.unit).filterNot { hides(it.first) }.take(options.items)) {
            add(name, items, total, color)
        }
        if (options.levels) lines += levels(units)
        if (options.coins == "npc" || options.coins == "both") {
            add("§7NPC value", items, items.names().sumOf { items.total(it) * NpcPrices.of(it) }, "§6")
        }
        if (options.coins == "purse" || options.coins == "both") {
            add("§7Purse", Session.coins, Session.coins.total("Coins"), "§6")
        }
        for (name in Session.points.names().filterNot { options.hasPowderCard && it.endsWith(" powder") }) {
            add("§7$name", Session.points, Session.points.total(name), if ("XP" in name) "§b" else "§d")
        }
        val kills = Session.kills
        kills
            .names()
            .filterNot(::hides)
            .take(options.kills)
            .forEach { add("§7$it", kills, kills.total(it), "§c") }
        val procs = Session.procs
        procs
            .names()
            .filterNot(::hides)
            .take(options.procs)
            .forEach { add("§7$it", procs, procs.total(it), "§e") }
        if (lines.isEmpty()) return
        lines += latest(now)
        val head =
            CardRow(if (Session.isPaused) "§ePaused" else "§eSession", "§7" + Times.minutes(all.maxOf { it.busy }))
        val shown = listOf(head) + lines
        this.lines = shown
    }

    private fun latest(now: Long): List<CardRow> {
        val drops = recent.last(options.latest) { hides(it) || Session.items.total(it) <= 0 }
        if (drops.isEmpty()) return emptyList()
        return listOf(CardRow("§eRecent")) +
            drops.map { CardRow(it.name, "§a+${look.number(it.count)} §8${TableScreen.ago(now - it.time)}") }
    }

    private fun levels(units: Units): List<CardRow> {
        if (collections.isEmpty()) return emptyList()
        val got = HashMap<String, Double>()
        for (name in Session.items.names()) {
            val (raw, count) = units.raw(name, Session.items.total(name))
            got.merge(raw.withoutColors, count, Double::plus)
        }
        return collections.mapNotNull { one ->
            val hourly = got[one.name]?.let(Session.items::perHour)?.takeIf { it > 0 } ?: return@mapNotNull null
            val level = (roman(one.level) ?: 0) + 1
            CardRow("§7to ${one.name} $level", "§a" + Times.minutes((one.hours(hourly) * Tally.HOUR).toLong()))
        }
    }

    /** Null while there is too little time to say it. */
    private fun show(tally: Tally, total: Double): String? {
        val hour = tally.perHour(total)
        return when (options.view) {
            "total" -> look.number(total)
            "minute" -> hour?.let { "${look.number(it / 60)}/m" }
            "both" -> look.number(total) + hour?.let { " §8${look.number(it)}/h" }.orEmpty()
            else -> hour?.let { "${look.number(it)}/h" }
        }
    }
}
