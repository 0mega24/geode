package dev.omega24.geode.module.menu

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.CardRows
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.MenuTheme
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.back
import dev.omega24.geode.hud.row
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import kotlin.math.ceil
import kotlin.math.roundToInt

/** One thing of a menu in words. The texts have `§` colours. */
class Entry(
    val title: String,
    val details: List<String>,
    val share: Float?,
    val state: MenuItemState?,
    val rewards: List<String> = emptyList(),
) {
    val note get() = when {
        state == MenuItemState.CLAIM -> "§6claim"
        state == MenuItemState.DONE -> "§adone"
        state == MenuItemState.NEW && (share ?: 0f) == 0f -> "§b§lNEW"
        share != null -> "§f${(share * 100).roundToInt()}%"
        state == MenuItemState.CHOSEN -> "§bchosen"
        state == MenuItemState.LOCKED -> "§8locked"
        else -> ""
    }

    companion object {
        private val CODES = Regex("§.")
        private val COMMISSION by HypixelValues.pattern("menus.commission")
        private val PERCENT by HypixelValues.pattern("items.percent")

        fun of(name: String, lore: List<String>): Entry {
            val plain = lore.map { it.replace(CODES, "").trim() }
            val state = MenuItemState.of(name.replace(CODES, ""), plain)
            val percent = plain.firstNotNullOfOrNull { PERCENT.find(it) }?.let { it.groupValues[1].toFloat() / 100 }
            val share = if (state == MenuItemState.CLAIM) 1f else percent
            // The name says nothing, and its first lines are the same on each one.
            val first = plain.indexOf("") + 1
            val bar = plain.indexOf("Progress").takeIf { it >= 0 } ?: lore.size
            if (first == 0 || first >= bar || !COMMISSION.matches(name.replace(CODES, ""))) {
                return Entry(name, lore, share, state)
            }
            val from = plain.indexOf("Rewards").takeIf { it in first + 1 until bar } ?: bar
            val rewards = lore.subList(from, bar).drop(1).takeWhile { it.isNotBlank() }
            val rest = lore.subList(first + 1, from) + lore.subList(from, bar).drop(1 + rewards.size)
            return Entry(lore[first], rest.dropLastWhile(String::isBlank), share, state, rewards)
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
 * A menu in which you read and click: a list, and if you want the whole text of the thing under the mouse beside it.
 * All of a row takes the click. What waits for you comes first; the last row of the chest are the buttons at the left.
 * Nothing of the chest is left out.
 */
class Lines private constructor(
    screen: GeodeMenu,
    private val kind: String,
    private val rows: List<Line>,
    override val buttons: List<Int>,
) : Plan(screen) {
    private class Line(val slot: Int, val stack: ItemStack, hasRewards: Boolean, hasTips: Boolean) {
        val entry = Entry.of(stack)
        val picture = ItemPicture()
        private val rewards = if (hasRewards &&
            entry.rewards.isNotEmpty()
        ) {
            listOf("", REWARDS) + entry.rewards
        } else {
            null
        }
        private val tip = if (hasTips) Tasks.tip(stack)?.let { listOf("", "§b$it") } else null
        val text = (entry.details + rewards.orEmpty() + tip.orEmpty()).map(Theme::paint)
        lateinit var tile: Tile
        var row: CardRows? = null

        fun wish() = text.maxOfOrNull(Minecraft.getInstance().font::width) ?: 0
    }

    private val font = Minecraft.getInstance().font
    private val small = MenuTheme.small(Minecraft.getInstance().window.guiScale)
    private val head = screen
        .stack(TITLE_SLOT)
        .takeIf { stack -> !stack.isEmpty && !GeodeMenu.isFiller(stack) && rows.none { it.slot == TITLE_SLOT } }
        ?.let { Line(TITLE_SLOT, it, false, false) }
    private val all = rows + listOfNotNull(head)
    private val hasIcons = rows.size == 1 || rows.distinctBy { it.stack.item }.size > 1
    private val columns = if (rows.size > LONG) 2 else 1
    private val perColumn = (rows.size + columns - 1) / columns
    private val keys = if (screen.style.hasClaimKeys()) rows.associateWith { Tasks.number(it.stack) } else emptyMap()

    /** The number of the key takes no room from the name. */
    private val keyWidth = if (keys.values.any { it != null }) KEY else 0
    private val rowWidth = (if (columns == 2) NARROW else WIDE) + keyWidth
    private val listWidth = columns * (rowWidth + GAP) - GAP
    private val hasDetails = screen.style.hasDetails(kind)
    private val textWidth = ceil(all.maxOf { it.wish() } * small).toInt().coerceIn(LEAST, MOST)
    private val textX = PAD + listWidth + 2 * PAD
    private val listHeight = perColumn * PITCH - GAP
    private val bodyHeight = if (hasDetails) {
        maxOf(listHeight, HEAD + ceil(all.maxOf { it.text.size } * LINE * small).toInt())
            .coerceAtMost(screen.height - EDGE)
    } else {
        listHeight
    }
    private var shown = head ?: rows.first()

    override val isWhole get() = true

    /** What waits for you stands at the top, so the next one comes to where you claimed the last. */
    override val aim = rows.firstOrNull { it.entry.state == MenuItemState.CLAIM }?.slot
    override val tip get() = if (hasDetails) ItemStack.EMPTY else null
    override val width = if (hasDetails) textX + textWidth + PAD else listWidth + 2 * PAD
    override val height = TOP + bodyHeight + PAD

    override fun place(move: (Int, Int, Int) -> Unit) {
        rows.forEachIndexed { i, line ->
            val x = PAD + i / perColumn * (rowWidth + GAP)
            line.put(Tile(x + 3, 0, x, TOP + i % perColumn * PITCH, rowWidth, PITCH - GAP), move)
            val icon = if (hasIcons) ICON else 5
            // Two columns have no room for a number; the bar says it too.
            val note = if (columns == 2 && line.entry.state != MenuItemState.CLAIM) "" else line.entry.note
            line.row = CardRows(listOf(CardRow(line.entry.title, note)), rowWidth - keyWidth - icon - 5)
        }
        // It tells about the menu, so the title stands for it.
        head?.put(Tile(PAD, 0, PAD - 3, 3, font.width(screen.name) + 6, 14), move)
    }

    /** The place of the picture only tells the menu which row a slot belongs to. */
    private fun Line.put(at: Tile, move: (Int, Int, Int) -> Unit) {
        tile = Tile(at.x, at.y, at.x, at.y, at.width, at.height)
        tiles += tile
        move(slot, at.x, at.y)
    }

    override fun Canvas.draw() {
        back(width, height)
        head?.tile?.takeIf(screen::isOver)?.let { spot(it.x, it.y, it.width, it.height, Theme.cardEdge) }
        text(screen.name, PAD, PAD)
        val waiting = rows.count { it.entry.state == MenuItemState.CLAIM }
        val end = if (hasDetails) PAD + listWidth else width - PAD - SWITCH - 5
        if (waiting > 0) textRight(Theme.paint("§6$waiting to claim"), end, PAD)
        switch()
        for (line in rows) row(line)
        if (!hasDetails) return
        all.firstOrNull { screen.isOver(it.tile) }?.let { shown = it }
        fill(textX - PAD, TOP, 1, bodyHeight, Theme.cardEdge)
        details(shown)
    }

    /** A small window with a part at its side, which is what it turns on and off for this kind of menu. */
    private fun Canvas.switch() {
        val (x, y) = width - PAD - SWITCH to PAD - 1
        val isOver = screen.over(screen.left + x - 2, screen.top + y - 2, SWITCH + 4, SWITCH + 2)
        val color = if (isOver) Theme.selectedTop else Theme.quiet
        fill(x, y, SWITCH, 1, color)
        fill(x, y + 8, SWITCH, 1, color)
        fill(x, y + 1, 1, 7, color)
        fill(x + SWITCH - 1, y + 1, 1, 7, color)
        fill(x + 7, y + 1, if (hasDetails) SWITCH - 8 else 1, 7, color)
        if (isOver) graphics.setTooltipForNextFrame(font, Component.literal(SAYS), screen.mouseX, screen.mouseY)
        screen.spot(screen.left + x - 2, screen.top + y - 2, SWITCH + 4, SWITCH + 2) {
            screen.style.turnDetails(kind)
            screen.changed()
        }
    }

    private fun Canvas.row(line: Line) = at(line.tile.x.toFloat(), line.tile.y.toFloat()) {
        val (width, height) = line.tile.width to line.tile.height
        row(width, height, screen.isOver(line.tile), line.entry.state)
        val share = line.entry.share
        if (hasIcons) line.picture.draw(graphics, line.stack, 3, (height - 16) / 2)
        val x = keyWidth + if (hasIcons) ICON else 5
        keys[line]?.let { text("$it", x - KEY, if (share == null) (height - 8) / 2 else 5, Theme.quiet) }
        line.row?.draw(this, x, if (share == null) (height - 8) / 2 else 5)
        if (share == null) return@at
        meter(x, height - 6, width - x - 5, minOf(share, 1f), if (share >= 1) Theme.coins else Theme.aqua)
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
        private const val PITCH = 26
        private const val WIDE = 172
        private const val NARROW = 122
        private const val ICON = 22
        private const val KEY = 10
        private const val LEAST = 100
        private const val MOST = 190
        private const val EDGE = 80
        private const val LONG = 9
        private const val TITLE_SLOT = 4
        private const val SWITCH = 11
        private const val REWARDS = "§9Rewards"
        private const val SAYS = "The whole text at the side"

        /** Menus of one kind share what you chose for them. */
        private val KINDS = listOf(
            "Commissions" to "Commissions",
            "Commission Milestones" to "Commission Milestones",
            "Slayer" to "Slayer",
            "Quests" to "Quest Log|Quests & Chapters|Chapters",
            "Claim Reward" to "Claim Reward",
            "Collections" to "Collections|.+ Collections?|.+ Rewards",
            "Skills" to "Your Skills",
            "Dungeoneering" to "Dungeoneering",
            "Crystal Nucleus" to "Crystal Nucleus Guide",
            "Gifts" to "Gifts - .+",
        ).map { (kind, titles) -> kind to Regex(titles) }

        val NAMES = KINDS.map { (kind) -> kind }

        /** Null for menus that we do not know, or that have too much for a list. */
        fun of(screen: GeodeMenu): Lines? {
            val kind = KINDS.firstOrNull { (_, titles) -> titles.matches(screen.name) }?.first ?: return null
            val slots = (0 until screen.size).filter { slot ->
                val stack = screen.stack(slot)
                !stack.isEmpty && !GeodeMenu.isFiller(stack) && stack.plainName != "Close"
            }
            val (upper, buttons) = slots.partition { it < screen.size - 9 }
            val above = upper.map { Line(it, screen.stack(it), screen.style.hasRewards(), screen.style.hasTips()) }
            // The thing at the top in the middle tells about the menu itself.
            val rows = above.filter { it.slot != TITLE_SLOT }.ifEmpty { above }
            if (rows.isEmpty() || rows.size > 2 * LONG) return null
            return Lines(screen, kind, rows.sortedByDescending { it.entry.state == MenuItemState.CLAIM }, buttons)
        }
    }
}
