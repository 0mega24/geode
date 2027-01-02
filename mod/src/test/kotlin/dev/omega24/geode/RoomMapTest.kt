package dev.omega24.geode

import dev.omega24.geode.module.dungeons.Joint
import dev.omega24.geode.module.dungeons.RoomDoor
import dev.omega24.geode.module.dungeons.RoomField
import dev.omega24.geode.module.dungeons.RoomGrid
import dev.omega24.geode.module.dungeons.RoomSign
import dev.omega24.geode.module.dungeons.Rooms
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Made maps, in the colours that Hypixel has. */
class RoomMapTest {
    private val colors = ByteArray(Rooms.SIDE * Rooms.SIDE)

    private fun fill(left: Int, top: Int, width: Int, height: Int, color: Int) {
        for (y in top until top + height) {
            colors
                .fill(color.toByte(), y * Rooms.SIDE + left, y * Rooms.SIDE + left + width)
        }
    }

    private fun grid(left: Int, top: Int, size: Int): RoomGrid? {
        colors.fill(0)
        fill(left, top, size, size, GREEN)
        return RoomGrid.find(colors)
    }

    @Test
    fun `the green room tells where all fields stand`() {
        assertNull(RoomGrid.find(colors))
        assertEquals(RoomGrid(5, 5, 16), grid(45, 25, 16))
        assertEquals(RoomGrid(11, 9, 18), grid(11, 53, 18))
        // The first field of a small floor stands one step further in.
        assertEquals(RoomGrid(22, 22, 18), grid(44, 22, 18))
        assertNull(grid(44, 22, 7))
    }

    @Test
    fun `it has the rooms of the map with their signs and doors, and no other`() {
        val grid = RoomGrid(5, 5, 16)
        fill(5, 5, 16, 16, GREEN)
        fill(21, 10, 4, 6, BROWN)
        // An L without its lower right field. In that there is a grey room behind a black door.
        fill(25, 5, 36, 16, BROWN)
        fill(25, 5, 16, 36, BROWN)
        fill(31, 11, 4, 4, RoomSign.CLEARED.color)
        fill(50, 21, 6, 4, BLACK)
        fill(45, 25, 16, 16, GREY)
        fill(51, 31, 4, 4, RoomSign.UNKNOWN.color)
        // All four fields are one room.
        fill(5, 65, 36, 36, BROWN)
        val fields = listOf(
            RoomField(0, 0, GREEN, null, emptySet()),
            RoomField(1, 0, BROWN, RoomSign.CLEARED, setOf(Joint.RIGHT, Joint.BELOW)),
            RoomField(2, 0, BROWN, null, emptySet()),
            RoomField(1, 1, BROWN, null, emptySet()),
            RoomField(2, 1, GREY, RoomSign.UNKNOWN, emptySet()),
            RoomField(0, 3, BROWN, null, Joint.entries.toSet()),
            RoomField(1, 3, BROWN, null, setOf(Joint.BELOW)),
            RoomField(0, 4, BROWN, null, setOf(Joint.RIGHT)),
            RoomField(1, 4, BROWN, null, emptySet()),
        )
        val rooms = Rooms.read(colors, grid)
        assertEquals(Rooms(grid, fields, listOf(RoomDoor(0, 0, false, BROWN), RoomDoor(2, 0, true, BLACK))), rooms)
        assertEquals(listOf(5, 5, 56, 96), rooms?.run { listOf(left, top, width, height) })
    }

    @Test
    fun `a map without rooms is none`() = assertNull(Rooms.read(colors, RoomGrid(5, 5, 16)))

    @Test
    fun `the middle of a room in the world is the middle of its field`() {
        val grid = RoomGrid(5, 27, 18)
        assertEquals(5f, grid.x(-200.0))
        assertEquals(5f + 2 * 22 + 11, grid.x(-200.0 + 2 * 32 + 16))
        assertEquals(27f + 11, grid.y(-184.0))
    }

    private companion object {
        const val GREEN = 30
        const val BROWN = 63
        const val GREY = 85
        const val BLACK = 119
    }
}
