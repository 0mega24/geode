package dev.omega24.geode.module.goal

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.GoalKind
import dev.omega24.geode.game.GoalSource
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.short
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.LineText
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.button
import dev.omega24.geode.ui.components.field
import dev.omega24.geode.ui.components.gap
import dev.omega24.geode.ui.components.line
import dev.omega24.geode.ui.components.picture
import dev.omega24.geode.ui.components.wanted
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox

/** So many lines at most of what there is too much of. */
internal const val MOST = 12

/** The items with [part] in their name. */
internal fun items(part: String) = SkyItems.catalog?.run { find(part, MOST).map(::nameOf) }.orEmpty()

/** All that can be a goal, each with one. */
private val EXAMPLES by HypixelValues.rows("counts.examples", columns = 2) { (title, example) -> title to example }

/** A new goal in three steps: what kind, which one and how many. A kind with one name goes past the second. */
internal class GoalSteps(
    private val search: EditBox,
    private val amount: AmountField,
    private val details: GoalDetails,
    private val moved: () -> Unit,
    private val added: (Goal) -> Unit,
) {
    private class Family(val title: String, val example: String, val kind: GoalKind) {
        val hasOneName get() = kind.names.take(2).count() == 1
    }

    var isOpen = false
        private set

    /** There is something new to show, and the page goes to its top. */
    var isNew = false
    private var family: Family? = null

    /** What you can take in the second step. It is looked for once, so nothing moves away from the mouse. */
    private var found = emptyList<Goal>()

    /** The one of the third step. */
    var goal: Goal? = null
        private set

    /** Where you write in this step. */
    val box get() = if (goal != null) amount.box else search.takeIf { family != null }

    fun open() {
        close()
        go(true)
    }

    fun close() {
        isOpen = false
        family = null
        goal = null
    }

    private fun go(isOpen: Boolean) {
        this.isOpen = isOpen
        isNew = true
        moved()
    }

    private fun back() {
        val wasFirst = family == null
        if (goal == null || family?.hasOneName == true) family = null
        goal = null
        go(!wasFirst)
    }

    /** As a press on the first of the step that can be taken, or on its button. */
    fun next() {
        val goal = goal
        when {
            goal != null -> add(goal.copy(amount = amount.read(goal) ?: return))
            family != null -> found.firstOrNull { !isDone(it) }?.let(::take)
            else -> take(families().first())
        }
    }

    private fun take(new: Family) {
        family = new
        search.value = ""
        if (new.hasOneName) take(found.single()) else go(true)
    }

    private fun take(new: Goal) {
        if (new.kind == GoalKind.NOTE) return add(new)
        goal = new
        go(true)
        amount.show(new)
        amount.box.setHighlightPos(0)
    }

    private fun add(new: Goal) {
        Goals.add(new)
        added(new)
    }

    /** What you are nearest to stands first, but of the items that you look for the one that fits best. */
    fun find() {
        val kind = family?.kind ?: return
        val part = search.value.trim()
        isNew = true
        found = when {
            kind == GoalKind.NOTE -> listOf(part).filter(String::isNotEmpty).map { Goal(it, 0) }
            kind != GoalKind.ITEM -> nearest(kind.find(part), kind)
            part.isEmpty() -> nearest(gathered(), kind)
            else -> begin(named(part), kind)
        }
    }

    /** Without the item data it is what you write. */
    private fun named(part: String) = if (SkyItems.catalog == null) listOf(part) else items(part)

    /** What you got in this session, and what you carry more than one of. */
    private fun gathered(): List<String> {
        val catalog = SkyItems.catalog ?: return emptyList()
        val carried = Minecraft
            .getInstance()
            .player
            ?.inventory
            ?.nonEquipmentItems
            .orEmpty()
            .filter { it.count > 1 }
        val ids = Session.items.names().mapNotNull(catalog::idOf) + carried.map(SkyItems::id)
        return ids.distinct().mapNotNull { catalog.items[it]?.let(catalog::nameOf) }
    }

    private fun nearest(names: List<String>, kind: GoalKind) =
        begin(names, kind).sortedByDescending { if (isDone(it)) -1f else share(it, Goals.have(it)) }

    private fun begin(names: List<String>, kind: GoalKind) =
        names.map { begin(it, kind) }.filter { kind != GoalKind.ITEM || it.kind == kind }

    /** With the number of a goal that you have already, and what it has so far. */
    private fun begin(name: String, kind: GoalKind) = Goals.find(name)?.takeIf { !it.isReached && it.amount > 0 }
        ?: Goal(name, Goals.start(name, kind), got = 0.0.takeIf { kind.source == GoalSource.EVENTS })

    /** It has its last level. */
    private fun isDone(goal: Goal) = goal.kind.isLevel && (Goals.have(goal) ?: 0) >= Goals.most(goal.item)

    /** Without the item data no bestiary is known, and its example is read as a note: the last one with a kind has it. */
    private fun families() = EXAMPLES
        .mapNotNull { (title, example) -> Goals.read(example)?.let { Family(title, example, it.kind) } }
        .asReversed()
        .distinctBy { it.kind }
        .asReversed()

    fun StyledComponents.title(): Box {
        val family = family
        val title = row(family?.title ?: "Add goal")
        val canLeave = family != null || Goals.all.isNotEmpty()
        val head = headline(title, if (canLeave) button("Back", click = ::back).new() else gap())
        if (family == null || goal != null) return head
        val hint = if (family.kind == GoalKind.NOTE) "e.g. ${family.example}" else "Search"
        return groups(head, field(search, hint))
    }

    fun StyledComponents.all(): Box {
        goal?.let { return number(it) }
        val family = family ?: return list(
            families().map {
                line(Goals.read(it.example)?.let(::picture), LineText(it.title), press = Press { take(it) })
            },
        )
        if (family.kind == GoalKind.NOTE) return addButton()
        if (found.isEmpty()) return text(if (search.value.isBlank()) "§7Search for a name" else "§7Nothing found")
        return list(found.map { line(it) })
    }

    private fun StyledComponents.list(all: List<Box>) = rows(all.take(1).map { it.new() } + all.drop(1))

    private fun Box.new() = if (isNew) wanted() else this

    private fun StyledComponents.addButton() = button("Add goal", isMain = true, click = ::next)

    private fun StyledComponents.line(goal: Goal): Box {
        if (isDone(goal)) return line(picture(goal), LineText(goal.item, "§aComplete"), MenuItemState.DONE)
        val have = Goals.have(goal)
        val value = have?.let { "§f${short(it.toDouble())}§7/${short(goal.amount.toDouble())}" }.orEmpty()
        val share = have?.let { share(goal, it) }
        return line(picture(goal), LineText(goal.item, value, share = share), press = Press { take(goal) })
    }

    private fun StyledComponents.number(goal: Goal): Box {
        val most = Goals.most(goal.item)
        val limit = if (goal.kind.isLevel && most < Long.MAX_VALUE) "A level from 1 to $most" else "A number above 0"
        val now = amount.read(goal)
        return groups(
            pictured(picture(picture(goal)), text(goal.item)),
            with(amount) { all(goal) },
            addButton(),
            if (now == null) text("§e$limit") else with(details) { progress(goal.copy(amount = now)) },
        )
    }
}
