package dev.omega24.geode.game

import com.google.gson.JsonArray
import com.google.gson.JsonObject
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

    /** `80 Flawless Ruby`, `2x Enchanted Lapis`, `5m coins`, `wolf slayer 7`, `coal collection 100k`, or any text. */
    fun read(text: String): Goal? {
        val line = text.trim().ifEmpty { return null }
        return inReach(numberLast(line)?.takeIf { it.kind.source !in UNCOUNTED } ?: amount(line))
    }

    private fun amount(line: String): Goal {
        val (count, item) = AMOUNT.matchEntire(line)?.destructured ?: return Goal(line, 0)
        return Goal(item, readNumber(count)?.toLong() ?: return Goal(line, 0))
    }

    /** `wolf slayer 7`: a name with its number behind it, whether there is such a thing or not. */
    fun numberLast(text: String): Goal? {
        val (words, number) = BEHIND.matchEntire(text.trim())?.destructured ?: return null
        val name = if (GoalKind.of(words, 1) == GoalKind.ITEM) words.replace(LEVEL, "") else words
        return Goal(name, readNumber(number)?.toLong() ?: return null)
    }

    /** No slayer has 25 levels, so 25 wolf slayers are bosses. */
    private fun inReach(
        goal: Goal,
    ) = if (canReach(goal)) goal else goal.copy(item = Slayers.of(goal.item)?.boss ?: goal.item)

    fun canReach(goal: Goal) = !goal.kind.isLevel || goal.amount <= most(goal.item)

    /** The highest level of [name]; no end for one that has none that is known, or that goes on past it. */
    fun most(name: String) = Slayers.of(name)?.most
        ?: Progress.most(name)?.takeIf { TrueLevels.of(name) == null }
        ?: Long.MAX_VALUE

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
        if (kind.isLevel) return minOf(have(goal)?.plus(1) ?: HIGH, most(name))
        val have = have(goal) ?: 0
        if (kind == GoalKind.ITEM && have == 0L) return 1
        return above(have, step(goal, kind))
    }

    /** What [goal] wants with one level or one round number more, and at most what it can have. */
    fun more(goal: Goal) =
        above(goal.amount, step(goal)).takeIf { canReach(goal.copy(amount = it)) } ?: goal.amount

    /** The same with less, and at least 1. */
    fun less(goal: Goal) = step(goal).let { (goal.amount - 1) / it * it }.coerceAtLeast(1)

    private fun above(amount: Long, step: Long) = (amount / step + 1) * step

    /** From one round number to the next; of an item that is a stack. */
    private fun step(goal: Goal, kind: GoalKind = goal.kind) =
        if (kind == GoalKind.ITEM) id(goal)?.let(SkyItems::stack)?.maxStackSize?.toLong() ?: 1 else kind.usual

    fun find(name: String) = all.firstOrNull { it.item.equals(name, ignoreCase = true) }

    fun change(make: (List<Goal>) -> List<Goal>) = set(make(all))

    /** It takes the place of a goal for the same item, too. */
    fun first(goal: Goal) {
        val new = begun(goal)
        set(listOf(new) + all.filter { !it.isFor(new) })
        see()
    }

    private fun Goal.isFor(other: Goal) = item.equals(other.item, ignoreCase = true)

    private fun begun(goal: Goal): Goal {
        val catalog = SkyItems.catalog
        val name = goal.kind.named(goal.item) ?: goal.item
        val new = if (catalog == null) goal.copy(item = name) else named(goal, catalog)
        return if (new.kind.source == GoalSource.EVENTS && new.got == null) new.copy(got = 0.0) else new
    }

    /** Before somebody reads the file: what was gained last is not in it yet. */
    fun save() {
        file.save()
        SeenCounts.save()
    }

    private fun set(goals: List<Goal>, write: (JsonObject.() -> Unit) -> Unit = file::change) {
        write { add(LIST, JsonArray().apply { goals.forEach { add(it.json()) } }) }
        changed.send(Unit)
    }

    /** The SkyBlock id; null while the item data is not there or has no such item. */
    fun id(goal: Goal) = SkyItems.catalog?.written?.closest(goal.item)

    /** `synthetic heart` is the Synthetic Heart. A text that only has the name of an item in it stays as it is. */
    fun named(goal: Goal, catalog: Catalog): Goal {
        if (catalog.idOf(goal.item) != null) return goal
        goal.kind.named(goal.item)?.let { return goal.copy(item = it) }
        val id = if (goal.kind == GoalKind.NOTE) catalog.written.idOf(goal.item) else catalog.written.closest(goal.item)
        val item = id?.let(catalog.items::get) ?: return goal
        val name = catalog.nameOf(item)
        val isIt = name.startsWith(goal.item, ignoreCase = true)
        return if (isIt && catalog.idOf(name) == item.id) goal.copy(item = name) else goal
    }

    /** How many of it the [items] make: 160 Mithril are one Enchanted Mithril. Without the [catalog] only its name counts. */
    fun got(goal: Goal, items: Tally, catalog: Catalog?): Double {
        val wanted = catalog?.written?.closest(goal.item)?.let(catalog::raw)
            ?: return items.names().filter { hasName(it, goal.item) }.sumOf(items::total)
        val raw = items.names().sumOf { name ->
            val own = catalog.idOf(name)?.let(catalog::raw)
            if (own?.id == wanted.id) items.total(name) * own.count else 0.0
        }
        return raw / wanted.count
    }

    private fun hasName(coded: String, name: String) = coded.plain.equals(name, true)

    /** How much of it you have, or got since the start of a goal that counts from there. Null while nothing says it. */
    fun have(goal: Goal): Long? = goal.got?.toLong() ?: when (goal.kind.source) {
        GoalSource.ITEMS -> owned(goal)
        GoalSource.COINS -> coins().takeIf { it.isNotEmpty() }?.sumOf { it.second }
        GoalSource.POWDER -> seen(goal.item)
        GoalSource.SEEN -> SeenCounts.of(goal.item)?.count
        GoalSource.EVENTS, GoalSource.NONE -> null
    }

    private fun coins() = listOf(PURSE, BANK).mapNotNull { name -> seen(name)?.let { name to it } }

    /** Where it is, with how much of it is there. */
    fun places(goal: Goal): List<Pair<String, Long>> = when (goal.kind.source) {
        GoalSource.ITEMS -> {
            id(goal)?.let(Owned::places).orEmpty().map {
                (if (it.shelf == null && it.name == "here") "Inventory" else it.name) to it.count
            }
        }

        GoalSource.COINS -> {
            coins()
        }

        GoalSource.POWDER, GoalSource.EVENTS, GoalSource.SEEN, GoalSource.NONE -> {
            emptyList()
        }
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
    fun perHour(goal: Goal): Double? = when (goal.kind.source) {
        GoalSource.ITEMS -> Session.items.run { perHour(got(goal, this, SkyItems.catalog)) }
        GoalSource.COINS -> Session.coins.run { perHour(names().sumOf(::total)) }
        GoalSource.POWDER -> Session.points.run { perHour(names().filter { hasName(it, goal.item) }.sumOf(::total)) }
        GoalSource.EVENTS, GoalSource.SEEN, GoalSource.NONE -> null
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
        file.keep { add(SEEN, old.apply { news.forEach(::addProperty) }) }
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
     * Counts for all goals as long as [scope] lives, but not while you [write] the number of one. What you carry changes
     * without a word, so it looks once a second, and then [looked] gets the goals that are reached now; each of them once.
     */
    fun follow(scope: Scope, write: () -> Boolean, looked: (List<Goal>) -> Unit) = with(scope) {
        val news = Tally()
        var next = 0L
        var saveAt = 0L
        onStop(::save)
        GameEvents.world.listen { save() }
        ScreenTextReader.sidebarRead.listen { see() }
        ScreenTextReader.tabRead.listen { see() }
        Session.gained.listen { if (it.kind == "item" || it.kind == "proc") news.add(it.name, it.amount, 0) }
        Commissions.completed.listen { news.add(GoalKind.COMMISSIONS.names.single(), 1.0, 0) }
        Slayers.follow(this) { boss -> news.add(boss, 1.0, 0) }
        DungeonRuns.follow(this) { run -> news.add(run, 1.0, 0) }
        Skills.follow(this)
        MenuCounts.follow(this)
        Progress.follow(this)
        ScreenTextReader.tabRead.listen { tab ->
            collected(tab).forEach { SeenCounts.see(it.name + MenuCounts.COLLECTION, it.have.toLong()) }
        }
        SeenCounts.changed.listen { changed.send(Unit) }
        GameEvents.tick.listen {
            val now = Dates.now()
            if (now >= saveAt) {
                saveAt = now + RARELY
                save()
            }
            if (now < next || write()) return@listen
            next = now + OFTEN
            looked(count(news))
            news.clear()
        }
    }

    /** Returns those that are reached now. */
    private fun count(news: Tally): List<Goal> {
        val old = all.ifEmpty { return emptyList() }
        val catalog = SkyItems.catalog
        catalog?.let { collect(old, news, it) }
        val new = old.map { goal ->
            val named = if (catalog == null) goal else named(goal, catalog)
            counted(named, news, catalog).let { it.copy(isReached = it.isReached || isFull(it)) }
        }
        val isOnlyMore = new.map { it.copy(got = null) } == old.map { it.copy(got = null) }
        if (new != old) set(new, if (isOnlyMore) file::keep else file::change)
        return new.filterIndexed { i, goal -> goal.isReached && !old[i].isReached }
    }

    private fun collected(tab: TabList) = Collected.read(tab.section("Collection")?.lines.orEmpty())

    /** What you gather goes into its collection, but for one that the tab list counts itself. */
    private fun collect(goals: List<Goal>, news: Tally, catalog: Catalog) {
        val told = collected(ScreenTextReader.tab).map { it.name }
        for (goal in goals) {
            val item = goal.item.removeSuffix(MenuCounts.COLLECTION)
            if (goal.kind != GoalKind.COLLECTION || item in told || catalog.idOf(item) == null) continue
            SeenCounts.raise(goal.item, got(Goal(item, 1), news, catalog).toLong())
        }
    }

    /** With what came since the last time: items, commissions, runs and bosses, each by its name. */
    fun counted(goal: Goal, news: Tally, catalog: Catalog?): Goal {
        val before = goal.got ?: if (goal.kind.source == GoalSource.EVENTS) 0.0 else return goal
        val name = goal.kind.named(goal.item)
        return goal.copy(got = before + if (name == null) got(goal, news, catalog) else news.total(name))
    }

    private fun isFull(goal: Goal) = goal.amount > 0 && (have(goal) ?: 0) >= goal.amount

    private const val OFTEN = 1_000L
    private const val RARELY = 60_000L
    private const val LIST = "goals"
    private const val SEEN = "seen"
    private const val PURSE = "Purse"
    private const val BANK = "Bank"

    /** For an item the number stands in front, and a note is a text that only ends in a number. */
    private val UNCOUNTED = setOf(GoalSource.ITEMS, GoalSource.NONE)

    /** A level to work for when nobody knows yours. */
    private const val HIGH = 50L
    private val BEHIND =
        Regex("""^(.+) (\d[\d,.]*[kmb]?)$""", RegexOption.IGNORE_CASE)
    private val LEVEL = Regex("""(?: skill)?(?: level| lvl)?$""", RegexOption.IGNORE_CASE)
    private val AMOUNT by HypixelValues.pattern("recipes.amount")
    private val BANK_LINE by HypixelValues.pattern("tab_list.bank")
    private val POWDER_LINE by HypixelValues.pattern("tab_list.powder")
}
