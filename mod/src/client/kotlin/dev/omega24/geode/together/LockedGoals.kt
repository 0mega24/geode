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
 * they saw, they saw. [chat] says whose PC is whose, and only the maker says who is in the goal.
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
        var wanted: Wanted? = null
        var said: Wanted? = null
        var ring: String? = null
        var cards = emptyMap<String, List<PcCard>>()
        val unread = HashMap<String, String>()
    }

    private val me = goals.me
    private val safes = HashMap<String, Safe>()

    init {
        saved?.asJsonObject?.asMap()?.forEach { (id, one) ->
            val (round, keys) = Messages.ring(one)
            safes[id] = Safe(GoalKeys.read(keys), round.toInt()).apply {
                wanted = one.asJsonObject["wanted"]?.let(Messages::wanted)
            }
        }
    }

    @Synchronized
    fun save(): JsonElement = safes.entries.fold(JsonObject()) { all, (id, safe) ->
        val keys = safe.keys ?: return@fold all
        val one = Messages.ring(safe.round, keys.text())
        safe.wanted?.let { one.add("wanted", Messages.json(it)) }
        all.apply { add(id, one) }
    }

    /** What the server is told of this PC, null while Mojang gives no chat key. */
    fun card() = pc.card(me, chat)?.let(Messages::json)

    /** As [SharedGoals.next], locked. */
    @Synchronized
    fun next(nanos: Long, between: Long): GoalMessage? {
        val message = goals.next(nanos, between) ?: return null
        val id = message.goal
        return when (message.kind) {
            "set" -> message.copy(data = lockedGoal(id, message.data.asJsonObject))
            "report" -> message.copy(data = seal(id, "${message.data}", reportOf(id, me)))
            else -> message
        }
    }

    private fun lockedGoal(id: String, data: JsonObject): JsonObject {
        val safe = safes.getOrPut(id) { Safe(GoalKeys()) }
        val before = listOfNotNull(safe.wanted, safe.said).maxByOrNull { it.at }
        val invite = data["invite"].asJsonArray.map { it.asString }
        val (counts, items) = Messages.countsAndItems(data["wanted"])
        val at = maxOf(now(), (before?.at ?: 0) + 1)
        val wanted = Wanted(counts, items, before?.who.orEmpty() + me + invite, at)
        safe.said = wanted
        return JsonObject().apply {
            add("wanted", seal(id, "${Messages.json(wanted)}", wantedOf(id)))
            add("invite", data["invite"])
        }
    }

    private fun seal(id: String, body: String, what: String) =
        JsonPrimitive(pc.seal(body, what, requireNotNull(safes.getValue(id).keys) { "no keys for the goal" }))

    @Synchronized
    fun hear(told: LockedGoal) {
        val safe = safes.getOrPut(told.id, ::Safe)
        told.cards?.let { all ->
            safe.cards =
                all.mapValues { (account, cards) ->
                    cards.mapNotNull { orLog("A PC of $account") { PcCard.check(account, it, chat) } }
                }
        }
        safe.unread.keys.retainAll(told.members.keys)
        told.members.forEach { (account, member) -> member.report?.let { safe.unread[account] = it } }
        if (told.ring != null && told.ring != safe.ring) openRing(safe, told) else renew(safe, told)
        val wanted = safe.wanted ?: return
        goals.hear(
            SharedGoal(
                told.id,
                told.maker,
                wanted.counts,
                told.started,
                told.state,
                wanted.items,
                told.members.mapValues { (account, member) ->
                    GoalMember(member.state, readReport(safe, told.id, account))
                },
            ),
        )
        lockFor(safe, told, wanted)?.let { goals.say(told.id, "keys", it) }
    }

    /** Somebody in the goal must have locked it, else the server could give me a key that it knows itself. */
    private fun openRing(safe: Safe, told: LockedGoal) {
        val opened = pc.openMine(requireNotNull(told.ring), ringOf(told.id, pc.pc))
        val (round, text) = Messages.ring(Messages.parse(opened.body))
        require(round == told.round.toLong()) { "keys of another round" }
        val keys = GoalKeys.read(text)
        val wanted = newest(safe, told, keys)
        require(wanted.who.any { account -> safe.signed(account, opened) }) { "keys from a stranger" }
        safe.keys = keys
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
        require(safe.signed(told.maker, opened)) { "a goal that its maker did not sign" }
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
            val opened = PcKeys.open(text, reportOf(id, account), keys)
            require(safe.signed(account, opened)) { "a report that its member did not sign" }
            Messages.report(Messages.parse(opened.body)).also { safe.unread -= account }
        }
    }

    /** The keys for who has none yet, or new ones for all when somebody left, and when the server went back to older ones. */
    private fun lockFor(safe: Safe, told: LockedGoal, wanted: Wanted): JsonObject? {
        if (told.state != GoalMembership.JOINED || safe.round < told.round) return null
        val old = safe.keys ?: return null
        val cards = safe.cards.filterKeys { it in wanted.who && told.members[it]?.state != GoalMembership.LEFT }
        val isOver = told.round < safe.round || told.ringed.keys.any { it !in cards }
        val isNew = isOver || told.round == 0
        val keys = if (isOver) old.next() else old
        val round = if (isNew) told.round + 1 else told.round
        val body = Messages.ring(round, keys.text())
        val rings = cards.values
            .flatten()
            .filter { isNew || it.pc !in told.ringed[it.account].orEmpty() }
            .mapNotNull { card ->
                orLog("A key of a PC") { pc.sealFor(card.pc, "$body", ringOf(told.id, card.pc)) }?.let { card to it }
            }
        return if (rings.isEmpty()) null else Messages.keys(round, rings)
    }

    /** The goals that there are, and those that the server has not heard of yet. */
    @Synchronized
    fun keepOnly(ids: Collection<String>) {
        safes.keys.retainAll { it in ids || goals.isAsking(it) }
        goals.keepOnly(ids)
    }

    @Synchronized
    fun ended(id: String) {
        safes -= id
        goals.ended(id)
    }

    private fun <T> orLog(what: String, read: () -> T): T? = try {
        read()
    } catch (e: IllegalArgumentException) {
        log("$what is left out: ${e.message.orEmpty()}")
        null
    }

    private companion object {
        fun wantedOf(goal: String) = "wanted $goal"

        fun reportOf(goal: String, account: String) = "report $goal $account"

        fun ringOf(goal: String, pc: String) = "ring $goal $pc"
    }
}
