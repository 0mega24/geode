package dev.omega24.geode.module.together

import dev.omega24.geode.core.Dates
import dev.omega24.geode.together.PartyRun
import net.hypixel.data.type.GameType
import net.hypixel.modapi.packet.ClientboundHypixelPacket
import net.hypixel.modapi.packet.impl.clientbound.ClientboundPartyInfoPacket
import net.hypixel.modapi.packet.impl.clientbound.event.ClientboundLocationPacket
import kotlin.jvm.optionals.getOrNull

/** Where I am and who is in my party, as Hypixel says it to mods. It tells each new place, but the party only when asked. */
class Place(private val me: String, private val now: () -> Long = Dates::now) {
    private var server: String? = null
    private var names = emptySet<String>()
    private var isOld = true
    private var askedAt = 0L

    /** The accounts of the others. */
    var party = emptySet<String>()
        private set

    /** Null outside of SkyBlock, and until Hypixel has said where you are. */
    val run get() = server?.let { PartyRun(it, party) }

    fun hear(packet: ClientboundHypixelPacket) {
        when (packet) {
            is ClientboundLocationPacket -> {
                server = packet.serverName.takeIf { packet.serverType.getOrNull() == GameType.SKYBLOCK }
                isOld = true
            }

            is ClientboundPartyInfoPacket -> {
                party = packet.members.map { "$it" }.toSet() - me
            }
        }
    }

    /** [chat] has the names that the chat told of: another one there is another party. [ask] says whether it was sent. */
    fun look(chat: Set<String>, ask: () -> Boolean) {
        if (chat != names) {
            names = chat.toSet()
            isOld = true
        }
        if (server == null || now() - askedAt < (if (isOld) SOON else LATE) || !ask()) return
        isOld = false
        askedAt = now()
    }

    fun leave() {
        server = null
        party = emptySet()
        isOld = true
    }

    private companion object {
        const val SOON = 5_000L

        /** For an answer that did not come, and a change that the chat did not tell. */
        const val LATE = 60_000L
    }
}
