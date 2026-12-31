package dev.omega24.geode.module.menu

import dev.omega24.geode.core.Dates
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Countdowns
import dev.omega24.geode.game.Times
import dev.omega24.geode.game.Warps
import dev.omega24.geode.game.plainName
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.Spot
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.Window
import dev.omega24.geode.ui.components.chart
import dev.omega24.geode.ui.components.gap
import dev.omega24.geode.ui.components.plate
import dev.omega24.geode.ui.components.slot
import dev.omega24.geode.ui.components.slots
import dev.omega24.geode.ui.components.spread
import dev.omega24.geode.ui.components.window
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.world.item.ItemStack

/** Something that waits for you or comes next. */
class News(val title: String, val value: String, val command: String?)

/** You in the middle with your stats, what you can do at both sides, and above it what needs you now. */
class SkyYou(screen: GeodeMenu, found: Map<String, Int>) : SkyMenu(screen, found) {
    private val stats = Notes.stats(lore("Stats & Equipment"))
    private val news = news()

    override fun StyledComponents.content(): Box {
        val left = YOU + PROGRESS
        val main = columns(buttons("Progress", left), you(left.size), buttons("Items and travel", ITEMS + TRAVEL))
        return groups(*listOfNotNull(head(), news(), main, signs(MORE)).toTypedArray())
    }

    private fun StyledComponents.news() = news.takeIf { it.isNotEmpty() }?.let { all ->
        grid(all.map { news(it) }, NEWS)
    }

    private fun StyledComponents.news(one: News) = plate(
        rows(row("§7${one.title}", isSmall = true), row(one.value)),
        press = Press(click = one.command?.let { { Chats.send(it) } }),
    )

    /** As high as the lists beside it, which have so many [lines]. */
    private fun StyledComponents.you(lines: Int): Box {
        val inside = pictured(window(FIGURE, lines, PLAYER), spread(lines) { isSmall -> stats(isSmall) })
        return list("Stats", listOf(plate(inside, press = Press(slot = found[STATS.slot]))))
    }

    private fun StyledComponents.stats(isSmall: Boolean) =
        stats.map { (name, value) -> ends(row("§7$name", isSmall), row(value, isSmall)) }

    /** What is ready comes first, then what you miss, then what is next. */
    private fun news(): List<News> {
        val now = Dates.now()
        val dues = Countdowns.all.groupBy { it.kind }.values
        val ready = dues.mapNotNull { all ->
            val done = all.filter { it.at <= now }
            val first = done.firstOrNull() ?: return@mapNotNull null
            News(first.name, if (done.size == 1) "§aready" else "§a${done.size} ready", first.command)
        }
        val cookie = Notes.of("Booster Cookie", lore("Booster Cookie"))?.takeIf { "not" in it }
        val event = Notes.event(lore("Calendar and Events"))
        val bank = lore("Personal Bank").firstOrNull { it.startsWith("Interest in:") }?.removePrefix("Interest in:")
        val next = dues.mapNotNull { all -> all.filter { it.at > now }.minByOrNull { it.at } }.sortedBy { it.at }
        val all = ready + listOfNotNull(
            cookie?.let { News("Booster Cookie", it, "/boostercookie") },
            event?.let { (name, time) -> News(name, "§6$time", "/calendar") },
            bank?.let { News("Bank interest", "§f${it.trim().lowercase()}", "/bank") },
        ) + next.map { News(it.name, "§f${Times.write(it.at - now)}", it.command) }
        return all.distinctBy { it.title }.take(NEWS)
    }

    private companion object {
        const val NEWS = 4
        const val FIGURE = 50

        /** How large you are in a window of this height. */
        const val TALL = 0.4f
        val PLAYER = Window { graphics, at, mouseX, mouseY ->
            val player = Minecraft.getInstance().player ?: return@Window
            InventoryScreen.extractEntityInInventoryFollowsMouse(
                graphics,
                at.left(),
                at.top(),
                at.right(),
                at.bottom(),
                (at.height() * TALL).toInt(),
                0.0625f,
                mouseX.toFloat(),
                mouseY.toFloat(),
                player,
            )
        }
    }
}

