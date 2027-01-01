package dev.omega24.geode.module.pickups

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.plain
import dev.omega24.geode.game.Alerts
import dev.omega24.geode.game.Gain
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.InventoryChanges
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.SidebarLine
import dev.omega24.geode.game.Sidebars
import dev.omega24.geode.hud.show

/** After Skyblocker's ItemPickupWidget (LGPL-3.0): one line per item, which adds up while it stays. */
class Main : Module() {
    override val title = "Item pickups"

    override fun Scope.start() {
        val sacks by switch("sacks", "Sacks")
        val shards by switch("shards", "Shards")
        val losses by switch("losses", "Lost items", false)
        val coins by switch("coins", "Coins", false)
        val seconds by setting("seconds", "Shown for", 4, Kind.Number(1..15, unit = " s"))
        val most by setting("lines", "Lines at once", MOST, Kind.Number(1..MOST))
        val lines = Lines({ most }) { seconds * 1000L }
        val picture by switch("picture", "Picture") { lines.redo() }
        val order by setting("order", "Order", Pickups.AUTO, Kind.Choice(Pickups.ORDERS)) { lines.redo() }
        val have by switch("have", "How many you have now", false) { lines.redo() }
        val pickups = Pickups(lines, { picture }, { have }) { order }
        val addShard = shards { lines.add(it, Dates.now()) }
        InventoryChanges.changed.listen {
            val isWanted = when (it.source) {
                Gain.ChangeSource.INVENTORY -> true
                Gain.ChangeSource.SACKS -> sacks
                Gain.ChangeSource.SHARDS -> shards
            }
            if (isWanted && (losses || it.count > 0 || it.isTurned)) {
                if (it.source == Gain.ChangeSource.SHARDS) addShard(it) else lines.add(it, Dates.now())
            }
        }
        val purse = Purse()
        GameEvents.world.listen { purse.forget() }
        ScreenTextReader.sidebarRead.listen { all ->
            if (!coins) return@listen purse.forget()
            val shown = all.firstOrNull { it.kind == SidebarLine.SidebarLineKind.PURSE } ?: return@listen
            purse.read(shown.value)?.let { lines.add(it, Dates.now()) }
        }
        board({ coins }) { seconds * 1000L }
        val place = part()
        val style = setting("style", "Style", CARD, Kind.Choice(listOf(CARD, "text", "tiles"))) {
            place.stop()
            place.show(pickups.look(it))
        }
        place.show(pickups.look(style.value))
    }

    /**
     * The chat tells of a shard, and may do so as a toast. You asked for that one and it says more, so then the shard is
     * not in the list too. Until the end of the tick it is not known.
     */
    private fun Scope.shards(add: (Gain) -> Unit): (Gain) -> Unit {
        val told = mutableListOf<Gain>()
        Alerts.toasted.listen { text -> told.removeAll { it.plainName in text.plain } }
        GameEvents.tick.listen {
            told.forEach(add)
            told.clear()
        }
        return { told += it }
    }

    /** Beside the values of the scoreboard, but for the [coins] while the list of pickups has them. */
    private fun Scope.board(coins: () -> Boolean, lifetime: () -> Long) {
        val gains = BoardGains(lifetime)
        val isShown by switch("board", "On the scoreboard", false) {
            gains.clear()
            Sidebars.gains = emptyMap()
        }
        GameEvents.world.listen { gains.clear() }
        ScreenTextReader.sidebarRead.listen { all ->
            if (isShown) all.forEach { gains.read(it.text.plain.trim(), Dates.now()) }
        }
        GameEvents.tick.listen {
            if (isShown) {
                Sidebars.gains =
                    gains.shown(Dates.now()) - if (coins()) setOf(BoardGains.PURSE) else emptySet()
            }
        }
        onStop { Sidebars.gains = emptyMap() }
    }

    /** Each look has a place of its own on the screen, so another one is another part. */
    private fun Pickups.look(style: String) = when (style) {
        "text" -> PickupText(this)
        "tiles" -> PickupTiles(this)
        else -> PickupCard(this)
    }

    private companion object {
        const val CARD = "card"

        /** More than one message of the sacks ever has, so all of it shows. */
        const val MOST = 30
    }
}
