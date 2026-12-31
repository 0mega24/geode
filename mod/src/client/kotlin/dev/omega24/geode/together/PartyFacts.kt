package dev.omega24.geode.together

/** Where I am and whom I name, both as Hypixel says it: its name for the server, and the accounts of the party. */
data class PartyRun(val server: String, val party: Set<String>)

/** One message to the server. Without facts it says only where I am and whom I name. */
data class Say(val run: PartyRun, val facts: List<Fact>)

/**
 * What is done in this run, in two lists: what I [saw] and what I was told. So a wrong or dishonest member can be
 * switched off, and my own list stays right. The threads of the [ServerConnection] write here while the game reads.
 */
class PartyFacts(private val me: String) {
    private val own = LinkedHashMap<Fact, Int>()
    private val others = HashMap<String, HashMap<Fact, Int>>()
    private val unsaid = LinkedHashSet<Fact>()
    private val off = HashSet<String>()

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
        val now = run ?: return
        if (told.server != now.server) return
        if (told.from != me && told.from !in now.party) return
        val list = others.getOrPut(told.from, ::HashMap)
        told.facts.filter { it.isKnown }.forEach { list.raise(it) }
    }

    /** The highest that I or a member said, 0 when nobody did. The value of [fact] itself does not matter. */
    @Synchronized
    fun value(fact: Fact): Int {
        val told = others.filterKeys { it !in off }.values.maxOfOrNull { it[fact.place] ?: 0 } ?: 0
        return maxOf(own[fact.place] ?: 0, told)
    }

    @Synchronized
    fun believe(member: String, yes: Boolean) {
        if (yes) off -= member else off += member
    }

    /** The server may have started anew and know nothing. */
    @Synchronized
    fun sayAllAgain() {
        unsaid += own.keys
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
}
