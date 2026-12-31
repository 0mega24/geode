package dev.omega24.geode.together

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.security.MessageDigest
import java.util.UUID

/** What a shared goal adds up: what each member gained since they joined, or what they own now. */
enum class GoalCounting { GAINED, OWNED }

enum class GoalMembership { INVITED, JOINED, LEFT }

/**
 * A goal of several players as the server tells it, by SkyBlock ids. [have] is the sum and [mine] my part of it; both
 * are empty for who did not join. It has no name, as players send each other no free text.
 */
data class SharedGoal(
    val id: String,
    val maker: String,
    val counts: GoalCounting,
    val started: Long,
    val state: GoalMembership,
    val items: Map<String, Long>,
    val have: Map<String, Long>,
    val mine: Map<String, Long>,
    val members: List<String>,
)

/** A chest of an island as it was when I [read] it last, in milliseconds since 1970. */
data class SeenChest(val read: Long, val items: Map<String, Long>)

/**
 * All I have, looked at at the time [at]. [carried] is what belongs to me alone: inventory, sacks, storage pages. The
 * [chests] go by [chestId]; an empty one belongs in it too, else somebody's older look at it would count.
 */
data class OwnedItems(val at: Long, val carried: Map<String, Long>, val chests: Map<String, SeenChest>) {
    fun count(item: String) = (carried[item] ?: 0) + chests.values.sumOf { it.items[item] ?: 0 }

    companion object {
        /** The same for all members of a co-op, and it tells the server neither the [island] nor the [place]. */
        fun chestId(island: String, place: String): String = MessageDigest
            .getInstance("SHA-256")
            .digest("geode chest\n$island\n$place".toByteArray())
            .toHexString()
            .take(32)
    }
}

/** One item of a goal: `312 / 512, you 140`, as it was known at the time [at] plus my part since then. */
data class GoalProgress(val amount: Long, val have: Long, val mine: Long, val at: Long)

/** What the player wants of the server. It waits here until the server has it. */
class GoalRequest(val method: String, val path: String, val body: JsonObject? = null)

/**
 * The goals that I share with others. It counts my part, also while the server is away, and tells it as a total: so it
 * does not matter how often or how late it arrives. The game writes here while a thread of the [ServerConnection] reads.
 *
 * [isItem] knows the items of SkyBlock, so no other text of a player gets in. [now] is the date in milliseconds, and
 * [saved] what [save] gave the last time.
 */
class SharedGoals(private val isItem: (String) -> Boolean, private val now: () -> Long, saved: JsonElement? = null) {
    /**
     * [base] is my part as I had counted it when the server told the sum of [goal], and [at] is when that was. Without
     * a base the server may know my part already, so nothing is added to its sum.
     */
    private class Counted(var goal: SharedGoal) {
        val gained = HashMap<String, Long>()
        var base = emptyMap<String, Long>()
        var at: Long? = null
    }

    private val counted = LinkedHashMap<String, Counted>()
    private val requests = ArrayDeque<GoalRequest>()
    private var owned: OwnedItems? = null

    val all: List<SharedGoal> @Synchronized get() = counted.values.map { it.goal }

    init {
        saved?.asJsonArray?.map { it.asJsonObject }?.forEach {
            val goal = Messages.shared(it["goal"])
            counted[goal.id] = Counted(goal).apply {
                gained += Messages.amounts(it["gained"])
                base = Messages.amounts(it["base"])
                at = it["at"].takeIf { date -> !date.isJsonNull }?.asLong
            }
        }
    }

    @Synchronized
    fun save(): JsonElement = counted.values.fold(JsonArray()) { list, one ->
        list.apply {
            add(
                JsonObject().apply {
                    add("goal", Messages.json(one.goal))
                    add("gained", Messages.json(one.gained))
                    add("base", Messages.json(one.base))
                    addProperty("at", one.at)
                },
            )
        }
    }

    @Synchronized
    fun make(counts: GoalCounting, items: Map<String, Long>, invite: Set<String>) =
        "${UUID.randomUUID()}".also { put(it, counts, items, invite) }

    /** Only for the maker. The items take the place of the old ones, and [invite] adds players to those there are. */
    @Synchronized
    fun change(id: String, items: Map<String, Long>, invite: Set<String> = emptySet()) {
        counted[id]?.let { put(id, it.goal.counts, items, invite) }
    }

