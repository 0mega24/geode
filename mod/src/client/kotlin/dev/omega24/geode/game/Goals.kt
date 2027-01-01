package dev.omega24.geode.game

import com.google.gson.JsonArray
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.plain
import dev.omega24.geode.core.readNumber
import dev.omega24.geode.data.Catalog
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.SkyItems
import net.minecraft.client.Minecraft

/** What you work for, for each profile. */
object Goals {
    val changed = Signal<Unit>()
    private val file = ProfileFile("goals.json")

    /** What you looked at last in the craft helper. */
    var looked: Goal? = null

    val all: List<Goal> get() = file.json
        .getAsJsonArray(LIST)
        ?.map { Goal.read(it.asJsonObject) }
        .orEmpty()

    /** The one that counts now. */
    val now: Goal? get() = all.firstOrNull { !it.isReached }

    internal fun start(scope: Scope) = with(scope) { StorageContents.changed.listen { changed.send(Unit) } }

    /** `80 Flawless Ruby`, `2x Enchanted Lapis`, `5m coins`, or any text. */
    fun read(text: String): Goal? {
        val line = text.trim().ifEmpty { return null }
        val (count, item) = AMOUNT.matchEntire(line)?.destructured ?: return Goal(line, 0)
        return Goal(item, readNumber(count)?.toLong() ?: return Goal(line, 0))
    }

    /** A goal for the same item takes the place of the old one. */
    fun add(goal: Goal) {
        val new = begun(goal)
        val old = all.indexOfFirst { it.isFor(new) }
        set(if (old < 0) all + new else all.toMutableList().apply { this[old] = new })
        see()
    }

    fun remove(goal: Goal) = set(all - goal)

    /** A number to begin with for [name]: the next round one above what you have, so it is not reached at once. */
    fun start(name: String, kind: GoalKind): Long {
        val goal = Goal(name, 1)
        val have = have(goal) ?: 0
        if (kind == GoalKind.ITEM && have == 0L) return 1
        val step = if (kind ==
            GoalKind.ITEM
        ) {
            id(goal)?.let(SkyItems::stack)?.maxStackSize?.toLong() ?: 1
        } else {
            kind.usual
        }
        return (have / step + 1) * step
    }

    fun find(name: String) = all.firstOrNull { it.item.equals(name, ignoreCase = true) }

    fun change(make: (List<Goal>) -> List<Goal>) = set(make(all))

    /** It takes the place of a goal for the same item, too. */
    fun first(goal: Goal) {
        val new = begun(goal)
        set(listOf(new) + all.filter { !it.isFor(new) })
        see()
    }

    private fun Goal.isFor(other: Goal) = item.equals(other.item, ignoreCase = true)

    /** Commissions count from now on, as nothing says how many you did before. */
    private fun begun(goal: Goal): Goal {
        val new = SkyItems.catalog?.let { named(goal, it) } ?: goal
        return if (new.kind == GoalKind.COMMISSIONS && new.got == null) new.copy(got = 0.0) else new
    }

    private fun set(goals: List<Goal>) {
        file.change { add(LIST, JsonArray().apply { goals.forEach { add(it.json()) } }) }
        changed.send(Unit)
    }

    /** The SkyBlock id; null while the item data is not there or has no such item. */
    fun id(goal: Goal) = SkyItems.catalog?.let { id(goal, it) }

    private fun id(goal: Goal, catalog: Catalog) =
        catalog.idOf(goal.item) ?: catalog.find(goal.item, 1).firstOrNull()?.id

    /** `synthetic heart` is the Synthetic Heart. A text that only has the name of an item in it stays as it is. */
    fun named(goal: Goal, catalog: Catalog): Goal {
        if (catalog.idOf(goal.item) != null) return goal
        goal.kind.names
            .firstOrNull { it.equals(goal.item, ignoreCase = true) }
            ?.let { return goal.copy(item = it) }
        val item = id(goal, catalog)?.let(catalog.items::get) ?: return goal
        val name = catalog.nameOf(item)
        val isIt = name.startsWith(goal.item, ignoreCase = true) &&
            (goal.kind != GoalKind.NOTE || name.length == goal.item.length)
        return if (isIt && catalog.idOf(name) == item.id) goal.copy(item = name) else goal
    }

    /** How many of it the [items] make: 160 Mithril are one Enchanted Mithril. Without the [catalog] only its name counts. */
    fun got(goal: Goal, items: Tally, catalog: Catalog?): Double {
        val wanted = catalog?.let { id(goal, it) }?.let(catalog::raw)
            ?: return items.names().filter { hasName(it, goal.item) }.sumOf(items::total)
        val raw = items.names().sumOf { name ->
            val own = catalog.idOf(name)?.let(catalog::raw)
            if (own?.id == wanted.id) items.total(name) * own.count else 0.0
        }
        return raw / wanted.count
    }

    private fun hasName(coded: String, name: String) = coded.plain.equals(name, true)

    /** How much of it you have, or got since the start of a goal that counts from there. Null while nothing says it. */
    fun have(goal: Goal): Long? = goal.got?.toLong() ?: when (goal.kind) {
        GoalKind.ITEM -> owned(goal)
        GoalKind.COINS -> coins().takeIf { it.isNotEmpty() }?.sumOf { it.second }
        GoalKind.POWDER -> seen(goal.item)
        GoalKind.COMMISSIONS, GoalKind.NOTE -> null
    }

    private fun coins() = listOf(PURSE, BANK).mapNotNull { name -> seen(name)?.let { name to it } }

