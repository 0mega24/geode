package dev.omega24.geode

import dev.omega24.geode.module.chests.Chests
import dev.omega24.geode.module.chests.Lock
import dev.omega24.geode.module.highlights.Corpses
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What is yours of the things in the mines, and what is done. */
class FindsTest {
    /** `c1` is chest 1, `f` is the line that only you get; the number behind it is the time. */
    @TestFactory
    fun `a chest is yours when the game says so in the same moment`() = table(
        "c1 0" gives emptyList(),
        "f 0, c1 100" gives listOf(1),
        "c1 0, f 100" gives listOf(1),
        "f 0, c1 100, c2 300" gives listOf(1),
        "f 0, c1 100, f 120, c2 300" gives listOf(1, 2),
        "f 0, f 0, c1 50, c2 50" gives listOf(1, 2),
        "c1 0, c2 0, f 50, f 50" gives listOf(2, 1),
        "c1 0, f 1100" gives emptyList(),
        "f 0, c1 1100" gives emptyList(),
        "c1 0, f 100, f 2000, c2 2100" gives listOf(1, 2),
    ) { story ->
        val chests = Chests()
        for (part in story.split(", ")) {
            val (what, time) = part.split(' ')
            val now = 100_000 + time.toLong()
            if (what == "f") chests.found(now) else chests.came(BlockPos(what.drop(1).toInt(), 0, 0), now)
        }
        chests.ends.keys.map { it.x }
    }

    @Test
    fun `the spot of a lock is the middle of its sparks`() {
        val lock = Lock()
        val chest = BlockPos(0, 0, 0)
        assertNull(lock.spot(chest, 0))
        for (x in listOf(0.2, 0.4, 9.0)) lock.spark(Vec3(x, 0.5, 0.0), 0)
        assertEquals(0.3, lock.spot(chest, 100)!!.x, 1e-9)
        assertNull(lock.spot(chest, 300))
        repeat(3) { lock.turned() }
        assertEquals("", lock.turns)
        lock.opened()
        lock.turned()
        assertEquals("1/3", lock.turns)
    }

    @Test
    fun `a corpse keeps its mark until you open it`() {
        val corpses = Corpses()
        val near = BlockPos(5, 0, 0)
        val far = BlockPos(50, 0, 0)

        fun look(at: BlockPos, helmet: String, isInSight: Boolean) = corpses.look(at, helmet, isInSight, 0)

        fun marks() = corpses.marks.map { "${it.name} ${it.at.x}" }.toSet()
        look(near, "LAPIS_ARMOR_HELMET", false)
        assertEquals(emptySet(), marks())
        look(near, "LAPIS_ARMOR_HELMET", true)
        look(near, "LAPIS_ARMOR_HELMET", false)
        look(far, "LAPIS_ARMOR_HELMET", true)
        look(BlockPos(1, 0, 0), "MINERAL_HELMET", true)
        assertEquals(setOf("Lapis corpse 5", "Lapis corpse 50", "Tungsten corpse 1"), marks())
        corpses.hear("  LAPIS CORPSE LOOT! ", BlockPos.ZERO)
        look(near, "LAPIS_ARMOR_HELMET", true)
        assertEquals(setOf("Lapis corpse 50", "Tungsten corpse 1"), marks())
    }
}
