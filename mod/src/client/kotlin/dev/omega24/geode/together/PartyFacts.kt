package dev.omega24.geode.together

import dev.omega24.geode.core.Dates

/** Where I am and whom I name, both as Hypixel says it: its name for the server, and the accounts of the party. */
data class PartyRun(val server: String, val party: Set<String>)

/** What I have to say about this [run]. */
data class Say(val run: PartyRun, val facts: List<Fact>)

/** A block that somebody points at, and when that came, in milliseconds since 1970. */
data class Ping(val from: String, val x: Int, val y: Int, val z: Int, val at: Long)

/**
 * What is done in this run, in two lists: what I [saw] and what I was told. So a wrong or dishonest member can be
 * switched off, and my own list stays right. The threads of the [ServerConnection] write here while the game reads.
 *
 * A ping is no fact: it is over after two minutes. [now] is the date in milliseconds.
 */
class PartyFacts(private val me: String, private val now: () -> Long = Dates::now) {
    private val own = LinkedHashMap<Fact, Int>()
    private val others = HashMap<String, HashMap<Fact, Int>>()
    private val unsaid = LinkedHashSet<Fact>()
    private val off = HashSet<String>()
    private val told = ArrayDeque<Ping>()
    private val pointed = ArrayDeque<Ping>()

    @get:Synchronized
    var run: PartyRun? = null
        private set

    val saw: Map<Fact, Int> @Synchronized get() = own.toMap()

    /** Another server of Hypixel is another run, and nothing of the old one gets into it. */
    @Synchronized
    fun enter(next: PartyRun?) {
        if (next?.server != run?.server) {
            own.clear()
            others.clear()
            unsaid.clear()
            told.clear()
            pointed.clear()
        }
        run = next
    }

    /** False for what is no news or stands in no table; then there is nothing to say. */
    @Synchronized
    fun see(fact: Fact): Boolean {
        val news = run != null && fact.isKnown && own.raise(fact)
        if (news) unsaid += fact.place
        return news
    }

    /** Takes it only from the party and for this run. What I said before my game started anew comes back this way too. */
    @Synchronized
    fun take(told: Told) {
        if (!isHere(told.server, told.from)) return
        val list = others.getOrPut(told.from, ::HashMap)
        told.facts.filter { it.isKnown }.forEach { list.raise(it) }
    }

    private fun isHere(server: String, from: String) =
        run?.let { server == it.server && (from == me || from in it.party) } == true

    /** Shows a block to the party. Who is not there now does not hear of it. */
    @Synchronized
    fun point(x: Int, y: Int, z: Int) {
        if (run == null) return
        val ping = Ping(me, x, y, z, now())
        pointed += ping
        keep(ping)
    }

    @Synchronized
    fun take(server: String, ping: Ping) {
        if (isHere(server, ping.from)) keep(ping.copy(at = now()))
    }

    private fun keep(ping: Ping) {
        told += ping
        if (told.count { it.from == ping.from } > MOST_PINGS) told.remove(told.first { it.from == ping.from })
    }

    /** What the party points at now, the newest last. */
    val pings: List<Ping>
        @Synchronized get() = told.filter { it.from !in off && now() - it.at < PING_LASTS }

    @Synchronized
    fun nextPing(): Ping? = pointed.removeFirstOrNull()

    /** The highest that I or a member said, 0 when nobody did. The value of [fact] itself does not matter. */
    @Synchronized
    fun value(fact: Fact): Int {
        val told = others.filterKeys { it !in off }.values.maxOfOrNull { it[fact.place] ?: 0 } ?: 0
        return maxOf(own[fact.place] ?: 0, told)
    }

    /** How many different ones of this [kind] are done by all together. */
    @Synchronized
    fun count(kind: String) = (others.filterKeys { it !in off }.values.flatMap { it.keys } + own.keys)
        .filter { it.kind == kind }
        .distinct()
        .size

    @Synchronized
    fun believes(member: String) = member !in off

    @Synchronized
    fun believe(member: String, yes: Boolean) {
        if (yes) off -= member else off += member
    }

    /** The server may have started anew and know nothing. What I pointed at without a line is over. */
    @Synchronized
    fun sayAllAgain() {
        unsaid += own.keys
        pointed.clear()
    }

    @Synchronized
    fun next(
        most: Int,
    ): Say? = run?.let { now -> Say(now, unsaid.take(most).map { it.copy(value = own.getValue(it)) }) }

    /** One that grew on the way stays unsaid, and so does the same one in another run. */
    @Synchronized
    fun said(say: Say) {
        if (say.run.server == run?.server) say.facts.forEach { if (own[it.place] == it.value) unsaid -= it.place }
    }

    private fun MutableMap<Fact, Int>.raise(fact: Fact): Boolean {
        val news = fact.value > (this[fact.place] ?: 0)
        if (news) this[fact.place] = fact.value
        return news
    }

    private val Fact.place get() = copy(value = 0)

    private companion object {
        const val PING_LASTS = 2 * 60 * 1000L

        /** Of one player. */
        const val MOST_PINGS = 3
    }
}
