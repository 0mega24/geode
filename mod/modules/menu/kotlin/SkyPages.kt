package dev.omega24.geode.module.menu

import dev.omega24.geode.core.Dates
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Dues
import dev.omega24.geode.game.Times
import dev.omega24.geode.game.Warps
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Parts
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.around
import dev.omega24.geode.hud.light
import dev.omega24.geode.hud.row
import dev.omega24.geode.hud.window
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.world.item.ItemStack
import kotlin.math.abs

/** Something that waits for you or comes next. */
class News(val title: String, val value: String, val command: String?)

/** You in the middle with your stats, what you can do at both sides, and above it what needs you now. */
class SkyYou(screen: GeodeMenu, found: Map<String, Int>) : SkyMenu(screen, found) {
    private val stats = Notes.stats(lore("Stats & Equipment"))
    private val news = news()
    private val top = NEWS + if (news.isEmpty()) 0 else NEWS_HEIGHT + 5
    private val low = top + TITLE + LINES * LINE + 3
    private val you =
        Place(STATS, Look.CARD, PAD + SIDE + 5, top, width - 2 * (PAD + SIDE + 5), TITLE + LINES * LINE - 2)
    private val lines = side(PAD, YOU + PROGRESS) + side(width - PAD - SIDE, ITEMS + TRAVEL)
    private val signs = MORE.mapIndexed { i, entry ->
        val room = (width - 2 * PAD + 4) / MORE.size
        Place(entry, Look.SIGN, PAD + i * room, low, room - 4, SIGN)
    }

    override val width get() = 392
    override val height get() = low + SIGN + PAD
    override val spots get() = lines + signs
    override val hole = ScreenRectangle(you.x + 4, you.y + 4, FIGURE - 8, you.height - 8)

    private fun side(x: Int, entries: List<Button>) = entries.mapIndexed { i, entry ->
        Place(entry, Look.LINE, x, top + TITLE + i * LINE, SIDE, LINE - 2)
    }

    override fun place(move: (Int, Int, Int) -> Unit) {
        super.place(move)
        found[STATS.slot]?.let {
            tiles += you.tile
            move(it, you.x, you.y)
        }
    }

    /** What is ready comes first, then what you miss, then what is next. */
    private fun news(): List<News> {
        val now = Dates.now()
        val dues = Dues.all.groupBy { it.kind }.values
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
        return all.distinctBy { it.title }.take(NEWS_ROW)
    }

    override fun Canvas.draw() {
        head()
        val room = (width - 2 * PAD + 4) / NEWS_ROW
        news.forEachIndexed { i, one ->
            val x = PAD + i * room
            val isOver = one.command != null && screen.over(screen.left + x, screen.top + NEWS, room - 4, NEWS_HEIGHT)
            at(x.toFloat(), NEWS.toFloat()) {
                row(room - 4, NEWS_HEIGHT, isOver)
                small(one.title, 4, 3, room - 12)
                fitted(Theme.paint(one.value), 4, 11, room - 12)
            }
            val command = one.command ?: return@forEachIndexed
            screen.spot(screen.left + x, screen.top + NEWS, room - 4, NEWS_HEIGHT) { Chats.send(command) }
        }
        text("Progress", PAD, top, Theme.title)
        text("Items and travel", width - PAD - SIDE, top, Theme.title)
        buttons()
        you()
    }

    private fun Canvas.you() {
        graphics.around(hole) {
            at(you.x.toFloat(), you.y.toFloat()) { row(you.width, you.height, screen.isOver(you.tile)) }
        }
        window(hole)
        val x = you.x + FIGURE
        text("Stats", x, you.y + 5, Theme.title)
        val space = (you.height - 18) / maxOf(7, stats.size)
        stats.forEachIndexed { i, (name, value) ->
            val y = you.y + 18 + i * space
            small(name, x, y, you.width - FIGURE - 6)
            val text = Theme.paint("§f$value")
            val scale = Parts.small(guiScale)
            small(text, you.x + you.width - 5 - (font.width(text) * scale).toInt(), y, 60)
        }
        val player = Minecraft.getInstance().player ?: return
        // This one counts from the corner of the window, not of the card.
        InventoryScreen.extractEntityInInventoryFollowsMouse(
            graphics,
            screen.left + hole.left(),
            screen.top + hole.top(),
            screen.left + hole.right(),
            screen.top + hole.bottom(),
            44,
            0.0625f,
            screen.mouseX.toFloat(),
            screen.mouseY.toFloat(),
            player,
        )
    }

