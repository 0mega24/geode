package dev.omega24.geode.module.rates

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.NpcPrices
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.Tally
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
    override val title = "Rates"
    override val help = "Items, coins, powder and skill XP. Time without any gain does not count"

    override fun Scope.start() {
        lateinit var rates: Rates
        val items = setting("items", "Most items to show", 3, Kind.Number(0..8)) { rates.read() }
        val view = setting("view", "What the numbers are", "hour", VIEWS) { rates.read() }
        val coins = setting("coins", "Coins from NPC prices or the purse", "npc", COINS) { rates.read() }
        val place = setting("place", "Where", "right", PLACES) { rates.zone = zone(it) }
        val menus = switch("menus", "Stay while a menu is open", false)
        val next by setting("next", "Key for the next view", "key.keyboard.k", Kind.Key)
        rates = Rates(
            zone(place.value),
            object : Options {
                override val items by items
                override val view by view
                override val coins by coins
                override val menus by menus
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
        command("rates-reset", "start to count the rates from zero") {
            Session.clear()
            rates.read()
            "§fThe rates start from zero"
        }
        show(rates)
    }

    private fun zone(place: String) = if (place == "left") Zone.LEFT else Zone.NOTES
}

private val VIEWS = Kind.Choice(listOf("hour", "minute", "total", "both"))
private val COINS = Kind.Choice(listOf("npc", "purse", "both", "off"))
private val PLACES = Kind.Choice(listOf("right", "left"))

private interface Options {
    val items: Int
    val view: String
    val coins: String
    val menus: Boolean
}

private class Rates(zone: Zone, private val options: Options) : HudPart("rates", zone, 1) {
    private var rows: Rows? = null

    override val hasCard get() = true
    override val inMenus get() = options.menus
    override val width get() = (rows?.width ?: 0) + 2 * SIDE
    override val height get() = (rows?.height ?: 0) + 2 * SIDE - 3
    override val visible get() = rows != null

    fun read() {
        val now = System.currentTimeMillis()
        val all = listOf(Session.items, Session.coins, Session.points)
        if (all.all { it.isIdle(now) }) {
            rows = null
            return
        }
        val lines = mutableListOf<Row>()

        fun add(name: String, tally: Tally, total: Double, color: String) {
            if (total > 0) show(tally, total)?.let { lines += Row(name, color + it) }
        }
        val items = Session.items
        for (name in items.names().take(options.items)) add(name, items, items.total(name), "§f")
        if (options.coins == "npc" || options.coins == "both") {
            add("§7NPC value", items, items.names().sumOf { items.total(it) * NpcPrices.of(it) }, "§6")
        }
        if (options.coins == "purse" || options.coins == "both") {
            add("§7Purse", Session.coins, Session.coins.total("Coins"), "§6")
        }
        for (name in Session.points.names()) {
            add("§7$name", Session.points, Session.points.total(name), if ("XP" in name) "§b" else "§d")
        }
        if (lines.isEmpty()) return
        val head = Row("§eSession", "§7" + time(all.maxOf { it.busy }))
        val shown = listOf(head) + lines
        rows = Rows(shown, Rows.wish(shown).coerceIn(NARROW, WIDE))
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

    private fun time(ms: Long): String {
        val minutes = ms / 60_000
        return if (minutes < 60) "${minutes}m" else "${minutes / 60}h ${minutes % 60}m"
    }

    override fun Canvas.draw() {
        if (card) tile(width, height)
        rows?.draw(this, SIDE, SIDE)
    }

    private companion object {
        const val NARROW = 100
        const val WIDE = 158
        const val SIDE = 6
    }
}
