package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.HypixelValues

/** Who is in your party, as the chat tells it. The lines are from SkyHanni (LGPL-2.1), PartyApi. */
class Members(private val me: String) {
    private val list = LinkedHashSet<String>()
    val names: Set<String> get() = list

    private var leader: String? = null

    /** False when it is known that another one leads; only the leader can warp and transfer. */
    val canLead get() = leader == null || leader == me

    fun read(line: String) {
        val text = line.trim()
        LEADER.firstNotNullOfOrNull { it.find(text) }?.let { leader = NAME.find(it.groupValues[1])?.value }
        // First, as "Party Members: Name" looks like the words of somebody called Members.
        MANY.firstNotNullOfOrNull { it.find(text) }?.let { found ->
            found.groupValues[1].split(" ● ", ", ", " ●").forEach(::add)
            return
        }
        PlayerChat.read(text)?.let {
            if (it.channel == Channel.PARTY) add(it.name)
            return
        }
        if (OVER.any { it.containsMatchIn(text) }) {
            leader = null
            return list.clear()
        }
        // A list of all of them comes in up to three lines behind this one.
        if (START.matches(text)) return list.clear()
        GONE.firstNotNullOfOrNull { it.find(text) }?.let { return remove(it.groupValues[1]) }
        ONE.firstNotNullOfOrNull { it.find(text) }?.let { add(it.groupValues[1]) }
    }

    private fun add(name: String) {
        NAME
            .find(name.trim())
            ?.value
            ?.takeIf { it != me }
            ?.let(list::add)
    }

    private fun remove(name: String) {
        NAME.find(name.trim())?.value?.let(list::remove)
    }

    private companion object {
        val NAME = Regex("""\w{2,16}$""")
        val START by HypixelValues.pattern("party.list_starts")
        val LEADER by HypixelValues.patterns("party.leader")
        val OVER by HypixelValues.patterns("party.over")
        val GONE by HypixelValues.patterns("party.left")
        val MANY by HypixelValues.patterns("party.members")
        val ONE by HypixelValues.patterns("party.joined")
    }
}

object Party {
    private lateinit var members: Members
    val names: Set<String> get() = members.names
    val canLead get() = members.canLead

    internal fun start(scope: Scope, me: String) = with(scope) {
        members = Members(me)
        Chats.heard.listen { members.read(it.plain) }
    }
}