    private fun put(id: String, counts: GoalCounting, items: Map<String, Long>, invite: Set<String>) {
        requests += GoalRequest("PUT", "/$id", Messages.goal(counts, items, invite))
    }

    /** Only for the maker: the goal is gone for all. */
    @Synchronized
    fun end(id: String) {
        requests += GoalRequest("DELETE", "/$id")
    }

    @Synchronized
    fun join(id: String) {
        requests += GoalRequest("PUT", "/$id/me")
    }

    /** What I gained stays in the sum, unless the server shall [forget] me. */
    @Synchronized
    fun leave(id: String, forget: Boolean = false) {
        requests += GoalRequest("DELETE", "/$id/me" + if (forget) "?forget=true" else "")
    }

    /** Only what came from the game itself: a trade is no gain. */
    @Synchronized
    fun gained(item: String, amount: Long) = counted.values
        .filter { it.goal.state == GoalMembership.JOINED && item in it.goal.items }
        .forEach { it.gained.merge(item, amount, Long::plus) }

    @Synchronized
    fun owns(items: OwnedItems) {
        owned = items
    }

    /** Null for an item that the goal does not have, and until the server has told a sum. */
    @Synchronized
    fun progress(id: String, item: String): GoalProgress? {
        val one = counted[id] ?: return null
        val amount = one.goal.items[item] ?: return null
        val at = one.at ?: return null
        val since = one.base[item]?.let { one.part(item) - it } ?: 0
        return GoalProgress(amount, (one.goal.have[item] ?: 0) + since, (one.goal.mine[item] ?: 0) + since, at)
    }

    /** What I own is not known before the first look at it; until then it is what it was. */
    private fun Counted.part(item: String) = when (goal.counts) {
        GoalCounting.GAINED -> gained[item]
        GoalCounting.OWNED -> owned?.count(item) ?: base[item]
    } ?: 0

    @get:Synchronized
    val request: GoalRequest? get() = requests.firstOrNull()

    @Synchronized
    fun sent(request: GoalRequest) {
        requests -= request
    }

    /** All goals that I am in or invited to. My part starts anew where I did not join, as the server has kept it. */
    @Synchronized
    fun hear(goals: List<SharedGoal>) {
        val old = counted.toMap()
        counted.clear()
        for (goal in goals.mapNotNull(::known)) {
            val one = old[goal.id]?.takeIf { goal.state == GoalMembership.JOINED } ?: Counted(goal)
            counted[goal.id] = one
            if (goal.state == GoalMembership.JOINED && one.report() == null) {
                one.goal = goal
                one.base = emptyMap()
                one.at = now()
            } else {
                one.goal = goal.copy(have = one.goal.have, mine = one.goal.mine)
            }
        }
    }

    @get:Synchronized
    val reports: Map<String, OwnedItems>
        get() = counted.values
            .filter { it.goal.state == GoalMembership.JOINED }
            .mapNotNull { one -> one.report()?.let { one.goal.id to it } }
            .toMap()

    private fun Counted.report(): OwnedItems? {
        fun Map<String, Long>.asked() = filterKeys { it in goal.items }
        if (goal.counts == GoalCounting.GAINED) return OwnedItems(0, gained.asked(), emptyMap())
        return owned?.let { all ->
            val newest = all.chests.entries
                .sortedByDescending { it.value.read }
                .take(MOST_CHESTS)
            OwnedItems(
                all.at,
                all.carried.asked(),
                newest.associate { (id, chest) -> id to chest.copy(items = chest.items.asked()) },
            )
        }
    }

    /** The server knows more of me than I do after I came back or played on another PC; then I go on from there. */
    @Synchronized
    fun answered(report: OwnedItems, answer: SharedGoal) {
        val goal = known(answer) ?: return
        val one = counted[goal.id] ?: return
        one.goal = goal
        one.at = now()
        one.base = goal.items.keys.associateWith(report::count)
        if (goal.counts == GoalCounting.GAINED) {
            for ((item, mine) in goal.mine) {
                val more = mine - report.count(item)
                if (more > 0) one.gained.merge(item, more, Long::plus)
            }
            one.base = goal.mine
        }
    }

    /** Without the items that this version does not know, and null when none is left. */
    private fun known(goal: SharedGoal) = goal.copy(items = goal.items.filterKeys(isItem)).takeIf { it.items.any() }

    private companion object {
        const val MOST_CHESTS = 500
    }
}
