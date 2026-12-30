package dev.omega24.geode.test

import io.netty.buffer.ByteBuf
import io.netty.buffer.Unpooled
import net.minecraft.network.ProtocolInfo
import net.minecraft.network.VarInt
import net.minecraft.network.protocol.PacketType
import net.minecraft.network.protocol.configuration.ConfigurationPacketTypes
import net.minecraft.network.protocol.configuration.ConfigurationProtocols
import net.minecraft.network.protocol.game.GamePacketTypes
import net.minecraft.network.protocol.game.GameProtocols
import net.minecraft.network.protocol.login.LoginPacketTypes
import net.minecraft.network.protocol.login.LoginProtocols
import java.io.DataInputStream
import java.io.EOFException
import java.nio.file.Path
import java.util.zip.ZipFile

/** One packet of a [Recording]: its millisecond, and its [bytes] with the number of its [kind] before them. */
class Piece(val time: Int, val kind: PacketType<*>, val bytes: ByteArray) {
    /** What stands behind the number of the kind. */
    fun body(): ByteBuf = Unpooled.wrappedBuffer(bytes).also(VarInt::read)
}

/** A file of ReplayMod: all packets that the server sent, from the first one of the login. */
class Recording(private val file: Path) {
    /** In order, until [each] says false. */
    fun pieces(each: (Piece) -> Boolean) = ZipFile(file.toFile()).use { zip ->
        val input = DataInputStream(zip.getInputStream(zip.getEntry(PACKETS)).buffered(BUFFER))
        var kinds = LOGIN
        try {
            do {
                val time = input.readInt()
                val bytes = ByteArray(input.readInt()).also(input::readFully)
                val id = VarInt.read(Unpooled.wrappedBuffer(bytes))
                val piece = Piece(time, kinds[id] ?: error("unknown packet $id"), bytes)
                kinds = after(piece.kind) ?: kinds
            } while (each(piece))
        } catch (_: EOFException) {
            // A recording ends without a mark.
        }
    }

    companion object {
        const val PACKETS = "recording.tmcpr"
        private const val BUFFER = 1 shl 16

        fun names(protocol: ProtocolInfo.DetailsProvider): Map<Int, PacketType<*>> = HashMap<Int, PacketType<*>>()
            .apply {
                protocol.details().listPackets { type, id -> put(id, type) }
            }

        private val LOGIN = names(LoginProtocols.CLIENTBOUND_TEMPLATE)
        private val CONFIGURATION = names(ConfigurationProtocols.CLIENTBOUND_TEMPLATE)
        val GAME = names(GameProtocols.CLIENTBOUND_TEMPLATE)

        /** The table of numbers that counts from the packet after this one, if it changes. */
        fun after(kind: PacketType<*>) = when (kind) {
            LoginPacketTypes.CLIENTBOUND_LOGIN_FINISHED,
            GamePacketTypes.CLIENTBOUND_START_CONFIGURATION,
            -> CONFIGURATION

            ConfigurationPacketTypes.CLIENTBOUND_FINISH_CONFIGURATION -> GAME

            else -> null
        }
    }
}
