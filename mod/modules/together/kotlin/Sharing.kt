package dev.omega24.geode.module.together

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.log
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.together.GoalMembership
import dev.omega24.geode.together.LockedGoals
import dev.omega24.geode.together.PartyRun
import dev.omega24.geode.together.PcKeys
import dev.omega24.geode.together.QuietLog
import dev.omega24.geode.together.ServerConnection
import dev.omega24.geode.together.SharedGoals
import dev.omega24.geode.together.Signed
import net.hypixel.data.type.GameType
import net.hypixel.modapi.packet.impl.clientbound.event.ClientboundLocationPacket
import java.net.URI

/** What you share, and with whom. Nobody gives nothing, and takes nothing either. */
data class Choices(val hasSecrets: Boolean, val hasPings: Boolean, val hasGoals: Boolean) {
    /** Only then the server hears who is in your party. */
    val tellsParty get() = hasSecrets || hasPings
    val isNothing get() = !tellsParty && !hasGoals
}

/** Null outside of SkyBlock. Between two servers nothing is told, and the line need not end for that. */
fun runAt(told: ClientboundLocationPacket, party: Set<String>) =
    PartyRun(told.serverName, party).takeIf { told.serverType.orElse(null) == GameType.SKYBLOCK }

/** All that runs with one [server] between your yes and the stop. */
class Sharing(val server: URI, private val kept: Kept, mojang: Mojang, val choices: Choices) : AutoCloseable {
    private val say = QuietLog(Dates::now) { log.info("Sharing: {}", it) }
    val goals = if (!choices.hasGoals) {
        null
    } else {
        SharedGoals(mojang.player.id, { SkyItems.catalog?.items?.containsKey(it) == true }, Dates::now, kept[GOALS])
    }
    private val locked = goals?.let {
        val keys = kept[KEYS]?.let(::PcKeys) ?: PcKeys().also { new -> kept.set(mapOf(KEYS to new.save())) }
        LockedGoals(it, keys, mojang.chatKey, Dates::now, say, kept[LOCKS])
    }
    val line =
        ServerConnection(server, mojang.player, Signed(kept.token, kept.behind), kept::keep, say, locked = locked)
    private val portions = Portions { id -> checkNotNull(SkyItems.catalog).raw(id) }
    private var savedAt = Dates.now()
    private var run: PartyRun? = null

    /** Only for a new place or party, as the line tries again then with a server that did not let you in. */
    fun enter(place: PartyRun?) {
        locked?.party = place?.party.orEmpty()
        val new = if (choices.tellsParty) place else place?.copy(party = emptySet())
        if (new == run) return
        run = new
        line.enter(new)
    }

    /** [name] as the game writes it. */
    fun gained(name: String, amount: Long) {
        val goals = goals ?: return
        val wanted = goals.all
            .filter { it.state == GoalMembership.JOINED }
            .flatMap { it.items.keys }
            .toSet()
        if (wanted.isEmpty()) return
        val item = SkyItems.catalog?.idOf(name) ?: return
        portions.of(item, amount, wanted).forEach(goals::gained)
    }

    fun tick() {
        if (Dates.now() - savedAt >= EVERY) save()
    }

    /** Both in one go, as a goal without its keys cannot be read. */
    private fun save() {
        savedAt = Dates.now()
        if (goals != null && locked != null) kept.set(mapOf(GOALS to goals.save(), LOCKS to locked.save()))
    }

    override fun close() {
        line.close()
        save()
    }

    private companion object {
        const val GOALS = "goals"
        const val LOCKS = "locks"
        const val KEYS = "keys"
        const val EVERY = 5_000L
    }
}
