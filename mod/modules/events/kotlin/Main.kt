package dev.omega24.geode.module.events

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Happening
import dev.omega24.geode.game.IslandEvents
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.SidebarLine.SidebarLineKind
import dev.omega24.geode.game.Sidebars
import dev.omega24.geode.game.bossBars
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.ListPart
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.show
import net.minecraft.client.Minecraft

/** The event of the island and the next one, in place of boss bars and lines of the scoreboard. */
class Main : Module() {
    override val page = SettingsPage.HUD
    override val title = "Island events"

    private var next: String? = null
    private var starts = 0L

    override fun Scope.start() {
        val zone by switch("zone", "Where it is")
        val soon by switch("soon", "Starting soon")
        val season by switch("season", "Calendar event")
        val card = Card()
        // The boss bar and the scoreboard leave them out now.
        Sidebars.own(this, SidebarLineKind.HAPPENING)
        GameEvents.world.listen { next = null }
        Chats.heard.listen { message ->
            val (name, seconds) = IslandEvents.announced(message) ?: return@listen
            next = name
            starts = Dates.now() + seconds * 1000L
        }
        var ticks = 0
        GameEvents.tick.listen { game ->
            if (++ticks % EVERY != 0) return@listen
            val all = if (Boards.place.inSkyBlock) {
                listOfNotNull(
                    now(game),
                    if (soon) next() else null,
                    if (season) IslandEvents.season(ScreenTextReader.tab) else null,
                )
            } else {
                emptyList()
            }
            card.set(if (zone) all else all.map { it.copy(zone = "") })
        }
        Theme.changed.listen { card.set(emptyList()) }
        show(card)
    }

    private fun now(game: Minecraft) =
        game.bossBars.firstNotNullOfOrNull(IslandEvents::bar) ?: IslandEvents.mining(ScreenTextReader.tab)

    private fun next(): Happening? {
        val left = (starts - Dates.now() + 999) / 1000
        if (left <= 0) next = null
        return next?.let { Happening(it, startsIn = "${left}s") }
    }

    private companion object {
        const val EVERY = 4
    }
}

private class Card : ListPart("events", Zone.NOTES, 0) {
    private var shown = emptyList<Happening>()
    override var lines = emptyList<CardRow>()
        private set

    fun set(events: List<Happening>) {
        if (events == shown) return
        shown = events
        lines = events.flatMap { event ->
            val time = if (event.startsIn.isEmpty()) "§f${event.left}" else "§7in §f${event.startsIn}"
            listOfNotNull(
                CardRow(event.name, time),
                CardRow("§7${event.zone}").takeIf { event.zone.isNotEmpty() },
            )
        }
    }
}