/** The islands about where they lie around the hub, one press from each, and all other buttons below. */
class SkyMap(screen: GeodeMenu, found: Map<String, Int>) : SkyMenu(screen, found) {
    private class Island(val warp: Warps, val x: Int, val y: Int, val from: Warps?)

    override fun StyledComponents.content(): Box {
        val spots = LinkedHashMap<Warps, Spot>()
        for (it in ISLANDS) spots[it.warp] = spot(it, spots[it.from])
        val rest = listOf(STATS) + YOU + PROGRESS + ITEMS + TRAVEL + MORE
        val chart = chart(WIDTH, HEIGHT, spots.values.toList())
        val page = groups(head(), chart, signs(rest))
        val list = listed()
        // Only the chart says when there is no room for it: the signs give way by themselves.
        return Box(page.need, maxOf(page.least, chart.need)) { room ->
            (if (chart.least <= room) page else list).lay(room)
        }
    }

    private fun spot(island: Island, from: Spot?) = with(island) {
        val isHere = Boards.place.island == warp.title
        Spot(x, y, ItemStack(warp.icon()), warp.title, from, isHere) { Chats.send("/warp ${warp.word}") }
    }

    private companion object {
        const val WIDTH = 376
        const val HEIGHT = 128

        /** After where the islands lie in the world of the game: the mines north, the park west, the farms north-east. */
        val ISLANDS = listOf(
            Island(Warps.HUB, 190, 80, null),
            Island(Warps.HOME, 156, 113, Warps.HUB),
            Island(Warps.GARDEN, 226, 113, Warps.HUB),
            Island(Warps.DEEP, 190, 47, Warps.HUB),
            Island(Warps.MINES, 190, 14, Warps.DEEP),
            Island(Warps.CRYSTALS, 260, 14, Warps.MINES),
            Island(Warps.SPIDER, 118, 43, Warps.HUB),
            Island(Warps.NETHER, 104, 14, Warps.SPIDER),
            Island(Warps.END, 38, 30, Warps.SPIDER),
            Island(Warps.PARK, 104, 80, Warps.HUB),
            Island(Warps.BAYOU, 38, 96, Warps.PARK),
            Island(Warps.BARN, 262, 47, Warps.HUB),
            Island(Warps.DESERT, 338, 30, Warps.BARN),
            Island(Warps.DUNGEONS, 270, 80, Warps.HUB),
            Island(Warps.RIFT, 340, 66, null),
            Island(Warps.JERRY, 340, 102, null),
        )
    }
}

/** All buttons as lines in four groups, beside each other where the window is wide enough. */
class SkyList(screen: GeodeMenu, found: Map<String, Int>) : SkyMenu(screen, found) {
    override fun StyledComponents.content() = listed()
}

/** Every slot where Hypixel has it, but for the way back and the pages, and yours below. */
class SkyChest(screen: GeodeMenu, found: Map<String, Int>) : SkyMenu(screen, found) {
    override val away = (0 until screen.size).filter { NAVIGATION.matches(screen.stack(it).plainName) }

    override fun StyledComponents.content(): Box {
        val (theirs, yours) = screen.menu.slots.indices
            .partition { it < screen.size }
        return groups(headline(screen.name), field(theirs), field(yours.dropLast(WIDE)), field(yours.takeLast(WIDE)))
    }

    private fun StyledComponents.field(all: List<Int>) = slots(
        all.map {
            if (it in away ||
                screen.isHidden(it)
            ) {
                gap()
            } else {
                slot(it) { canvas -> screen.drawSlot(canvas, it) }
            }
        },
        WIDE,
    )

    private companion object {
        const val WIDE = 9
        val NAVIGATION by HypixelValues.pattern("menus.navigation")
    }
}
