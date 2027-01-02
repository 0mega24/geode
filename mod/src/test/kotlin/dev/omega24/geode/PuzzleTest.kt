package dev.omega24.geode

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.module.dungeons.Beams
import dev.omega24.geode.module.dungeons.BlazeOrder
import dev.omega24.geode.module.dungeons.IceFloor
import dev.omega24.geode.module.dungeons.IcePlace
import dev.omega24.geode.module.dungeons.IceSlide
import dev.omega24.geode.module.dungeons.Oruo
import dev.omega24.geode.module.dungeons.PadSearch
import dev.omega24.geode.module.dungeons.Signs
import dev.omega24.geode.module.dungeons.ThreeWeirdos
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.PositionMoveRotation
import net.minecraft.world.phys.Vec3
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import kotlin.math.atan2
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** The puzzles of the Catacombs. Boards and ways are from the tests of Skyblocker (LGPL-3.0), if nothing else is said. */
class PuzzleTest {
    @BeforeEach
    fun values() = HypixelValues.load(emptyList())

    @TestFactory
    fun `a sign goes where you do not lose`() = table(
        "    X    " gives 0,
        "X        " gives 4,
        "XX  O    " gives 2,
        "OO XX   X" gives 2,
        "X   O   X" gives 1,
        "         " gives null,
        "X   O    " gives null,
        "XXX OO   " gives null,
    ) { Signs(it).best() }

    @TestFactory
    fun `only these words are about the reward`() = table(
        "[NPC] Baxter: My chest doesn't have the reward. We are all telling the truth." gives "Baxter",
        "[NPC] Hope: The reward isn't in any of our chests." gives "Hope",
        "[NPC] Hope: We are all telling the truth!" gives null,
        "Party > Hope: The reward is not in my chest!" gives null,
    ) { ThreeWeirdos.right(it) }

    @TestFactory
    fun `a blaze counts with all of its health`() = table(
        "[Lv15]  Blaze 5,000/12,500❤" gives 12_500L,
        "[Lv15] ♨ Blaze 700/700❤" gives 700L,
        "[Lv15] Zombie 700/700❤" gives null,
    ) { BlazeOrder.health(it) }

    private val livid = "                 What is the status of Livid?"
    private val offers = listOf("     ⓐ Stalker", "     ⓑ Master Necromancer", "     ⓒ Professor")
    private val answered = "[STATUE] Oruo the Omniscient: Player answered Question #1 correctly!"
    private val buff = "     Granted you +27 HP."

    @TestFactory
    fun `only the answer to the question of now is right`() = table(
        Case("known", listOf(livid) + offers, 1),
        Case("first line of two", listOf("   Who sells stained", "   glass?", "   ⓒ Wool Weaver"), 2),
        Case("unknown", listOf("   Who is that?") + offers, null),
        Case("answered", listOf(livid) + offers + answered, null),
        Case("unknown after a known one", listOf(livid) + offers + "   Who is that?" + offers, null),
        Case("unknown after an answer", listOf(livid) + offers + answered + "   Who is that?" + offers, null),
        Case("a blessing between", listOf(livid) + offers + buff, 1),
        Case("a question in the chat", listOf(livid) + offers + "Party > Somebody: b?", 1),
    ) { lines ->
        val known = mapOf("status of Livid?" to listOf("Master Necromancer"), "sells stained" to listOf("Wool Weaver"))
        Oruo(known).apply { lines.forEach(::hear) }.right
    }

    /** These lanterns are from Odin (BSD-3-Clause). */
    @Test
    fun `beams that go through the creeper come first`() {
        val through = listOf(
            BlockPos(25, 76, 23) to BlockPos(6, 74, 5),
            BlockPos(18, 82, 8) to BlockPos(10, 69, 27),
            BlockPos(15, 78, 3) to BlockPos(15, 76, 27),
        )
        val beside = listOf(BlockPos(9, 83, 17), BlockPos(2, 71, 13), BlockPos(18, 71, 2))
        val found = Beams.pairs(through.flatMap { it.toList() } + beside, Vec3(15.5, 75.75, 15.5))
        assertEquals(through.map { it.toList().toSet() }, found.take(3).map { it.toList().toSet() })
        assertEquals(found.size * 2, found.flatMap { it.toList() }.toSet().size)
    }

    @Test
    fun `the way over the ice takes each place once`() {
        val floor = "..#...." + "......." + "...##.." + "......." + "......." + "......." + "#......"
        val way = assertNotNull(IceFloor(floor.map { it == '#' }, 7).way())
        assertEquals(listOf(45, 38, 31, 24), way.take(4))
        assertEquals(floor.indices.filter { floor[it] == '.' }, way.sorted())
        assertEquals(3, way.last())
    }

    @Test
    fun `a floor that nobody can fill has no way`() =
        assertEquals(emptyList(), IceFloor("#.#.#.#.#".map { it == '#' }, 3).way())

    private val ice =
        """
        .....#...........
        .#...............
        ....#.......#....
        #...............#
        .................
        .................
        .................
        .................
        .................
        ...............#.
        .#........#....#.
        ..#........#.....
        .................
        .................
        .................
        ......#...#......
        ..#..........#...
        """.trimIndent().lines().joinToString("").map {
            it == '#'
        }

    @Test
    fun `the silverfish slides to the gate`() {
        val way = listOf(
            15 to 15,
            15 to 11,
            16 to 11,
            16 to 3,
            0 to 3,
            0 to 4,
            1 to 4,
            1 to 2,
            10 to 2,
            10 to 9,
            0 to 9,
        ).map { (row, column) -> IcePlace(row, column) }
        assertEquals(way, IceSlide(ice, way.first()).way())
    }

    private val pads = PadSearch.PADS.map { (x, z) -> BlockPos(x, PadSearch.FLOOR, z) }
    private val exit = BlockPos(26, PadSearch.FLOOR, 14)

    /** As the server does: beside [pad], and you look at [target]. */
    private fun PadSearch.land(pad: BlockPos, target: BlockPos, before: BlockPos) {
        val at = Vec3(pad.x + 1.5, 69.5, pad.z + 0.5)
        val yaw = Math.toDegrees(atan2(target.z + 0.5 - at.z, target.x + 0.5 - at.x)) - 90
        jump(Vec3.atBottomCenterOf(before), PositionMoveRotation(at, Vec3.ZERO, yaw.toFloat(), 0f))
    }

    @Test
    fun `two looks find the pad that leads out of the maze`() {
        val search = PadSearch(pads)
        search.land(pads[1], exit, pads[29])
        assertEquals(null, search.exit)
        search.land(pads[8], exit, pads[2])
        assertEquals(exit, search.exit)
        search.land(pads[22], exit, pads[9])
        assertEquals(exit, search.next)
    }

    @Test
    fun `when no pad is left the search starts again`() {
        val search = PadSearch(pads)
        search.land(pads[1], exit, pads[29])
        search.land(pads[8], exit, pads[2])
        search.land(pads[20], pads[0], exit)
        search.land(pads[12], pads[0], pads[22])
        assertEquals(pads[0], search.exit)
    }

    @Test
    fun `a jump that is not of the maze changes nothing`() {
        val search = PadSearch(pads)
        search.jump(Vec3.ZERO, PositionMoveRotation(Vec3(5.3, 69.5, 7.5), Vec3.ZERO, 0f, 0f))
        assertEquals(null, search.next)
    }
}