    private companion object {
        const val NEWS = 31
        const val NEWS_HEIGHT = 22
        const val NEWS_ROW = 4
        const val TITLE = 11
        const val SIDE = 112
        const val LINE = 18
        const val LINES = 6
        const val SIGN = 28
        const val FIGURE = 58
    }
}

/** The islands about where they lie around the hub, one press from each, and all other buttons below. */
class SkyMap(screen: GeodeMenu, found: Map<String, Int>) : SkyMenu(screen, found) {
    private class Island(val warp: Warps, val x: Int, val y: Int, val from: Warps?) {
        val stack by lazy { ItemStack(warp.icon()) }
        val picture = ItemPicture()
    }

    private val rest = listOf(STATS) + YOU + PROGRESS + ITEMS + TRAVEL + MORE
    private val perRow = (rest.size + ROWS - 1) / ROWS
    private val low = TOP + AREA + 4

    override val width get() = 392
    override val height get() = low + ROWS * (SIGN + 3) + PAD - 3
    override val spots = rest.mapIndexed { i, entry ->
        val room = (width - 2 * PAD + 3) / perRow
        Place(entry, Look.SIGN, PAD + i % perRow * room, low + i / perRow * (SIGN + 3), room - 3, SIGN)
    }

    override fun Canvas.draw() {
        head()
        for (island in ISLANDS) {
            val from = ISLANDS.firstOrNull { it.warp == island.from } ?: continue
            line(from.x, from.y, island.x, island.y)
        }
        ISLANDS.forEach { draw(it) }
        buttons()
    }

    /** Dots from one island to the next. */
    private fun Canvas.line(fromX: Int, fromY: Int, toX: Int, toY: Int) {
        val steps = maxOf(abs(toX - fromX), abs(toY - fromY)) / 4
        for (i in 1 until steps) {
            val x = fromX + (toX - fromX) * i / steps
            val y = fromY + (toY - fromY) * i / steps
            // Not through a picture or a name.
            if (ISLANDS.any { abs(x - it.x) <= WIDTH / 2 && abs(y - it.y) <= HEIGHT / 2 }) continue
            fill(PAD + x, TOP + y, 1, 1, Theme.quiet)
        }
    }

    private fun Canvas.draw(island: Island) {
        val x = PAD + island.x - WIDTH / 2
        val y = TOP + island.y - HEIGHT / 2
        val isOver = screen.over(screen.left + x, screen.top + y, WIDTH, HEIGHT)
        val isHere = Boards.place.island == island.warp.title
        at(x.toFloat(), y.toFloat()) {
            // Without a card, so the lines and the islands are one picture.
            if (isOver) light(WIDTH / 2 - 8, 1)
            island.picture.draw(graphics, island.stack, WIDTH / 2 - 8, 1)
            val color = if (isHere) {
                Theme.accent
            } else if (isOver) {
                Theme.text
            } else {
                Theme.quiet
            }
            small(island.warp.title, 0, 19, WIDTH, color, true)
        }
        screen.spot(screen.left + x, screen.top + y, WIDTH, HEIGHT) { Chats.send("/warp ${island.warp.word}") }
    }

    private companion object {
        const val TOP = 30
        const val AREA = 128
        const val ROWS = 3
        const val WIDTH = 66
        const val HEIGHT = 27
        const val SIGN = 28

        // After where the islands lie in the world of the game: the mines north, the park west, the farms north-east.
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
