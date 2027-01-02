package dev.omega24.geode.together

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.security.MessageDigest
import java.util.UUID

/** What a shared goal adds up: what each member gained since they joined, or what they own now. */
enum class GoalCounting { GAINED, OWNED }

enum class GoalMembership { INVITED, JOINED, LEFT }

/** Somebody who is in a goal, and all they have for it. The [report] is null before the first one. */
data class GoalMember(val state: GoalMembership, val report: OwnedItems?)

/**
 * A goal of several players, by SkyBlock ids. Who joined on no PC sees no [members]. Its maker also sees who is [asked] and has
 * not joined. It has no name, as players send each other no free text.
 */
data class SharedGoal(
    val id: String,
    val maker: String,
    val counts: GoalCounting,
    val started: Long,
    val state: GoalMembership,
    val items: Map<String, Long>,
    val members: Map<String, GoalMember>,
    val asked: Set<String> = emptySet(),
)

/** A chest of an island as it was when I [read] it last, in milliseconds since 1970. */
data class SeenChest(val read: Long, val items: Map<String, Long>)

/**
 * All I have, looked at at the time [at]. [carried] is what belongs to me alone: inventory, sacks, storage pages. The
 * [chests] go by [chestId]; an empty one belongs in it too, else somebody's older look at it would count.
 */
data class OwnedItems(val at: Long, val carried: Map<String, Long>, val chests: Map<String, SeenChest>) {
    companion object {
        /** The same for all members of a co-op, and it tells the server neither the [island] nor the [place]. */
        fun chestId(island: String, place: String): String = MessageDigest
            .getInstance("SHA-256")
            .digest("geode chest\n$island\n$place".toByteArray())
            .toHexString()
            .take(32)
    }
}

/** One item of a goal: `312 / 512, you 140`. The server was there last at the time [at]; my part counts on since then. */
data class GoalProgress(val amount: Long, val have: Long, val mine: Long, val at: Long)

/** Something about the goal [goal] for the server. Its answer names the [id]. */
data class GoalMessage(val id: String, val goal: String, val kind: String, val data: JsonElement = JsonObject())

/**
 * The goals that I share with others. Each game adds up for itself, as the server does not read what the members have. My
 * part is told as a total, so it does not matter how often or how late it arrives, and it counts on while the server is
 * away. The game writes here while the threads of the [ServerConnection] read.
 *
 * [me] is my account. [isItem] knows the items of SkyBlock, so no other text of a player gets in. [now] is the date in
 * milliseconds, and [saved] what [save] gave the last time.
 */