    /** Where it is, with how much of it is there. */
    fun places(goal: Goal): List<Pair<String, Long>> = when (goal.kind) {
        GoalKind.ITEM -> id(goal)?.let(Owned::places).orEmpty().map { it.name to it.count }
        GoalKind.COINS -> coins()
        GoalKind.POWDER, GoalKind.COMMISSIONS, GoalKind.NOTE -> emptyList()
    }

    /** Without the item data that is what you carry with that name. */
    private fun owned(goal: Goal): Long {
        id(goal)?.let { return Owned.count(it) }
        val inventory = Minecraft.getInstance().player?.inventory ?: return 0
        return (0 until 36)
            .map(inventory::getItem)
            .filter { it.plainName.contains(goal.item, ignoreCase = true) }
            .sumOf { it.count.toLong() }
    }

    /** What this session brings of it in an hour; null while there is too little to say it. */
    fun perHour(goal: Goal): Double? = when (goal.kind) {
        GoalKind.ITEM -> Session.items.run { perHour(got(goal, this, SkyItems.catalog)) }
        GoalKind.COINS -> Session.coins.run { perHour(names().sumOf(::total)) }
        GoalKind.POWDER -> Session.points.run { perHour(names().filter { hasName(it, goal.item) }.sumOf(::total)) }
        GoalKind.COMMISSIONS, GoalKind.NOTE -> null
    }?.takeIf { it > 0 }

    /** What the sidebar and the tab list say now, or said when a goal needed it: only some islands show powder. */
    private fun seen(name: String) = said()[name] ?: file.part(SEEN)[name]?.asLong

    private fun said(): Map<String, Long> = buildMap {
        val tab = ScreenTextReader.tab
        ScreenTextReader.purse?.let(::readNumber)?.let { put(PURSE, it.toLong()) }
        tab
            .section("Profile")
            ?.lines
            ?.firstNotNullOfOrNull { bank(it.plain) }
            ?.let { put(BANK, it) }
        val lines = ScreenTextReader.sidebar.map { it.text } + tab.section("Powders")?.lines.orEmpty()
        putAll(lines.mapNotNull { powder(it.plain) })
    }

    /** Keeps what a goal needs of it, for an island that does not say it. */
    private fun see() {
        val kinds = all.map { it.kind }
        val old = file.part(SEEN)
        val news = said()
            .filterKeys { (if (it == PURSE || it == BANK) GoalKind.COINS else GoalKind.POWDER) in kinds }
            .filter { (name, count) -> old[name]?.asLong != count }
            .ifEmpty { return }
        file.change { add(SEEN, old.apply { news.forEach(::addProperty) }) }
        changed.send(Unit)
    }

    /** Of a co-op it is what all have, and then your own. */
    fun bank(line: String): Long? = BANK_LINE
        .find(line)
        ?.groupValues
        ?.drop(1)
        ?.mapNotNull(::readNumber)
        ?.sum()
        ?.toLong()

    private fun powder(line: String): Pair<String, Long>? {
        val (name, count) = POWDER_LINE.find(line)?.destructured ?: return null
        return "$name Powder" to (readNumber(count)?.toLong() ?: return null)
    }

    /**
     * Counts for all goals as long as [scope] lives. [reached] hears of each goal once, but not while you [write] its
     * number.
     */
    fun follow(scope: Scope, write: () -> Boolean, reached: (Goal) -> Unit) = with(scope) {
        val items = Tally()
        var done = 0
        var isDirty = true
        var next = 0L
        ScreenTextReader.sidebarRead.listen { see() }
        ScreenTextReader.tabRead.listen { see() }
        Session.changed.listen { isDirty = true }
        changed.listen { isDirty = true }
        SkyItems.changed.listen { isDirty = true }
        Session.gained.listen {
            if (it.kind == "item") items.add(it.name, it.amount, 0)
            isDirty = true
        }
        Commissions.completed.listen {
            done++
            isDirty = true
        }
        GameEvents.tick.listen {
            val now = Dates.now()
            if (!isDirty || now < next || write()) return@listen
            next = now + OFTEN
            count(items, done).forEach(reached)
            items.clear()
            done = 0
            isDirty = false
        }
    }

    /** Returns those that are reached now. */
    private fun count(items: Tally, done: Int): List<Goal> {
        val old = all
        val catalog = SkyItems.catalog
        val new = old.map { goal ->
            val named = if (catalog == null) goal else named(goal, catalog)
            counted(named, items, done, catalog).let { it.copy(isReached = it.isReached || isFull(it)) }
        }
        if (new != old) set(new)
        return new.filterIndexed { i, goal -> goal.isReached && !old[i].isReached }
    }

    /** With what came since the last time: [items], and how many commissions are [done]. */
    fun counted(goal: Goal, items: Tally, done: Int, catalog: Catalog?): Goal {
        val before = goal.got ?: return goal
        return goal.copy(got = before + if (goal.kind == GoalKind.ITEM) got(goal, items, catalog) else done.toDouble())
    }

    private fun isFull(goal: Goal) = goal.amount > 0 && (have(goal) ?: 0) >= goal.amount

    private const val OFTEN = 1_000L
    private const val LIST = "goals"
    private const val SEEN = "seen"
    private const val PURSE = "Purse"
    private const val BANK = "Bank"
    private val AMOUNT by HypixelValues.pattern("recipes.amount")
    private val BANK_LINE by HypixelValues.pattern("tab_list.bank")
    private val POWDER_LINE by HypixelValues.pattern("tab_list.powder")
}
