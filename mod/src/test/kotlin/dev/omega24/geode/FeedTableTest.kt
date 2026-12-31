package dev.omega24.geode

import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.PacketListeners
import dev.omega24.geode.game.packet
import net.minecraft.network.PacketListener
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.PacketType
import kotlin.test.Test
import kotlin.test.assertEquals

class FeedTableTest {
    private abstract class Fake : Packet<PacketListener> {
        override fun type(): PacketType<out Packet<PacketListener>> = error("nobody asks")

        override fun handle(listener: PacketListener) = Unit
    }

    private open class Move : Fake()

    private class Turn : Move()

    private class New : Fake()

    @Test
    fun `each reader gets its kind, and one that fails stops nobody`() {
        val heard = ArrayList<String>()
        val errors = ArrayList<Throwable>()
        val bad = Scope("bad", onFail = errors::add)
        val good = Scope("good")
        with(bad) { packet<Move> { error("on purpose") } }
        with(good) { packet<Move> { heard += "move" } }
        PacketListeners.send(Turn())
        PacketListeners.send(New())
        with(good) { packet<Turn> { heard += "turn" } }
        PacketListeners.send(Turn())
        PacketListeners.send(Move())
        good.stop()
        PacketListeners.send(Move())
        assertEquals(listOf("move", "move", "turn", "move"), heard)
        assertEquals(4, errors.size)
    }
}
