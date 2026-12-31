package dev.omega24.geode.module.pickups

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.game.Gain
import dev.omega24.geode.game.InventoryChanges
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.approach
import dev.omega24.geode.hud.short
import dev.omega24.geode.hud.show

/** After Skyblocker's ItemPickupWidget (LGPL-3.0): one line per item, which adds up while it stays. */
class Main : Module() {
    override val page = SettingsPage.HUD
    override val title = "Item pickups"

    override fun Scope.start() {
        val sacks by switch("sacks", "Sacks")
        val shards by switch("shards", "Shards")
        val losses by switch("losses", "Lost items", false)
        val seconds by setting("seconds", "Shown for", 4, Kind.Number(1..15, unit = " s"))
        // Above the scoreboard there is room for three; for more it goes down.
        val most by setting("lines", "Lines at once", 3, Kind.Number(1..8))
        val log = Log({ most }) { seconds * 1000L }
        InventoryChanges.changed.listen {
            val isWanted = when (it.source) {
                Gain.ChangeSource.INVENTORY -> true
                Gain.ChangeSource.SACKS -> sacks
                Gain.ChangeSource.SHARDS -> shards
            }
            if (isWanted && (losses || it.count > 0 || it.isTurned)) log.add(it)
        }
        show(log)
    }
}

private class Log(private val most: () -> Int, lifetime: () -> Long) : HudPart("pickups", Zone.CORNER, 0) {
    override val kind get() = PartKind.PASSING
    private val lines = Lines(most, lifetime)

    override val width = 160
    override val slides get() = true
    override val height get() = lines.shown.size * LINE
    override val reserved get() = most() * LINE
    override val visible: Boolean get() {
        lines.expire(Dates.now())
        return lines.shown.isNotEmpty()
    }

    fun add(gain: Gain) = lines.add(gain, Dates.now())

    override fun Canvas.draw() {
        val shown = lines.shown
        shown.forEachIndexed { i, line ->
            line.slide = approach(line.slide, 0f, seconds, 12f)
            val x = line.slide.toInt()
            // Behind the last line, so nothing below has to move for it.
            if (i < shown.lastIndex || lines.more == 0) {
                return@forEachIndexed text(font.short(line.text, width), x, i * LINE)
            }
            val more = "and ${lines.more} more"
            val room = width - font.width(more) - GAP
            val name = font.short(line.text, room)
            text(name, x, i * LINE)
            text(more, x + font.width(name) + GAP, i * LINE, Theme.quiet)
        }
    }

    private companion object {
        const val LINE = 11
        const val GAP = 6
    }
}