class SharedGoals(
    val me: String,
    private val isItem: (String) -> Boolean,
    private val now: () -> Long,
    saved: JsonElement? = null,
) {
    /**
     * [known] is my part as the server had it last, as far as this PC knows: when it has more, I played on another one.
     * [said] is what it was told over this line, and it is told nothing before it [isHeard], as its last word would be lost.
     * Only what [mayBeNew] is worked out again.
     */
    private class Counted(var goal: SharedGoal) {
        val gained = HashMap<String, Long>()
        var known = emptyMap<String, Long>()
        var said: OwnedItems? = null
        var notBefore: Long? = null
        var isHeard = false
        var mayBeNew = true
    }

    private class Unanswered(val message: GoalMessage) {
        var isSaid = false
        var notBefore: Long? = null
    }

    private val counted = LinkedHashMap<String, Counted>()
    private val waiting = LinkedHashMap<String, Unanswered>()
    private var owned: OwnedItems? = null
    private var heardAt = 0L

    val all: List<SharedGoal> @Synchronized get() = counted.values.map { it.goal }

    init {
        saved?.asJsonObject?.let { file ->
            heardAt = file["heard"].asLong
            file["goals"].asJsonObject.asMap().forEach { (id, one) ->
                counted[id] = Counted(Messages.goal(id, one.asJsonObject["goal"])).apply {
                    gained += Messages.amounts(one.asJsonObject["gained"])
                    known = Messages.amounts(one.asJsonObject["known"])
                }
            }
        }
    }

    @Synchronized
    fun save(): JsonElement = JsonObject().apply {
        addProperty("heard", heardAt)
        val goals = counted.values.fold(JsonObject()) { all, one ->
            all.apply {
                add(
                    one.goal.id,
                    JsonObject().apply {
                        add("goal", Messages.json(one.goal))
                        add("gained", Messages.json(one.gained))
                        add("known", Messages.json(one.known))
                    },
                )
            }
        }
        add("goals", goals)
    }

    @Synchronized
    fun make(counts: GoalCounting, items: Map<String, Long>, invite: Set<String>) =
        "${UUID.randomUUID()}".also { put(it, counts, items, invite) }

    /** Only for the maker. The items take the place of the old ones, and [invite] adds players to those there are. */
    @Synchronized
    fun change(id: String, items: Map<String, Long>, invite: Set<String> = emptySet()) {
        counted[id]?.let { put(id, it.goal.counts, items, invite) }
    }

    /** Only for the maker. What they gained goes too, and they cannot come back by themselves. */
    @Synchronized
    fun putOut(id: String, account: String) {
        counted[id]?.goal?.let { ask(id, "set", Messages.setGoal(it.counts, it.items, emptySet(), setOf(account))) }
    }

    private fun put(id: String, counts: GoalCounting, items: Map<String, Long>, invite: Set<String>) =
        ask(id, "set", Messages.setGoal(counts, items, invite))

    /** Takes the place of what of this [kind] still waits for the same goal. */
    @Synchronized
    fun say(goal: String, kind: String, data: JsonObject) {
        waiting.values.removeIf { it.message.goal == goal && it.message.kind == kind }
        ask(goal, kind, data)
    }

    @Synchronized
    fun isAsking(goal: String) = waiting.values.any { it.message.goal == goal }

    private fun ask(goal: String, kind: String, data: JsonObject = JsonObject()) {
        val message = GoalMessage("${UUID.randomUUID()}", goal, kind, data)
        waiting[message.id] = Unanswered(message)
    }

    /** Only for the maker: the goal is gone for all. */
    @Synchronized
    fun end(id: String) = ask(id, "end")

    @Synchronized
    fun join(id: String) = ask(id, "join")

    /** What I gained stays in the sum, unless the server shall [forget] me. */
    @Synchronized
    fun leave(id: String, forget: Boolean = false) =
        ask(id, "leave", JsonObject().apply { addProperty("forget", forget) })

    /** Only what came from the game itself: a trade is no gain. */
    @Synchronized
    fun gained(item: String, amount: Long) = counted.values
        .filter { it.goal.state == GoalMembership.JOINED && item in it.goal.items }
        .forEach {
            it.gained.merge(item, amount, Long::plus)
            it.mayBeNew = true
        }

    @Synchronized
    fun owns(items: OwnedItems) {
        owned = items
        counted.values.forEach { it.mayBeNew = true }
    }

    /** Null for an item that the goal does not have, and for who did not join. */
    @Synchronized
    fun progress(id: String, item: String): GoalProgress? {
        val one = counted[id]?.takeIf { it.goal.state == GoalMembership.JOINED } ?: return null
        val amount = one.goal.items[item] ?: return null
        val mine = one.mine()
        val reports = one.goal.members
            .filter { (account, it) -> account != me && (it.state == GoalMembership.JOINED || one.isGained) }
            .mapNotNull { it.value.report } + listOfNotNull(mine)
        val chests = newest(reports)

        fun sum(carried: List<OwnedItems>, seen: Collection<SeenChest>) =
            carried.sumOf { it.carried[item] ?: 0 } + seen.sumOf { it.items[item] ?: 0 }
        return GoalProgress(
            amount,
            sum(reports, chests.values),
            sum(listOfNotNull(mine), chests.filterKeys { it in mine?.chests.orEmpty() }.values),
            heardAt,
        )
    }

    /** Two members of a co-op both have a chest of their island, so it counts once, as it was read last. */
    private fun newest(reports: List<OwnedItems>) = reports
        .flatMap { it.chests.entries }
        .groupingBy { it.key }
        .aggregate { _, best: SeenChest?, chest, _ ->
            if (best == null || chest.value.read > best.read) chest.value else best
        }

    private val Counted.isGained get() = goal.counts == GoalCounting.GAINED

    /** What I own is not known before the first look at it; until then it is what it was. */
    private fun Counted.mine(): OwnedItems? {
        fun Map<String, Long>.asked() = filterKeys { it in goal.items }
        if (isGained) return OwnedItems(0, gained.asked(), emptyMap())
        val all = owned ?: return goal.members[me]?.report
        val chests = all.chests.entries
            .sortedByDescending { it.value.read }
            .take(MOST_CHESTS)
            .associate { (id, chest) -> id to chest.copy(items = chest.items.asked()) }
        return OwnedItems(all.at, all.carried.asked(), chests)
    }

    /** A new line: nothing is sure to have arrived over the old one. */
    @Synchronized
    fun sayAllAgain() {
        waiting.values.forEach { it.isSaid = false }
        counted.values.forEach {
            it.said = null
            it.isHeard = false
            it.mayBeNew = true
        }
    }

    /**
     * What is to be said next, if it is due at [nanos], which counts from any start. After a report the next one of the
     * same goal waits for [between], as each item that falls would send one.
     */
    @Synchronized
    fun next(nanos: Long, between: Long): GoalMessage? {
        fun isDue(notBefore: Long?) = notBefore == null || nanos - notBefore >= 0
        waiting.values.find { !it.isSaid && isDue(it.notBefore) }?.let {
            it.isSaid = true
            return it.message
        }
        val one =
            counted.values.find { it.isHeard && it.mayBeNew && isDue(it.notBefore) && it.hasNews() } ?: return null
        val report = one.mine() ?: return null
        one.said = report
        one.notBefore = nanos + between
        if (one.isGained) one.known = report.carried
        return GoalMessage(one.goal.id, one.goal.id, "report", Messages.report(report))
    }

    private fun Counted.hasNews(): Boolean {
        mayBeNew = false
        val mine = mine()
        return goal.state == GoalMembership.JOINED && mine != null && mine != said
    }

    /** The server did it, or never will. */
    @Synchronized
    fun answered(id: String) {
        waiting -= id
    }

    /** The server could not do it now; the same again at [nanos]. */
    @Synchronized
    fun later(id: String, nanos: Long) {
        waiting[id]?.let {
            it.isSaid = false
            it.notBefore = nanos
        }
        counted[id]?.let {
            it.said = null
            it.mayBeNew = true
            it.notBefore = nanos
        }
    }

    /** The server is there. */
    @Synchronized
    fun stillThere() {
        heardAt = now()
    }

    /** The goals that there are; the others have ended while I was away. */
    @Synchronized
    fun keepOnly(ids: Collection<String>) {
        counted.keys.retainAll(ids.toSet())
    }

    @Synchronized
    fun ended(id: String) {
        counted -= id
    }

    /** I am in it on another PC of mine, and not on this one. */
    fun isElsewhere(goal: SharedGoal) = goal.state == GoalMembership.INVITED && me in goal.members

    /**
     * A member without a report keeps the one from before. Where I am in it on no PC, my part starts anew. Where I am on
     * another one it stays, as the server tells me my own part only once, and "Join" here goes on from it.
     */
    @Synchronized
    fun hear(told: SharedGoal) {
        val goal = told.copy(items = told.items.filterKeys(isItem))
        if (goal.items.isEmpty()) return
        val before = counted[goal.id]?.takeIf { goal.state == GoalMembership.JOINED || isElsewhere(goal) }
        val one = before ?: Counted(goal)
        val reports = before?.goal?.members.orEmpty()
        one.goal = goal.copy(
            members = goal.members.mapValues { (account, member) ->
                member.copy(report = member.report?.notAfter(now()) ?: reports[account]?.report)
            },
        )
        one.isHeard = true
        one.mayBeNew = true
        if (one.isGained) goal.members[me]?.report?.let { goOn(one, it.carried) }
        counted[goal.id] = one
    }

    /** What I gained on another PC comes on top of what I gained here. */
    private fun goOn(one: Counted, server: Map<String, Long>) {
        for ((item, amount) in server) {
            val more = amount - (one.known[item] ?: 0)
            if (more > 0) {
                one.gained.merge(item, more, Long::plus)
                one.known += item to amount
            }
        }
    }

    /** A clock that is ahead must not win for ever. */
    private fun OwnedItems.notAfter(date: Long) =
        copy(at = minOf(at, date), chests = chests.mapValues { it.value.copy(read = minOf(it.value.read, date)) })

    private companion object {
        const val MOST_CHESTS = 500
    }
}
