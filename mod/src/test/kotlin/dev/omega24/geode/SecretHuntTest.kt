package dev.omega24.geode

import dev.omega24.geode.data.Hop
import dev.omega24.geode.module.dungeons.Mark
import dev.omega24.geode.module.dungeons.RoomSecrets
import dev.omega24.geode.module.dungeons.SecretHunt
import net.minecraft.core.BlockPos
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

/** Which secret is next and what is left to do for it, whoever does it. */
class SecretHuntTest {
    private val from = BlockPos(0, 69, 0)

    private fun hunt(order: List<Int>, vararg marks: String) = SecretHunt(
        RoomSecrets(marks.map(RoomSecrets::mark), order),
    )

    private val room get() = hunt(
        listOf(3, 1),
        "1/2 superboom 10 70 10",
        "1 lever 12 70 10",
        "1 chest 14 70 10",
        "2 item 10 70 14",
        "3 bat 30 75 30",
        "4 wither 2 70 2",
    )

    private fun SecretHunt.mark(at: BlockPos): Mark = secrets.marks.first { it.at == at }

    private fun SecretHunt.row() = next(from)?.let { number ->
        "$number: " + steps(number).joinToString(" > ") { (place, mark) -> "$place ${mark.task.word}" }
    } ?: "nothing"

    private val wall = BlockPos(10, 70, 10)
    private val lever = BlockPos(12, 70, 10)

    private val happens = mapOf<String, SecretHunt.() -> List<Int>>(
        "far bat" to { died(BlockPos(0, 75, 0)) },
        "bat" to { died(BlockPos(25, 75, 25)) },
        "wall" to { look(mark(wall), isGone = true, isOn = false) },
        "lever on" to { look(mark(lever), isGone = false, isOn = true) },
        "lever off" to { look(mark(lever), isGone = false, isOn = false) },
        "chest" to { opened(BlockPos(14, 70, 10)) },
        "skull" to { used(BlockPos(2, 70, 2)) },
        "item" to { picked(BlockPos(11, 70, 15)) },
    )

    /** What happens one after the other, and what is then to do. */
    @TestFactory
    fun `what is done goes, and the next is that of the recorded order and then the nearest`() = table(
        "" gives "3: 1 Kill bat, taken []",
        "far bat" gives "3: 1 Kill bat, taken []",
        "bat" gives "1: 1 Blow up > 2 Lever > 3 Chest, taken [3]",
        "bat, wall" gives "1: 2 Lever > 3 Chest, taken [3]",
        "bat, lever on, lever on" gives "1: 1 Blow up > 2 Lever > 3 Chest, taken [3]",
        "bat, lever on, lever off" gives "1: 1 Blow up > 3 Chest, taken [3]",
        "bat, chest" gives "4: 1 Click skull, taken [3, 1]",
        "bat, chest, skull" gives "2: 1 Blow up > 2 Grab item, taken [3, 1, 4]",
        "bat, chest, skull, item" gives "nothing, taken [3, 1, 4, 2]",
    ) { all ->
        val hunt = room
        val taken = all.split(", ").filter(String::isNotEmpty).flatMap { happens.getValue(it)(hunt) }
        "${hunt.row()}, taken $taken"
    }

    @Test
    fun `a secret without a way comes last, until something changes`() {
        val hunt = room
        assertEquals(3, hunt.next(from))
        hunt.block(3, Hop.ETHERWARP)
        assertEquals(1, hunt.next(from))
        for (number in listOf(1, 4, 2)) hunt.block(number, null)
        assertEquals(3, hunt.next(from))
        assertEquals(Hop.ETHERWARP, hunt.needs(3))
        assertEquals(emptyList(), hunt.used(lever))
        assertEquals(1, hunt.apply { block(3, null) }.next(from))
    }

    @Test
    fun `a chest opens one secret once, and a click on it none`() {
        val hunt = room
        val chest = BlockPos(14, 70, 10)
        assertEquals(emptyList(), hunt.used(chest))
        assertEquals(listOf(1), hunt.opened(chest))
        assertEquals(emptyList(), hunt.opened(chest))
        assertEquals(listOf(2, 3, 4), hunt.open)
    }

    @Test
    fun `each stored secret ends with one thing to take`() {
        val wrong = RoomSecrets.all.flatMap { (id, room) ->
            room.numbers.filter { it !in 1..10 || (room.order - room.numbers).isNotEmpty() }.map { "$id $it" }
        }
        assertEquals(emptyList(), wrong)
        assertEquals(401, RoomSecrets.all.values.sumOf { it.numbers.size })
    }
}
