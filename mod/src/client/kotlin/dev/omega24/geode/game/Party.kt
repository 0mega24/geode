package dev.omega24.geode.game

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.HypixelValues
import net.hypixel.modapi.HypixelModAPI
import net.hypixel.modapi.packet.impl.clientbound.ClientboundHelloPacket
import net.hypixel.modapi.packet.impl.clientbound.ClientboundPartyInfoPacket
import net.hypixel.modapi.packet.impl.serverbound.ServerboundPartyInfoPacket
import net.minecraft.client.Minecraft
import net.minecraft.client.User
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket
import java.util.UUID

/**
 * Who is in your party. Hypixel itself says it exactly, but without names; those come from the chat, and so does all of
 * it while Hypixel says nothing. The lines are from SkyHanni (LGPL-2.1), PartyApi.
 */
class Members(private val me: String) {
    private val list = LinkedHashSet<String>()
    val names: Set<String> get() = list

    /** False when it is known that another one leads; only the leader can warp and transfer. */
    var canLead = true
        private set

    /** The others by their accounts; only Hypixel says them. */
    var accounts = emptySet<UUID>()
        private set

    /** Accounts of the party that are in another lobby, where the game knows no name. */
    var away = emptySet<UUID>()
        private set

    /** What Hypixel says: all [others], and the names of who is [here]. Of the rest stays what the chat said. */
    fun correct(others: Set<UUID>, leads: Boolean, here: Map<UUID, String>) {
        canLead = leads
        accounts = others
        away = others - here.keys
        val known = others.mapNotNull(here::get)
        val said = list.filter { it !in here.values }.take(away.size)
        list.retainAll((known + said).toSet())
        list.addAll(known)
    }

    /** True when the line is news about the party. */
    fun read(line: String): Boolean {
        val text = line.trim()
        LEADER.firstNotNullOfOrNull { it.find(text) }?.let { canLead = NAME.find(it.groupValues[1])?.value == me }
        // First, as "Party Members: Name" looks like the words of somebody called Members.
        MANY.firstNotNullOfOrNull { it.find(text) }?.let { found ->
            found.groupValues[1].split(" ● ", ", ", " ●").forEach(::add)
            return true
        }
        PlayerChat.read(text)?.let {
            return it.channel == Channel.PARTY && add(it.name)
        }
        if (OVER.any { it.containsMatchIn(text) }) {
            canLead = true
            accounts = emptySet()
            away = emptySet()
            list.clear()
            return true
        }
        // A list of all of them comes in up to three lines behind this one.
        if (START.matches(text)) {
            list.clear()
            return true
        }
        val gone = GONE.firstNotNullOfOrNull { it.find(text) }?.also { remove(it.groupValues[1]) }
        val one = ONE.firstNotNullOfOrNull { it.find(text) }?.also { add(it.groupValues[1]) }
        return gone != null || one != null
    }

    /** False when nobody new came. */
    private fun add(name: String) =
        NAME
            .find(name.trim())
            ?.value
            ?.takeIf { it != me }
            ?.let(list::add) == true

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
    val accounts get() = members.accounts
    val canLead get() = members.canLead

    /** There is news that Hypixel was not asked about yet. */
    private var isDue = false
    private var mayAskAt = 0L

    /** Hypixel names no number, only an error for too many; Skysoft waits as long. */
    private const val PAUSE = 5_000L

    internal fun start(scope: Scope, me: User) = with(scope) {
        members = Members(me.name)
        Chats.heard.listen { if (members.read(it.plain)) isDue = true }
        GameEvents.world.listen { isDue = true }
        packet<ClientboundPlayerInfoUpdatePacket> { packet ->
            if (members.away.isNotEmpty() && packet.entries().any { it.profileId in members.away }) isDue = true
        }
        GameEvents.hypixel.listen {
            when (it) {
                is ClientboundHelloPacket -> isDue = true
                is ClientboundPartyInfoPacket -> if (it.isExpectedVersion) hear(it, me.profileId)
            }
        }
        GameEvents.tick.listen(::ask)
    }

    private fun hear(packet: ClientboundPartyInfoPacket, me: UUID) {
        val players = Minecraft
            .getInstance()
            .connection
            ?.onlinePlayers
            .orEmpty()
        val leader = packet.leader.orElse(me)
        members.correct(packet.members - me, leader == me, players.associate { it.profile.id to it.profile.name })
    }

    /** At once at the first news, and for all that follows soon after it once more. */
    private fun ask(game: Minecraft) {
        if (!isDue || game.player == null || Dates.now() < mayAskAt) return
        isDue = false
        if (HypixelModAPI.getInstance().sendPacket(ServerboundPartyInfoPacket())) mayAskAt = Dates.now() + PAUSE
    }
}
