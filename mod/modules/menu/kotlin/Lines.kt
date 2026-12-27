package dev.omega24.geode.module.menu

import dev.omega24.geode.game.State
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Row
import dev.omega24.geode.hud.Rows
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.util.ARGB
import net.minecraft.world.item.ItemStack
import kotlin.math.ceil
import kotlin.math.roundToInt

/** One thing of a menu in words. The texts have `§` colours. */
class Entry(val title: String, val details: List<String>, val share: Float?, val state: State?) {
    val note get() = when {
        state == State.CLAIM -> "§6claim"
        state == State.DONE -> "§adone"
        share != null -> "§f${(share * 100).roundToInt()}%"
        state == State.CHOSEN -> "§bchosen"
        state == State.LOCKED -> "§8locked"
        else -> ""
    }

    companion object {
        private val CODES = Regex("§.")
        private val COMMISSION = Regex("""^Commission #\d+(?: NEW)?$""")
        private val PERCENT = Regex("""^(?:.*Progress.*: )?([\d.]+)%$""")

        fun of(name: String, lore: List<String>): Entry {
            val plain = lore.map { it.replace(CODES, "").trim() }
            val state = State.of(name.replace(CODES, ""), plain)
            val percent = plain.firstNotNullOfOrNull { PERCENT.find(it) }?.let { it.groupValues[1].toFloat() / 100 }
            val share = if (state == State.CLAIM) 1f else percent
            // The name says nothing, and its first lines are the same on each one.
            val first = plain.indexOf("") + 1
            val bar = plain.indexOf("Progress").takeIf { it >= 0 } ?: lore.size
            if (first == 0 || first >= bar || !COMMISSION.matches(name.replace(CODES, ""))) {
                return Entry(name, lore, share, state)
            }
            return Entry(lore[first], lore.subList(first + 1, bar).dropLastWhile(String::isBlank), share, state)
        }

        fun of(stack: ItemStack) =
            of(
                stack.hoverName.coded,
                stack
                    .get(DataComponents.LORE)
                    ?.lines()
                    ?.map { it.coded }
                    .orEmpty(),
            )
    }
}

/**
 * A menu in which you read and click: a list, and beside it the whole text of the thing under the mouse. All of a row
 * takes the click. What waits for you comes first; the last row of the chest becomes the buttons at the bottom.
 */
