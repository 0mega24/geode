package dev.omega24.geode.module.events

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Happening
import dev.omega24.geode.game.Happenings
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.SidebarLine.Kind
import dev.omega24.geode.game.Sidebars
import dev.omega24.geode.game.Stats
import dev.omega24.geode.game.bossBars
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Row
import dev.omega24.geode.hud.Rows
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.show
import net.minecraft.client.Minecraft

/** The event of the island and the next one, in place of boss bars and lines of the scoreboard. */
class Main : Module() {
    override val page = Page.HUD
    override val title = "Island events"

    private var next: String? = null
    private var starts = 0L

    override fun Scope.start() {
        val zone by switch("zone", "Where it is")
        val soon by switch("soon", "Starting soon")
        val season by switch("season", "Calendar event")
        val card = Card()
        // The boss bar and the scoreboard leave them out now.
        Sidebars.own(this, Kind.HAPPENING)
        Incoming.world.listen { next = null }
        Chats.heard.listen { message ->
            val (name, seconds) = Happenings.announced(message) ?: return@listen
            next = name
            starts = System.currentTimeMillis() + seconds * 1000L
        }
        var ticks = 0
        Incoming.tick.listen { game ->
            if (++ticks % EVERY != 0) return@listen
            val all = if (Boards.place.inSkyBlock) {
                listOfNotNull(now(game), if (soon) next() else null, if (season) Happenings.season(Stats.tab) else null)
            } else {
                emptyList()
            }
            card.set(if (zone) all else all.map { it.copy(zone = "") })
        }
        Theme.changed.listen { card.set(emptyList()) }
        show(card)
    }

    private fun now(game: Minecraft) =
        game.bossBars.firstNotNullOfOrNull(Happenings::bar) ?: Happenings.mining(Stats.tab)

    private fun next(): Happening? {
        val left = (starts - System.currentTimeMillis() + 999) / 1000
        if (left <= 0) next = null
        return next?.let { Happening(it, startsIn = "${left}s") }
    }

    private companion object {
        const val EVERY = 4
    }
}

private class Card : HudPart("events", Zone.NOTES, 0) {
    private var shown = emptyList<Happening>()
    private var rows: Rows? = null

    override val title get() = "Island events"
    override val hasCard get() = true
    override val width get() = (rows?.width ?: 0) + 2 * SIDE
    override val height get() = (rows?.height ?: 0) + 2 * SIDE - 3
    override val visible get() = rows != null

    fun set(events: List<Happening>) {
        if (events == shown) return
        shown = events
        val lines = events.flatMap { event ->
            val time = if (event.startsIn.isEmpty()) "§f${event.left}" else "§7in §f${event.startsIn}"
            listOfNotNull(
                Row(event.name, time),
                Row("§7${event.zone}").takeIf { event.zone.isNotEmpty() },
            )
        }
        rows = if (lines.isEmpty()) null else Rows(lines, Rows.wish(lines).coerceIn(NARROW, WIDE))
    }

    override fun Canvas.draw() {
        if (card) tile(width, height)
        rows?.draw(this, SIDE, SIDE)
    }

    private companion object {
        const val SIDE = 6

        /** So that it does not get wider and smaller with each second. */
        const val NARROW = 100
        const val WIDE = 158
    }
}
