package dev.omega24.geode.game

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.plain
import dev.omega24.geode.core.readNumber
import dev.omega24.geode.core.withoutSign
import dev.omega24.geode.data.HypixelValues
import java.util.Locale

/**
 * Counts what you get and how long you were busy. All rates come from here, so no two parts of the screen can
 * disagree. Time without any gain does not count, as in the trackers of SkyHanni.
 */
class Tally(private val idleAfter: Long = 60_000) {
    private val totals = LinkedHashMap<String, Double>()
    private var lastGain = 0L

    /** Time that you were busy, in milliseconds. */
    var busy = 0L
        private set

    fun add(name: String, amount: Double, now: Long) {
        if (lastGain > 0) busy += (now - lastGain).coerceAtMost(idleAfter)
        lastGain = now
        totals.merge(name, amount, Double::plus)
    }

    fun isIdle(now: Long) = now - lastGain > idleAfter

    /** Null while there is too little time to say it. */
    fun perHour(total: Double) = if (busy < SHORTEST) null else total / busy * HOUR

    /** The names with the largest totals first. */
    fun names() = totals.entries.sortedByDescending { it.value }.map { it.key }

    fun total(name: String) = totals[name] ?: 0.0

    fun remove(name: String) = totals.remove(name)

    /** The time until the next gain does not count. */
    fun rest() {
        lastGain = 0
    }

    fun clear() {
        totals.clear()
        busy = 0
        lastGain = 0
    }

    companion object {
        const val SHORTEST = 20_000L
        const val HOUR = 3_600_000.0
    }
}

/** Something that you got: [kind] is `item`, `coins`, `points`, `kill` or `proc`. */
class Gained(val kind: String, val name: String, val amount: Double)

/** The tally of this session, filled from items, purse, powder and skill XP. */
object Session {
    val items = Tally()
    val coins = Tally()

    /** Powder and skill XP, by name. */
    val points = Tally()

    /** The mobs you killed, such as `Ghost kills`. */
    val kills = Tally()

    /** How often something gave you more, such as `Compact procs`. */
    val procs = Tally()
    val all = listOf(items, coins, points, kills, procs)
    val changed = Signal<Unit>()

    /** Each gain, also while the session is paused. */
    val gained = Signal<Gained>()

    var isPaused = false
        set(new) {
            field = new
            all.forEach(Tally::rest)
        }

    private val last = HashMap<String, Double>()

    fun clear() {
        all.forEach(Tally::clear)
        changed.send(Unit)
    }

    /** Takes out all that [isWrong] says by name. False when there is none. */
    fun remove(isWrong: (String) -> Boolean): Boolean {
        val wrong = all.flatMap { tally -> tally.names().filter(isWrong).map { tally to it } }
        wrong.forEach { (tally, name) -> tally.remove(name) }
        if (wrong.isNotEmpty()) changed.send(Unit)
        return wrong.isNotEmpty()
    }

    internal fun start(scope: Scope) =
        with(scope) {
            InventoryChanges.changed.listen {
                if (it.isMoved) return@listen
                // What a compactor or you take out of the sacks comes back as something else, or in the inventory.
                if (it.count > 0 || it.isTurned ||
                    it.source == Gain.ChangeSource.SACKS
                ) {
                    add(items, it.name.withoutSign, it.count.toDouble())
                }
            }
            ScreenTextReader.sidebarRead.listen { lines ->
                lines.firstOrNull { it.kind == SidebarLine.SidebarLineKind.PURSE }?.let {
                    rise(coins, "Coins", it.value)
                }
                lines.forEach { line ->
                    POWDER.find(line.text.plain)?.let {
                        rise(points, "${it.groupValues[1]} powder", it.groupValues[2])
                    }
                }
            }
            ScreenTextReader.actionBarChanged.listen { bar ->
                val skill = bar.skill ?: return@listen
                if (skill.total != null) {
                    rise(points, "${skill.name} XP", "%.0f".format(Locale.ROOT, skill.total))
                } else if (last.put(skill.name, (skill.percent ?: 0f).toDouble()) != skill.percent?.toDouble()) {
                    // The same line stays for some seconds; only another percentage is another gain.
                    readNumber(skill.gain)?.let { add(points, "${skill.name} XP", it) }
                }
            }
            Kills.killed.listen { add(kills, "$it kills", 1.0) }
            Chats.heard.listen(::hear)
            // Another profile or island may show other numbers.
            GameEvents.world.listen { last.clear() }
        }

    private fun hear(message: Message) {
        add(procs, Procs.read(message.plain) ?: return, 1.0)
    }

    /** Counts how much a number went up. What you spend does not count against you. */
    private fun rise(tally: Tally, name: String, shown: String) {
        val now = readNumber(shown) ?: return
        val before = last.put(name, now) ?: return
        if (now > before) add(tally, name, now - before)
    }

    private fun add(tally: Tally, name: String, amount: Double) {
        gained.send(Gained(KINDS.getValue(tally), name, amount))
        if (isPaused) return
        tally.add(name, amount, Dates.now())
        changed.send(Unit)
    }

    private val KINDS = mapOf(items to "item", coins to "coins", points to "points", kills to "kill", procs to "proc")
    private val POWDER by HypixelValues.pattern("tab_list.powder")
}
