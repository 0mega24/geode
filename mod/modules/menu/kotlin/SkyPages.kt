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
import dev.omega24.geode.ui.components.even
import dev.omega24.geode.ui.components.plate
import dev.omega24.geode.ui.components.slot
import dev.omega24.geode.ui.components.spread
import dev.omega24.geode.ui.components.window
import net.minecraft.world.item.ItemStack

/** Something that waits for you or comes next. */
class News(val title: String, val value: String, val command: String?)

/** You in the middle with your stats, what you can do at both sides, and above it what needs you now. */
class SkyYou(screen: GeodeMenu, found: Map<String, Int>) : SkyMenu(screen, found) {
    private val stats = Notes.stats(lore("Stats & Equipment"))
    private val news = news()
    private val player = Window { graphics, at, mouseX, mouseY ->
        screen.style.preview.draw(graphics, at, (at.height() * TALL).toInt(), mouseX, mouseY)
    }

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
        val inside = pictured(window(WIDE * TALL, lines, player), spread(lines) { isSmall -> stats(isSmall) })
        return list("Stats", listOf(plate(inside, press = Press(slot = found[STATS.slot]))))
    }

    /** The longest name has room beside the longest value, also when they are of two lines. */
    private fun StyledComponents.stats(isSmall: Boolean): List<Box> {
        val names = even(0, stats.map { (name, _) -> row("§7$name", isSmall) })
        return names.zip(stats) { name, (_, value) -> ends(name, row(value, isSmall)) }
    }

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

        /** In blocks, as in the inventory of the game: you with both arms and what you hold. */
        const val WIDE = 1.65f

        /** How large you are in a window of this height. */
        const val TALL = 0.4f
    }
}

/** The islands about where they lie around the hub, one press from each, and all other buttons below. */
class SkyMap(screen: GeodeMenu, found: Map<String, Int>) : SkyMenu(screen, found) {
    private class Island(val warp: Warps, val x: Int, val y: Int, val from: Warps?)

    override fun StyledComponents.content(): Box {
        val spots = LinkedHashMap<Warps, Spot>()
        for (it in ISLANDS) spots[it.warp] = spot(it, spots[it.from])
        val rest = listOf(STATS) + YOU + PROGRESS + ITEMS + TRAVEL + MORE
        val chart = chart(WIDTH, spots.values.toList())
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

        /** After where the islands lie in the world of the game: the mines north, the park west, the farms north-east. */
        val ISLANDS = listOf(
            Island(Warps.HUB, 190, 81, null),
            Island(Warps.HOME, 156, 114, Warps.HUB),
            Island(Warps.GARDEN, 226, 114, Warps.HUB),
            Island(Warps.DEEP, 190, 48, Warps.HUB),
            Island(Warps.MINES, 190, 15, Warps.DEEP),
            Island(Warps.CRYSTALS, 260, 15, Warps.MINES),
            Island(Warps.SPIDER, 118, 44, Warps.HUB),
            Island(Warps.NETHER, 104, 15, Warps.SPIDER),
            Island(Warps.END, 38, 31, Warps.SPIDER),
            Island(Warps.PARK, 104, 81, Warps.HUB),
            Island(Warps.BAYOU, 38, 97, Warps.PARK),
            Island(Warps.BARN, 262, 48, Warps.HUB),
            Island(Warps.DESERT, 338, 31, Warps.BARN),
            Island(Warps.DUNGEONS, 270, 81, Warps.HUB),
            Island(Warps.RIFT, 340, 67, null),
            Island(Warps.JERRY, 340, 103, null),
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
        val theirs = (0 until screen.size).toList()
        return groups(headline(screen.name), live(theirs) { it in away || screen.isHidden(it) }, yours())
    }

    private companion object {
        val NAVIGATION by HypixelValues.pattern("menus.navigation")
    }
}
