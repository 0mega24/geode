package dev.omega24.geode.game

import dev.omega24.geode.core.Signal
import net.minecraft.network.protocol.Packet

/**
 * From the kind of a packet to who reads it: one look-up for each packet, and no work for one that nobody reads.
 * On the main thread, after the game used it. Only to read.
 */
object Feed {
    private val kinds = LinkedHashMap<Class<*>, Signal<*>>()
    private val readers = HashMap<Class<*>, Array<Signal<Packet<*>>>>()

    /** All packets of this kind, also when the game has several classes for it. */
    inline fun <reified P : Packet<*>> of() = of(P::class.java)

    @Suppress("UNCHECKED_CAST")
    fun <P : Packet<*>> of(kind: Class<P>) = kinds.getOrPut(kind) {
        readers.clear()
        Signal<P>()
    } as Signal<P>

    fun send(packet: Packet<*>) {
        for (reader in readers[packet.javaClass] ?: find(packet)) reader.send(packet)
    }

    @Suppress("UNCHECKED_CAST")
    private fun find(packet: Packet<*>) = kinds
        .filterKeys { it.isInstance(packet) }
        .map { it.value as Signal<Packet<*>> }
        .toTypedArray()
        .also { readers[packet.javaClass] = it }
}
