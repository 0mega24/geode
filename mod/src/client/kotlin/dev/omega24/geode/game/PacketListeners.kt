package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Signal
import net.minecraft.network.protocol.Packet

/**
 * From the kind of a packet to who reads it: one look-up for each packet, and no work for one that nobody reads.
 * On the main thread, after the game used it. Only to read.
 */
object PacketListeners {
    private val kinds = LinkedHashMap<Class<*>, Signal<Packet<*>>>()
    private val readers = HashMap<Class<*>, Array<Signal<Packet<*>>>>()

    fun listen(scope: Scope, kind: Class<*>, run: (Packet<*>) -> Unit) {
        val signal = kinds.getOrPut(kind) {
            readers.clear()
            Signal()
        }
        signal.listen(scope, run)
    }

    fun send(packet: Packet<*>) {
        for (reader in readers[packet.javaClass] ?: find(packet)) reader.send(packet)
    }

    private fun find(packet: Packet<*>) = kinds
        .filterKeys { it.isInstance(packet) }
        .values
        .toTypedArray()
        .also { readers[packet.javaClass] = it }
}

/** All packets of the kind [P], also when the game has several classes for it. */
inline fun <reified P : Packet<*>> Scope.packet(crossinline run: (P) -> Unit) =
    PacketListeners.listen(this, P::class.java) { run(it as P) }
