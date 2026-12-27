package dev.omega24.geode.module.rates

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.short
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Row
import dev.omega24.geode.hud.Rows
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.show

/** What you get per hour, under the scoreboard, as on the look board. */
class Main : Module() {
    override val page = Page.TRACKERS
    override val title = "Rates per hour"
    override val help = "Items, coins, powder and skill XP per hour. Time without any gain does not count"

    override fun Scope.start() {
        val items by setting("items", "Most items to show", 3, Kind.Number(0..8))
        val rates = Rates { items }
        var ticks = 0
        Incoming.tick.listen { if (++ticks % 20 == 0) rates.read() }
        Theme.changed.listen { rates.read() }
        command("rates-reset", "start to count the rates from zero") {
            Session.clear()
            rates.read()
            "§fThe rates start from zero"
        }
        show(rates)
    }
}

private class Rates(private val mostItems: () -> Int) : HudPart("rates", Zone.LEFT, 1) {
    private var rows: Rows? = null

    override val width get() = rows?.width ?: 0
    override val height get() = rows?.height ?: 0
    override val visible get() = rows != null

    fun read() {
        val now = System.currentTimeMillis()
        val all = listOf(Session.items, Session.coins, Session.points)
        if (all.all { it.isIdle(now) }) {
            rows = null
            return
        }
        val lines = mutableListOf<Row>()
        for (name in Session.items.names().take(mostItems())) {
            Session.items.perHour(name)?.let { lines += rate(name, it, "§f") }
        }
        Session.coins.perHour("Coins")?.let { lines += rate("§7Coins", it, "§6") }
        for (name in Session.points.names()) {
            Session.points.perHour(name)?.let { lines += rate("§7$name", it, if ("XP" in name) "§b" else "§d") }
        }
        if (lines.isEmpty()) return
        lines += Row("§7Session", "§f" + time(all.maxOf { it.busy }))
        rows = Rows(lines, WIDTH)
    }

    private fun rate(name: String, value: Double, color: String) = Row(name, "$color${short(value)}/h")

    private fun time(ms: Long): String {
        val minutes = ms / 60_000
        return if (minutes < 60) "${minutes}m" else "${minutes / 60}h ${minutes % 60}m"
    }

    override fun Canvas.draw() {
        rows?.draw(this, INSET, 0)
    }

    private companion object {
        const val WIDTH = 124

        // In line with the text on the card above.
        const val INSET = 6
    }
}