class Lines private constructor(
    screen: GeodeMenu,
    private val rows: List<Line>,
    private val buttons: List<Line>,
) : Plan(screen) {
    private class Line(val slot: Int, val stack: ItemStack) {
        val entry = Entry.of(stack)
        val picture = ItemPicture()
        val text = entry.details.map(Theme::paint)
        lateinit var tile: Tile
        var row: Rows? = null

        fun wish() = text.maxOfOrNull(Minecraft.getInstance().font::width) ?: 0
    }

    private val font = Minecraft.getInstance().font
    private val small =
        Minecraft
            .getInstance()
            .window.guiScale
            .let { (it * SMALL).roundToInt().coerceAtLeast(1) / it.toFloat() }
    private val head = screen
        .stack(TITLE_SLOT)
        .takeIf { stack -> !stack.isEmpty && !GeodeMenu.isFiller(stack) && rows.none { it.slot == TITLE_SLOT } }
        ?.let { Line(TITLE_SLOT, it) }
    private val all = rows + buttons + listOfNotNull(head)
    private val hasIcons = rows.size == 1 || rows.distinctBy { it.stack.item }.size > 1
    private val columns = if (rows.size > LONG) 2 else 1
    private val perColumn = (rows.size + columns - 1) / columns
    private val pitch = if (rows.any { it.entry.share != null }) HIGH else LOW
    private val rowWidth = if (columns == 2) NARROW else WIDE
    private val listWidth = columns * (rowWidth + GAP) - GAP
    private val textWidth = ceil(all.maxOf { it.wish() } * small).toInt().coerceIn(LEAST, MOST)
    private val textX = PAD + listWidth + 2 * PAD
    private val bodyHeight =
        maxOf(perColumn * pitch - GAP, HEAD + ceil(all.maxOf { it.text.size } * LINE * small).toInt())
            .coerceAtMost(screen.height - EDGE)
    private var shown = head ?: rows.first()

    override val isWhole get() = true
    override val width = textX + textWidth + PAD
    override val height = TOP + bodyHeight + PAD + if (buttons.isEmpty()) 0 else BUTTON + PAD - 2

    override fun place(move: (Int, Int, Int) -> Unit) {
        rows.forEachIndexed { i, line ->
            val x = PAD + i / perColumn * (rowWidth + GAP)
            line.put(Tile(x + 3, 0, x, TOP + i % perColumn * pitch, rowWidth, pitch - GAP), move)
            val icon = if (hasIcons) ICON else 5
            // Two columns have no room for a number; the bar says it too.
            val note = if (columns == 2 && line.entry.state != State.CLAIM) "" else line.entry.note
            line.row = Rows(listOf(Row(line.entry.title, note)), rowWidth - icon - 5)
        }
        // Many buttons share the width of the menu; a long name is cut then.
        val wishes = buttons.map { font.width(label(it)) + ICON + 6 }
        val room = width - 2 * PAD - GAP * (buttons.size - 1)
        val part = minOf(1f, room / wishes.sum().coerceAtLeast(1).toFloat())
        var x = PAD
        buttons.forEachIndexed { i, line ->
            val wide = (wishes[i] * part).toInt()
            line.put(Tile(x + 2, 0, x, height - PAD - BUTTON, wide, BUTTON), move)
            line.row = Rows(listOf(Row("§7${label(line)}")), wide - ICON - 3)
            x += wide + GAP
        }
    }

    /** The place of the picture only tells the menu which row a slot belongs to. */
    private fun Line.put(at: Tile, move: (Int, Int, Int) -> Unit) {
        tile = Tile(at.x, at.y, at.x, at.y, at.width, at.height)
        tiles += tile
        move(slot, at.x, at.y)
    }

    /** `▶ Dwarven Mines` in the text of a filter is what it stands on. */
    private fun label(line: Line) = line.text
        .map { it.string.trim() }
        .firstOrNull { it.startsWith("▶") }
        ?.drop(1)
        ?.trim()
        ?: line.stack.plainName

    override fun Canvas.draw() {
        tile(width, height, Theme.panel)
        text(screen.name, PAD, PAD)
        val waiting = rows.count { it.entry.state == State.CLAIM }
        if (waiting > 0) textRight(Theme.paint("§6$waiting to claim"), PAD + listWidth, PAD)
        all.firstOrNull { it !== head && screen.isOver(it.tile) }?.let { shown = it }
        for (line in rows) row(line)
        for (line in buttons) button(line)
        fill(textX - PAD, TOP, 1, bodyHeight, Theme.cardEdge)
        details(shown)
    }

    private fun Canvas.row(line: Line) = at(line.tile.x.toFloat(), line.tile.y.toFloat()) {
        val (width, height) = line.tile.width to line.tile.height
        val isWaiting = line.entry.state == State.CLAIM
        val isOver = screen.isOver(line.tile)
        val fill = when {
            isWaiting -> ARGB.color(if (isOver) 0x60 else 0x30, Theme.coins)
            isOver -> Theme.cardEdge
            else -> Theme.slot
        }
        tile(
            width,
            height,
            fill,
            if (isOver) {
                Theme.selectedTop
            } else if (isWaiting) {
                Theme.coins
            } else {
                Theme.cardEdge
            },
            cut = 1,
        )
        val share = line.entry.share
        if (hasIcons) line.picture.draw(graphics, line.stack, 3, (height - 16) / 2)
        val x = if (hasIcons) ICON else 5
        line.row?.draw(this, x, if (share == null) (height - 8) / 2 else 5)
        if (share == null) return@at
        meter(x, height - 6, width - x - 5, minOf(share, 1f), if (share >= 1) Theme.coins else Theme.aqua)
    }

    private fun Canvas.button(line: Line) = at(line.tile.x.toFloat(), line.tile.y.toFloat()) {
        val isOver = screen.isOver(line.tile)
        val edge = if (isOver) Theme.selectedTop else Theme.cardEdge
        tile(line.tile.width, line.tile.height, if (isOver) Theme.cardEdge else Theme.slot, edge, cut = 1)
        line.picture.draw(graphics, line.stack, 2, 0)
        line.row?.draw(this, ICON, 4)
    }

    private fun Canvas.details(line: Line) {
        text(Theme.paint(line.entry.title), textX, TOP + 1)
        at(textX.toFloat(), (TOP + HEAD).toFloat(), small) {
            val room = ((bodyHeight - HEAD) / small / LINE).toInt()
            line.text.take(room).forEachIndexed { i, text -> text(text, 0, i * LINE) }
        }
    }

    companion object {
        private const val PAD = 7
        private const val GAP = 2
        private const val TOP = 20
        private const val HEAD = 13
        private const val LINE = 10
        private const val HIGH = 26
        private const val LOW = 21
        private const val WIDE = 172
        private const val NARROW = 122
        private const val BUTTON = 16
        private const val ICON = 22
        private const val LEAST = 100
        private const val MOST = 190
        private const val EDGE = 80
        private const val SMALL = 0.8f
        private const val LONG = 9
        private const val TITLE_SLOT = 4

        private val TITLES = Regex(
            """^(?:Commissions|Commission Milestones|Slayer|Quest Log|Quests & Chapters|Chapters|Claim Reward""" +
                """|Collections|.+ Collections?|Your Skills|Dungeoneering|Crystal Nucleus Guide|Gifts - .+|.+ Rewards)$""",
        )

        /** Null for menus that we do not know, or that have too much for a list. */
        fun of(screen: GeodeMenu): Lines? {
            if (!TITLES.matches(screen.name)) return null
            val slots = (0 until screen.size).filter { slot ->
                val stack = screen.stack(slot)
                !stack.isEmpty && !GeodeMenu.isFiller(stack) && stack.plainName != "Close"
            }
            val (above, below) = slots.map { Line(it, screen.stack(it)) }.partition { it.slot < screen.size - 9 }
            // The thing at the top in the middle tells about the menu itself.
            val rows = above.filter { it.slot != TITLE_SLOT }.ifEmpty { above }
            if (rows.isEmpty() || rows.size > 2 * LONG) return null
            return Lines(screen, rows.sortedByDescending { it.entry.state == State.CLAIM }, below)
        }
    }
}
