package dev.omega24.geode.test

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Location
import dev.omega24.geode.game.Party
import io.netty.buffer.Unpooled
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.hypixel.data.region.Environment
import net.hypixel.data.type.GameType
import net.hypixel.data.type.ServerType
import net.hypixel.modapi.HypixelModAPI
import net.hypixel.modapi.HypixelModAPIImplementation
import net.hypixel.modapi.error.BuiltinErrorReason
import net.hypixel.modapi.fabric.payload.ClientboundHypixelPayload
import net.hypixel.modapi.packet.HypixelPacket
import net.hypixel.modapi.packet.impl.clientbound.ClientboundHelloPacket
import net.hypixel.modapi.packet.impl.clientbound.ClientboundPartyInfoPacket
import net.hypixel.modapi.packet.impl.clientbound.ClientboundPartyInfoPacket.PartyMember
import net.hypixel.modapi.packet.impl.clientbound.ClientboundPartyInfoPacket.PartyRole
import net.hypixel.modapi.packet.impl.clientbound.event.ClientboundLocationPacket
import net.hypixel.modapi.packet.impl.serverbound.ServerboundPartyInfoPacket
import net.hypixel.modapi.packet.impl.serverbound.ServerboundRegisterPacket
import net.hypixel.modapi.serializer.PacketSerializer
import net.minecraft.client.Minecraft
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.Identifier
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/**
 * What Hypixel sends by its Mod API, byte by byte, so the library reads it as it would there. It goes to the game and not
 * through the server of the test, as the library can only read these packets.
 */
class HypixelPackets(private val context: ClientGameTestContext) {
    fun hello() = answer(ClientboundHelloPacket(Environment.PRODUCTION))

    fun place(mode: String, map: String, game: ServerType = GameType.SKYBLOCK) =
        answer(ClientboundLocationPacket("mini77XY", game, null, mode, map))

    fun party(roles: Map<UUID, PartyRole>) = answer(
        ClientboundPartyInfoPacket(2, roles.isNotEmpty(), roles.mapValues { PartyMember(it.key, it.value) }),
    )

    fun error(id: String) = send(id) {
        it.writeBoolean(false)
        it.writeVarInt(BuiltinErrorReason.RATE_LIMITED.id)
    }

    private fun answer(packet: HypixelPacket) = send(packet.identifier) {
        it.writeBoolean(true)
        packet.write(it)
    }

    private fun send(id: String, write: (PacketSerializer) -> Unit) {
        val type = CustomPacketPayload.Type<ClientboundHypixelPayload>(Identifier.parse(id))
        val bytes = Unpooled.buffer().also { write(PacketSerializer(it)) }
        val packet = ClientboundCustomPayloadPacket(ClientboundHypixelPayload.buildCodec(type).decode(bytes))
        context.on { it.connection!!.handleCustomPayload(packet) }
        context.settle()
    }
}

/** Keeps what goes to Hypixel, as the server of the test cannot read it. Whether it would go out says the library. */
private class Sent(private val library: HypixelModAPIImplementation) : HypixelModAPIImplementation by library {
    val packets = CopyOnWriteArrayList<HypixelPacket>()

    override fun sendPacket(packet: HypixelPacket) = isConnectedToHypixel && packets.add(packet)
}

/** Hypixel says where you are and who is in your party; while it says nothing, the tab list and the chat do. */
class ModApiTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        val way = HypixelModAPI::class.java.getDeclaredField("modImplementation").apply { isAccessible = true }
        val library = way.get(HypixelModAPI.getInstance()) as HypixelModAPIImplementation
        val sent = Sent(library)
        way.set(HypixelModAPI.getInstance(), sent)
        try {
            play(context, sent)
        } finally {
            way.set(HypixelModAPI.getInstance(), library)
        }
    }

    private fun play(context: ClientGameTestContext, sent: Sent) =
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            val hypixel = HypixelPackets(context)
            fake.sidebar(" §7⏣ §bJungle Temple", PURSE)
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows", " Server: §8m12AB")
            fake.chat("§eYou left the party.")
            context.settle()
            check(sent.packets.isEmpty()) { "${sent.packets} to a server that is not Hypixel" }
            place(context, hypixel, fake)
            party(context, hypixel, fake, sent)
        }

    private fun place(context: ClientGameTestContext, hypixel: HypixelPackets, fake: FakeSkyBlock) {
        val seen = ArrayList<Location>()
        val scope = Scope("mod api test")
        context.on { with(scope) { Boards.placeChanged.listen { seen += it } } }

        fun stands(island: String, lobby: String) {
            val now = context.on { Boards.place to Boards.lobby }
            check(now == Location(island, "Jungle Temple") to lobby) { "the place is $now" }
        }
        stands("Crystal Hollows", "m12AB")
        hypixel.error("hyevent:location")
        stands("Crystal Hollows", "m12AB")
        hypixel.place("crystal_hollows", "Crystal Hollows")
        stands("Crystal Hollows", "mini77XY")
        fake.tab()
        stands("Crystal Hollows", "mini77XY")
        check(seen.isEmpty()) { "the place went to and fro: $seen" }
        hypixel.place("mining_3", "Dwarven Mines")
        fake.tab("§b§lInfo", "Area: §bCrystal Hollows", " Server: §8m12AB")
        stands("Dwarven Mines", "mini77XY")
        check(seen.size == 1) { "the place went to and fro: $seen" }
        hypixel.place("eight_one", "Lighthouse", GameType.BEDWARS)
        stands("", "mini77XY")
        context.on { scope.stop() }
    }

    private fun party(
        context: ClientGameTestContext,
        hypixel: HypixelPackets,
        fake: FakeSkyBlock,
        sent: Sent,
    ) {
        fun asked() = sent.packets.count { it is ServerboundPartyInfoPacket }

        fun isAsked(times: Int, why: String) {
            waitFor(context, { "$why: ${asked()} questions, not $times" }) { asked() == times }
            val over = Dates.now() + PAUSE
            waitFor(context, { "the clock stands still" }) { Dates.now() > over }
            check(asked() == times) { "$why: ${asked()} questions, not $times" }
        }

        fun stands(names: Set<String>, canLead: Boolean) {
            val now = context.on { Party.names.toSet() to Party.canLead }
            check(now == names to canLead) { "the party is $now" }
        }
        hypixel.hello()
        isAsked(1, "after the hello")
        check(sent.packets.any { it is ServerboundRegisterPacket }) { "nobody asked for the place: ${sent.packets}" }
        val me = context.on { Minecraft.getInstance().user.profileId }
        val away = UUID(7, 7)
        fake.chat("§b[MVP§c+§b] Party_Friend §ejoined the party.")
        hypixel.party(mapOf(me to PartyRole.LEADER, away to PartyRole.MEMBER))
        stands(setOf("Party_Friend"), true)
        isAsked(2, "after a line about the party")
        repeat(5) { fake.chat("§9Party §8> §b[MVP§c+§b] Party_Friend§f: hello") }
        isAsked(2, "after talk")
        hypixel.party(mapOf(me to PartyRole.MEMBER, away to PartyRole.LEADER))
        stands(setOf("Party_Friend"), false)
        hypixel.error("hypixel:party_info")
        stands(setOf("Party_Friend"), false)
        repeat(3) { fake.chat("§b[MVP§c+§b] Friend_$it §ejoined the party.") }
        isAsked(4, "after three lines at once")
        hypixel.party(emptyMap())
        stands(emptySet(), true)
    }

    private companion object {
        /** Longer than Geode waits between two questions. */
        const val PAUSE = 6_000L
    }
}
