package dev.omega24.geode.together

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive

/** What the maker of a goal says, newer with a higher [at]. Only for the accounts in [who] anybody locks the keys. */
data class Wanted(val counts: GoalCounting, val items: Map<String, Long>, val who: Set<String>, val at: Long)

/**
 * A goal as the server has it. [ring] has its keys for this PC, [ringed] says which PCs have one, by account, and [cards]
 * are the PCs of all who are in it, null when they are not new.
 */
data class LockedGoal(
    val id: String,
    val maker: String,
    val started: Long,
    val state: GoalMembership,
    val wanted: String,
    val members: Map<String, LockedMember>,
    val round: Int,
    val ring: String?,
    val ringed: Map<String, Set<String>>,
    val cards: Map<String, List<CardText>>?,
)

data class LockedMember(val state: GoalMembership, val report: String?)

/**
 * Between the [goals] and the line: the server only ever gets locked text, and nothing that it makes up itself gets in.
 * Each goal has a key. Who is in it locks that for each PC of the others, and a new one when somebody has left: what
 * they saw, they saw. [chat] says whose PC is whose, and only the maker says who is in the goal. Who that is, and whether I
 * am in it, this PC knows itself.
 *
 * [now] is the date in milliseconds, and [saved] what [save] gave the last time.
 */
