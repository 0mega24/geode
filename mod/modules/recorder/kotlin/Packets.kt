package dev.omega24.geode.module.recorder

import com.google.gson.JsonObject
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Privacy
import net.minecraft.core.BlockPos
import net.minecraft.core.Holder
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.Packet
import net.minecraft.world.phys.Vec3
import java.lang.reflect.Modifier

/** How many packets of each kind come in a minute, and a few of each to see what is in them. */
class Packets(private val tape: Tape, private val privacy: Privacy) {
    private val counts = HashMap<Class<*>, Int>()
    private val fields = HashMap<Class<*>, List<java.lang.reflect.Field>>()
    private var ticks = 0

    fun read(packet: Packet<*>) {
        val type = packet.javaClass
        counts.merge(type, 1, Int::plus)
        val name = name(type)
        if (PEOPLE.containsMatchIn(name) || !tape.wants("packet", "$name ${Boards.place.area}", 3)) return
        val values = values(packet)
        if (values.size() == 0) return
        tape.write("packet") {
            addProperty("type", name)
            addProperty("area", Boards.place.area)
            add("values", values)
        }
    }

    fun tick() {
        if (++ticks % MINUTE == 0) flush()
    }

    fun flush() {
        if (counts.isEmpty()) return
        val all = counts.entries.sortedByDescending { it.value }.map { name(it.key) to it.value }
        counts.clear()
        tape.write("packets") {
            addProperty("area", Boards.place.area)
            add("counts", JsonObject().apply { all.forEach { (name, n) -> addProperty(name, n) } })
        }
    }

    /** Inner classes too, such as those for a move and for a turn. */
    private fun name(type: Class<*>) = type.name.substringAfterLast('.').removePrefix("Clientbound")

    /** Only what is short and says something by itself. */
    private fun values(packet: Packet<*>) = JsonObject().apply {
        for (field in fields.getOrPut(packet.javaClass) { fields(packet.javaClass) }) {
            val text = when (val value = field.get(packet)) {
                is Number, is Boolean, is Enum<*> -> "$value"
                is String -> privacy.hide(value)
                is Component -> privacy.hide(value.string)
                is BlockPos -> value.toShortString()
                is Vec3 -> "%.2f, %.2f, %.2f".format(value.x, value.y, value.z)
                is Holder<*> -> value.registeredName
                is Collection<*> -> "${value.size} entries"
                else -> continue
            }
            addProperty(field.name, text.take(LONGEST))
        }
    }

    private fun fields(type: Class<*>): List<java.lang.reflect.Field> = generateSequence(type) { it.superclass }
        .flatMap { it.declaredFields.asSequence() }
        .filter { !Modifier.isStatic(it.modifiers) && it.trySetAccessible() }
        .toList()

    private companion object {
        const val MINUTE = 20 * 60
        const val LONGEST = 200

        /** What is about other people, or about how you got onto the server. These are only counted. */
        val PEOPLE =
            Regex("Player(Info|Chat)|DisguisedChat|SystemChat|Team|Login|Cookie|Transfer|CustomPayload|ResourcePack")
    }
}
