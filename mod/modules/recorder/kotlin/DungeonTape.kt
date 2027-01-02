package dev.omega24.geode.module.recorder

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import dev.omega24.geode.core.Dates
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket
import java.util.Base64

/**
 * What a test needs to play a run of the Catacombs again: the colours of the map that you hold, where you stood, and
 * the blocks around you there. The marks on the map come without the names that can be on them.
 */
class DungeonTape(private val tape: Tape) {
    private val seen = HashSet<Long>()
    private var markedAt = 0L
    private var stood = BlockPos.ZERO

    fun leave() {
        seen.clear()
    }

    fun map(packet: ClientboundMapItemDataPacket) {
        val patch = packet.colorPatch().orElse(null)
        val now = Dates.now()
        if (patch == null && now - markedAt < OFTEN) return
        markedAt = now
        val marks = packet.decorations().orElse(emptyList()).map {
            "${it.type().registeredName} ${it.x()} ${it.y()} ${it.rot()}"
        }
        tape.write("map") {
            addProperty("id", packet.mapId().id())
            if (patch != null) {
                add("at", numbers(patch.startX(), patch.startY(), patch.width(), patch.height()))
                addProperty("colors", Base64.getEncoder().encodeToString(patch.mapColors()))
            }
            add("marks", JsonArray().also { out -> marks.forEach(out::add) })
        }
    }

    /** A new box comes only after half of its width, so that those of a room overlap. */
    fun tick(game: Minecraft) {
        val player = game.player ?: return
        val level = game.level ?: return
        val at = player.blockPosition()
        if (at != stood) {
            stood = at
            tape.write("at") { add("at", numbers(at.x, at.y, at.z)) }
        }
        if (!seen.add(BlockPos.asLong(at.x.floorDiv(REACH), at.y.floorDiv(REACH), at.z.floorDiv(REACH)))) return
        val box = box(at) { BuiltInRegistries.BLOCK.getKey(level.getBlockState(it).block).path }
        tape.write("blocks") { box.entrySet().forEach { (key, value) -> add(key, value) } }
    }

    companion object {
        private const val OFTEN = 500L
        const val REACH = 5

        /** The names of the blocks, and a letter for each place: x goes first, then z, then y, all from the lowest. */
        fun box(middle: BlockPos, name: (BlockPos) -> String): JsonObject {
            val names = LinkedHashMap<String, Int>()
            val letters = StringBuilder()
            for (y in -REACH..REACH) {
                for (z in -REACH..REACH) {
                    for (x in -REACH..REACH) {
                        letters.append('0' + names.getOrPut(name(middle.offset(x, y, z))) { names.size })
                    }
                }
            }
            return JsonObject().apply {
                add("from", numbers(middle.x - REACH, middle.y - REACH, middle.z - REACH))
                add("names", JsonArray().also { out -> names.keys.forEach(out::add) })
                addProperty("blocks", letters.toString())
            }
        }

        private fun numbers(vararg all: Int) = JsonArray().also { out -> all.forEach { out.add(it) } }
    }
}