class LockedGoals(
    val goals: SharedGoals,
    private val pc: PcKeys,
    private val chat: ChatKey,
    private val now: () -> Long,
    private val log: (String) -> Unit = {},
    saved: JsonElement? = null,
) {
    /** All of one goal, without [keys] until somebody gave them. The [unread] reports wait for a key or for the card of who signed them. */
    private class Safe(var keys: GoalKeys? = null, var round: Int = 0) {
        var maker: String? = null

        /** By what I said on this PC. Null as long as I said nothing: then a report of mine from another PC may say it. */
        var isIn: Boolean? = null

        /** It ended, or I am out. What is left shows when the server brings back an old state of it. */
        var isGone = false
        var hadLeft = false

        /** The others have keys that do not go on from mine, or none for me. */
        var isApart = false

        /** Which round of keys each PC got from me over this line, so a PC that the server does not take is not served again and again. */
        val given = HashMap<String, Int>()
        var wanted: Wanted? = null
        var said: Wanted? = null
        var ring: String? = null
        var cards = emptyMap<String, List<PcCard>>()
        val unread = HashMap<String, String>()

        /** The last report of each member that my keys do not open. The same one is no reason for new keys again. */
        val odd = HashMap<String, String>()

        /** What the server said last, without cards. */
        var last: LockedGoal? = null
    }

    private val me = goals.me
    private val safes = LinkedHashMap<String, Safe>()

    /** Who asks me for which goal. They hear of me only when they are in my [party]. */
    private val asked = LinkedHashMap<String, String>()

    /** Who is in my party, by what my own game says. */
    @Volatile
    var party = emptySet<String>()

    init {
        saved?.asJsonObject?.asMap()?.forEach { (id, one) ->
            val (round, keys) = Messages.ring(one)
            safes[id] = Safe(GoalKeys.read(keys), round.toInt()).apply {
                wanted = one.asJsonObject["wanted"]?.let(Messages::wanted)
                maker = one.text("maker", ACCOUNT)
                isIn = one.asJsonObject["in"]?.asBoolean
                isGone = one.asJsonObject.has("gone")
            }
        }
    }

    @Synchronized
    fun save(): JsonElement = safes.entries.fold(JsonObject()) { all, (id, safe) ->
        val keys = safe.keys ?: return@fold all
        val one = Messages.ring(safe.round, keys.text())
        safe.wanted?.let { one.add("wanted", Messages.json(it)) }
        one.addProperty("maker", safe.maker ?: return@fold all)
        safe.isIn?.let { one.addProperty("in", it) }
        if (safe.isGone) one.addProperty("gone", true)
        all.apply { add(id, one) }
    }

    /** What the server is told of this PC, null while Mojang gives no chat key. */
    fun card() = pc.card(me, chat)?.let(Messages::json)

    /** As [SharedGoals.next], locked. */
    @Synchronized
    fun next(nanos: Long, between: Long): GoalMessage? {
        asked.entries.find { it.value in party }?.let { (id, maker) -> take(id, maker) }
        val message = goals.next(nanos, between) ?: return null
        val id = message.goal
        when (message.kind) {
            "set" -> return message.copy(data = lockedGoal(id, message.data.asJsonObject))
            "report" -> return message.copy(data = seal(id, "${message.data}", reportOf(id, me)))
            "join" -> join(safes.getOrPut(id, ::Safe))
            "leave" -> safes[id]?.isIn = false
            "keys" -> safes[id]?.given += Messages.given(message.data)
        }
        return message
    }

    /** When another PC of mine joined before, the server has nothing new to say. */
    private fun join(safe: Safe) {
        safe.isIn = true
        safe.last?.takeIf { it.state == GoalMembership.JOINED }?.let(::hear)
    }

    @Synchronized
    fun asked(id: String, maker: String) {
        asked[id] = maker
        if (asked.size > MOST_ASKED) asked -= asked.keys.first()
    }

    private fun take(id: String, maker: String) {
        asked -= id
        val safe = safes.getOrPut(id, ::Safe)
        if (safe.maker == null) safe.maker = maker
        goals.say(id, "take", JsonObject())
    }

    /** As [SharedGoals.sayAllAgain]. */
    @Synchronized
    fun sayAllAgain() {
        safes.values.forEach { it.given.clear() }
        asked.clear()
        goals.sayAllAgain()
    }

    private fun lockedGoal(id: String, data: JsonObject): JsonObject {
        val safe = safes.getOrPut(id) { Safe(GoalKeys()) }
        safe.maker = me
        safe.isIn = true
        val before = listOfNotNull(safe.wanted, safe.said).maxByOrNull { it.at }
        val invite = data["invite"].asJsonArray.map { it.asString }
        val out = data["out"].asJsonArray.map { it.asString }.toSet()
        val (counts, items) = Messages.countsAndItems(data["wanted"])
        val at = maxOf(now(), (before?.at ?: 0) + 1)
        val wanted = Wanted(counts, items, before?.who.orEmpty() + me + invite - out, at)
        safe.said = wanted
        return JsonObject().apply {
            add("wanted", seal(id, "${Messages.json(wanted)}", wantedOf(id)))
            add("invite", data["invite"])
            add("out", data["out"])
        }
    }

    private fun seal(id: String, body: String, what: String) =
        JsonPrimitive(pc.seal(body, what, requireNotNull(safes.getValue(id).keys) { "no keys for the goal" }))

    @Synchronized
    fun hear(told: LockedGoal) {
        val safe = safes.getOrPut(told.id, ::Safe)
        safe.last = told.copy(cards = null)
        safe.isGone = false
        told.cards?.let { readCards(safe, it) }
        safe.unread.keys.retainAll(told.members.keys)
        told.members.forEach { (account, member) -> member.report?.let { safe.unread[account] = it } }
        takeKeys(safe, told)
        val wanted = safe.wanted ?: return
        if (me !in wanted.who) return ended(told.id)
        val maker = safe.maker ?: told.maker.also { safe.maker = it }
        val members = told.members
            .filterKeys { it in wanted.who }
            .mapValues { (account, member) -> GoalMember(member.state, readReport(safe, told.id, account)) }
        if (safe.isIn == null && (maker == me || isSignedByMe(members))) safe.isIn = true
        val state = stateOf(safe, told)
        val asked = askedByMe(maker, wanted, members)
        val sure = sure(safe, members)
        goals.hear(SharedGoal(told.id, maker, wanted.counts, told.started, state, wanted.items, sure, asked))
        if (state == GoalMembership.JOINED) lockFor(safe, told, wanted)?.let { goals.say(told.id, "keys", it) }
        safe.hadLeft = state == GoalMembership.LEFT
    }

    /** That I am in the goal only I can say, not the server. */
    private fun stateOf(safe: Safe, told: LockedGoal) =
        told.state.takeIf { it != GoalMembership.JOINED || safe.isIn == true } ?: GoalMembership.INVITED

    /** The server alone could say of a stranger's goal that I am in it on another PC. So I must know the goal from before. */
    private fun sure(safe: Safe, members: Map<String, GoalMember>) = if (safe.isIn == null) members - me else members

    private fun readCards(safe: Safe, all: Map<String, List<CardText>>) {
        safe.cards = all.mapValues { (account, cards) ->
            cards.mapNotNull { orLog("A PC of $account") { PcCard.check(account, it, chat) } }
        }
        safe.given.keys.retainAll(
            safe.cards.values
                .flatten()
                .map { it.pc }
                .toSet(),
        )
    }

    /** They have the keys already, so I must be able to put them out. */
    private fun askedByMe(maker: String, wanted: Wanted, members: Map<String, GoalMember>) =
        if (maker == me) wanted.who - members.keys - me else emptySet()

    /** A member or the server can give me keys that are no good. Then mine stay, and I make the next ones for all. */
    private fun takeKeys(safe: Safe, told: LockedGoal) {
        val isLeftOut = told.ring == null && told.state == GoalMembership.JOINED && told.round > safe.round
        if (told.ring != null && told.ring != safe.ring) {
            if (safe.keys == null) return openRing(safe, told)
            safe.ring = told.ring
            orLog("A key of mine") { openRing(safe, told) } ?: run { safe.isApart = true }
        } else if (isLeftOut && !safe.hadLeft && safe.keys != null) {
            safe.isApart = true
        }
        renew(safe, told)
    }

    /** On a new PC my own report says that I am in the goal: only a PC of mine can have signed that. */
    private fun isSignedByMe(members: Map<String, GoalMember>) = members[me]?.report != null

    /**
     * Somebody in the goal must have locked it, else the server could give me a key that it knows itself.
     *
     * Who left can show old keys again, or make some. So I never seal with keys that do not go on from my newest.
     */
    private fun openRing(safe: Safe, told: LockedGoal) {
        val opened = pc.openMine(requireNotNull(told.ring), ringOf(told.id, pc.pc))
        val (round, text) = Messages.ring(Messages.parse(opened.body))
        require(round == told.round.toLong()) { "keys of another round" }
        val keys = GoalKeys.read(text)
        val wanted = newest(safe, told, keys)
        require(wanted.who.any { account -> safe.signed(account, opened) }) { "keys from a stranger" }
        val mine = safe.keys
        safe.isApart = mine != null && !keys.goOnFrom(mine)
        safe.keys = if (mine != null && safe.isApart) mine.with(keys, told.wanted) else keys
        safe.round = told.round
        safe.ring = told.ring
        safe.wanted = wanted
    }

    /** Who left gets no new keys, but must still hear that they left. */
    private fun renew(safe: Safe, told: LockedGoal) {
        val keys = safe.keys ?: return
        safe.wanted = try {
            newest(safe, told, keys)
        } catch (e: IllegalArgumentException) {
            safe.wanted ?: throw e
        }
    }

    private fun newest(safe: Safe, told: LockedGoal, keys: GoalKeys): Wanted {
        val opened = PcKeys.open(told.wanted, wantedOf(told.id), keys)
        require(safe.signed(safe.maker ?: told.maker, opened)) { "a goal that its maker did not sign" }
        val wanted = Messages.wanted(Messages.parse(opened.body))
        return safe.wanted?.takeIf { it.at > wanted.at } ?: wanted
    }

    private fun Safe.signed(account: String, opened: Unsealed) = cards[account].orEmpty().any {
        it.signs == opened.signs
    }

    private fun readReport(safe: Safe, id: String, account: String): OwnedItems? {
        val text = safe.unread[account] ?: return null
        return orLog("A report of $account") {
            val keys = requireNotNull(safe.keys) { "no keys yet" }
            val opened = try {
                PcKeys.open(text, reportOf(id, account), keys)
            } catch (e: IllegalArgumentException) {
                if (safe.odd.put(account, text) != text && isStillIn(safe, account)) safe.isApart = true
                throw e
            }
            require(safe.signed(account, opened)) { "a report that its member did not sign" }
            Messages.report(Messages.parse(opened.body)).also { safe.unread -= account }
        }
    }

    /** Then they have keys that I do not, and with new ones for all we read each other again. */
    private fun isStillIn(safe: Safe, account: String) =
        safe.last
            ?.members
            ?.get(account)
            ?.state == GoalMembership.JOINED

    /** The keys for who has none yet, or new ones for all when somebody left, and when what the others have is not mine. */
    private fun lockFor(safe: Safe, told: LockedGoal, wanted: Wanted): JsonObject? {
        val old = safe.keys?.takeIf { safe.isApart || safe.round >= told.round } ?: return null
        val cards = safe.cards.filterKeys { it in wanted.who && told.members[it]?.state != GoalMembership.LEFT }
        val isOver = safe.isApart || told.round < safe.round || told.ringed.keys.any { it !in cards }
        val isNew = isOver || told.round == 0
        val keys = if (isOver) old.next(told.wanted) else old
        val round = if (isNew) told.round + 1 else told.round
        val body = Messages.ring(round, keys.text())
        val rings = cards.values
            .flatten()
            .filter { isNew || it.pc !in told.ringed[it.account].orEmpty() }
            .filter { safe.given[it.pc] != round }
            .mapNotNull { card ->
                orLog("A key of a PC") { pc.sealFor(card.pc, "$body", ringOf(told.id, card.pc)) }?.let { card to it }
            }
        return if (rings.isEmpty()) null else Messages.keys(round, rings)
    }

    /** The goals that there are, and those that the server has not heard of yet. */
    @Synchronized
    fun keepOnly(ids: Collection<String>) {
        safes.filter { (id, safe) -> !safe.isGone && id !in ids && !goals.isAsking(id) }.keys.forEach(::bury)
        asked.keys.retainAll(ids.toSet())
        goals.keepOnly(ids)
    }

    @Synchronized
    fun ended(id: String) {
        bury(id)
        asked -= id
        goals.ended(id)
    }

    /** The server could show an old state of a goal as if it went on. So I keep who made it, the newest key and that I am out. */
    private fun bury(id: String) {
        val safe = safes.remove(id) ?: return
        if (safe.isIn == null) return
        safes[id] = Safe(safe.keys?.newest() ?: return, safe.round).apply {
            maker = safe.maker
            wanted = safe.wanted
            isIn = false
            isGone = true
        }
        val gone = safes.filterValues { it.isGone }.keys
        safes -= gone.take(maxOf(0, gone.size - MOST_GONE)).toSet()
    }

    private fun <T> orLog(what: String, read: () -> T): T? = try {
        read()
    } catch (e: IllegalArgumentException) {
        log("$what is left out: ${e.message.orEmpty()}")
        null
    }

    private companion object {
        const val MOST_ASKED = 100
        const val MOST_GONE = 100

        fun wantedOf(goal: String) = "wanted $goal"

        fun reportOf(goal: String, account: String) = "report $goal $account"

        fun ringOf(goal: String, pc: String) = "ring $goal $pc"
    }
}
