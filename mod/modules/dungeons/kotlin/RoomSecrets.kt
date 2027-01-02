package dev.omega24.geode.module.dungeons

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import net.minecraft.core.BlockPos

/** What there is to do at a mark: its [word] in the row, and what it is called when its turn has come. */
enum class Task(act: String, thing: String = "", now: String? = null) {
    LEVER("Lever"),
    SUPERBOOM("Blow up"),
    KEY("Take", "skull"),
    PLACE("Place", "skull"),
    PLATE("Step on", "plate"),
    MUSHROOM("Click", "mushroom"),
    CHEST("Chest", now = "Open"),
    ITEM("Grab", "item"),
    BAT("Kill", "bat"),
    WITHER("Click", "skull"),
    ;

    val word = "$act $thing".trim()
    val now = now ?: word
}

/** A place of the stored room. [numbers] are the secrets that need it: a wall may have two behind it. */
class Mark(val numbers: Set<Int>, val task: Task, val at: BlockPos)

/** The secrets of a room. The last mark with a number is the secret itself. [order] may leave some out. */
class RoomSecrets(val marks: List<Mark>, val order: List<Int>) {
    val numbers = marks.flatMapTo(sortedSetOf()) { it.numbers }

    fun steps(number: Int) = marks.filter { number in it.numbers }

    companion object {
        private class Stored(val order: List<Int>, val marks: List<String>)

        /** By the name of the room's file. Made by `scripts/dungeon-secrets` from Skyblocker and SecretRoutes. */
        val all: Map<String, RoomSecrets> by lazy {
            val file = requireNotNull(RoomSecrets::class.java.getResourceAsStream("/assets/geode/dungeon/secrets.json"))
            file
                .reader()
                .use { Gson().fromJson(it, object : TypeToken<Map<String, Stored>>() {}) }
                .mapValues { (_, room) -> RoomSecrets(room.marks.map(::mark), room.order) }
        }

        /** As `1/2 superboom 20 68 7`. */
        fun mark(line: String): Mark {
            val (numbers, task, x, y, z) = line.split(' ')
            return Mark(
                numbers.split('/').mapTo(HashSet()) { it.toInt() },
                Task.valueOf(task.uppercase()),
                BlockPos(x.toInt(), y.toInt(), z.toInt()),
            )
        }
    }
}
