package dev.omega24.geode.module.menu

import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.plainName
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.LineText
import dev.omega24.geode.ui.components.PageButton
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.details
import dev.omega24.geode.ui.components.line
import dev.omega24.geode.ui.components.oneOf
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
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

    /** At its last level it is done all the same. */
    fun past(skill: PastSkill, how: String) =
        Entry(skill.title(how), details, if (state == MenuItemState.DONE) share else skill.share, state, rewards)

    companion object {
        private val COMMISSION by HypixelValues.pattern("menus.commission")
        private val PERCENT by HypixelValues.pattern("items.percent")

        fun of(name: String, lore: List<String>): Entry {
            val plain = lore.map { it.plain.trim() }
            val state = MenuItemState.of(name.plain, plain)
            val percent = plain.firstNotNullOfOrNull { PERCENT.find(it) }?.let { it.groupValues[1].toFloat() / 100 }
            val share = if (state == MenuItemState.CLAIM) 1f else percent
            // The name says nothing, and its first lines are the same on each one.
            val first = plain.indexOf("") + 1
            val bar = plain.indexOf("Progress").takeIf { it >= 0 } ?: lore.size
            if (first == 0 || first >= bar || !COMMISSION.matches(name.plain)) {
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
 * What waits for you comes first; the last row of the chest and what tells about the menu itself are at the left.
 * Nothing of the chest is left out.
 */
class Lines private constructor(
    screen: GeodeMenu,
    kind: String,
    private val rows: List<Line>,
    override val away: List<Int>,
) : PagePlan(screen) {
    private class Line(val slot: Int, val stack: ItemStack, style: Style, skill: PastSkill?) {
        val entry = Entry.of(stack).let { if (skill == null) it else it.past(skill, style.petLevel.value) }
        private val rewards = if (style.hasRewards() && entry.rewards.isNotEmpty()) {
            listOf("", REWARDS) + entry.rewards
        } else {
            emptyList()
        }
        private val tip = if (style.hasTips()) Tasks.tip(stack)?.let { listOf("", "§b$it") }.orEmpty() else emptyList()
        val text = entry.details + rewards + tip
        private val key = if (style.hasClaimKeys()) Tasks.number(stack)?.let { "§7$it  " }.orEmpty() else ""
        val words = LineText("$key§f${entry.title}", entry.note, share = entry.share)
    }

    private val hasIcons = rows.size == 1 || rows.distinctBy { it.stack.item }.size > 1
    private val hasDetails = screen.style.hasDetails(kind)
    private var shown = 0

    /** What waits for you stands at the top, so the next one comes to where you claimed the last. */
    override val aim = rows.firstOrNull { it.entry.state == MenuItemState.CLAIM }?.slot
    override val tip get() = if (hasDetails && pointed() >= 0) ItemStack.EMPTY else super.tip
    override val extra = listOf(
        PageButton(ItemStack(Items.WRITABLE_BOOK), SAYS, hasDetails, click = {
            screen.style.turnDetails(kind)
            screen.changed()
        }),
    )
    override val side: (StyledComponents.() -> Box)? = if (hasDetails) ({ details() }) else null

    private fun pointed() = rows.indexOfFirst { it.slot == screen.hovered?.index }

    override fun StyledComponents.content(): Box {
        val waiting = rows.count { it.entry.state == MenuItemState.CLAIM }
        return groups(
            headline(screen.heading, if (waiting > 0) "§6$waiting to claim" else ""),
            grid(rows.map { line(it) }, if (rows.size > LONG) 2 else 1),
        )
    }

    private fun StyledComponents.line(line: Line) =
        line(line.stack.takeIf { hasIcons }, line.words, line.entry.state, Press(slot = line.slot))

    /** The one that you pointed at last stays, so you can go there and read. */
    private fun StyledComponents.details() = oneOf(rows.map { details(it.stack, it.entry.title, it.text) }) {
        pointed().takeIf { it >= 0 }?.let { shown = it }
        shown
    }

    companion object {
        private const val LONG = 9
        private const val TITLE_SLOT = 4
        private const val SKILLS = "Skills"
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
            SKILLS to PastSkill.MENU,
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
            val upper = slots.filter { it < screen.size - 9 }
            // The thing at the top in the middle tells about the menu itself.
            val above = upper.filter { it != TITLE_SLOT }.ifEmpty { upper }
            if (above.isEmpty() || above.size > 2 * LONG) return null
            val rows = above.map {
                val stack = screen.stack(it)
                val skill = if (kind == SKILLS) PastSkill.of(stack, screen.style.petLevel.value) else null
                Line(it, stack, screen.style, skill)
            }
            return Lines(
                screen,
                kind,
                rows.sortedByDescending { it.entry.state == MenuItemState.CLAIM },
                slots - above.toSet(),
            )
        }
    }
}
