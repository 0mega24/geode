package dev.omega24.geode

import dev.omega24.geode.module.storage.Packed
import dev.omega24.geode.module.storage.Packing
import dev.omega24.geode.module.storage.Room
import dev.omega24.geode.module.storage.Size
import dev.omega24.geode.module.storage.Tabs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** All pages in sight, as large as they can be, around your inventory. */
class PackingTest {
    private class Screen(val width: Int, val height: Int, val gui: Int) {
        val room = Room.of(width, height)
    }

    private val screens = listOf(Screen(429, 240, 6), Screen(640, 352, 4), Screen(320, 240, 4), Screen(858, 480, 3))

    /** One to five rows in a mix that is the same in each run. */
    private fun mix(count: Int) = List(count) { 1 + it * 7 % 5 }

    /** As a player has them who owns all: nine full pages of the ender chest, then backpacks. */
    private fun real(count: Int) = List(count) {
        if (it < 11) {
            5
        } else if (it < 17) {
            4
        } else {
            3
        }
    }

    private val cases = screens.flatMap { screen ->
        listOf(1, 9, 27).flatMap { listOf(screen to mix(it), screen to real(it)) }
    }

    private fun Screen.name(rows: List<Int>) = "${rows.size} pages at ${width}x$height, scale $gui"

    @Test
    fun `all are inside and none lies on another one or on the inventory`() = cases.forEach { (screen, rows) ->
        val packed =
            assertNotNull(Packing.largest(rows, screen.gui downTo 1, screen.gui, screen.room), screen.name(rows))
        val room = screen.room
        val boxes = rows.indices.map { i ->
            val (x, y) = packed.places[i]
            listOf(x, y, x + packed.size.width, y + packed.size.height(rows[i]))
        }
        for ((left, top, right, bottom) in boxes) {
            assertTrue(left >= 0 && top >= 0 && right <= screen.width && bottom <= room.bottom, screen.name(rows))
        }
        val all = boxes.plusElement(listOf(room.from, room.top, room.until, screen.height))
        for ((i, a) in all.withIndex()) {
            for (b in all.drop(i + 1)) {
                val isApart = a[2] <= b[0] || b[2] <= a[0] || a[3] <= b[1] || b[3] <= a[1]
                assertTrue(isApart, "$a lies on $b: ${screen.name(rows)}")
            }
        }
    }

    /** The next size has more to show than there is room for, however it is packed. */
    @Test
    fun `no larger size has room for them`() = cases.forEach { (screen, rows) ->
        val packed = assertNotNull(Packing.largest(rows, screen.gui downTo 1, screen.gui, screen.room))
        if (packed.size.dots == screen.gui) return@forEach
        val next = Size(packed.size.dots + 1, screen.gui)
        val columns = (screen.width + Packing.BETWEEN) / (next.width + Packing.BETWEEN)
        val room = screen.room
        // As many columns as could stand beside the inventory reach the bottom, the others end above it.
        val beside = 2 * (room.from / (next.width + Packing.BETWEEN))
        val low = minOf(columns, beside)
        val most = low * (room.bottom + Packing.BETWEEN) + (columns - low) * room.top
        val needed = rows.sumOf { next.height(it) + Packing.BETWEEN }
        assertTrue(needed > most, "$needed of $most used in size ${next.dots}: ${screen.name(rows)}")
    }

    /** The window of the user at scale 6, with everything that one can own. */
    @Test
    fun `twenty seven pages of five rows still have items of two pixels a dot`() {
        val packed = assertNotNull(Packing.largest(List(27) { 5 }, 6 downTo 1, 6, screens[0].room))
        assertEquals(2, packed.size.dots)
    }

    /** The tabs take a line at the top; it costs no size. */
    @Test
    fun `each kind of storage by itself is as large as without the tabs`() {
        for (above in listOf(0, Tabs.HIGH + Packing.BETWEEN)) {
            val room = Room.of(429, 240, above)
            val ender = assertNotNull(Packing.largest(List(9) { 5 }, 6 downTo 1, 6, room))
            assertEquals(3, ender.size.dots, "nine pages of the ender chest")
            for (backpacks in listOf(real(27).drop(9), List(18) { 5 })) {
                val packs = assertNotNull(Packing.largest(backpacks, 6 downTo 1, 6, room))
                assertEquals(2, packs.size.dots, "eighteen backpacks")
            }
        }
    }

    /** The pages of each row, a row being what is first, second and so on in its column. */
    private fun Packed.read() = places
        .withIndex()
        .groupBy { it.value.first }
        .values
        .flatMap { column -> column.sortedBy { it.value.second }.withIndex() }
        .groupBy({ it.index }, { it.value })
        .toSortedMap()
        .values
        .map { row -> row.sortedBy { it.value.first }.map { it.index + 1 } }

    @Test
    fun `pages read left to right and row by row where the size allows it`() {
        val room = Room.of(429, 240, 17)
        val rows = (1..18).chunked(6)
        for (backpacks in listOf(real(27).drop(9), List(18) { 5 }, List(18) { if (it == 6) 1 else 4 })) {
            val packs = assertNotNull(Packing.largest(backpacks, 6 downTo 1, 6, room))
            assertEquals(2, packs.size.dots, "$backpacks")
            assertEquals(rows.flatten(), packs.read().flatten(), "$backpacks")
            assertEquals(rows, Packing.endless(backpacks, packs.size, room).read(), "$backpacks, to scroll")
        }
        val ender = assertNotNull(Packing.largest(List(9) { 5 }, 6 downTo 1, 6, room))
        assertEquals(listOf(listOf(1, 2, 3, 4), listOf(5, 6, 7, 8), listOf(9)), ender.read())
    }

    @Test
    fun `a single page stands in the middle in full size`() {
        val packed = assertNotNull(Packing.largest(listOf(3), 6 downTo 1, 6, screens[0].room))
        assertEquals(6, packed.size.dots)
        assertEquals((429 - packed.size.width) / 2, packed.places[0].first)
    }

    /** Only where that would make the pages smaller, they stand where the button would be. */
    @Test
    fun `there is room for the button before the first page`() {
        val tight = cases.filter { (screen, rows) ->
            val packed = assertNotNull(Packing.largest(rows, screen.gui downTo 1, screen.gui, screen.room))
            packed.places.minOf { it.first } < Packing.LEFT
        }
        val full = listOf("27 pages at 429x240, scale 6", "27 pages at 858x480, scale 3")
        assertEquals(full, tight.map { (screen, rows) -> screen.name(rows) })
        val long = Packing.endless(List(27) { 5 }, Size(2, 6), screens[0].room)
        assertTrue(long.places.minOf { it.first } >= Packing.LEFT, "to scroll")
    }

    @Test
    fun `pages that all fit in one row stay in their order`() {
        val packed = assertNotNull(Packing.largest(listOf(5, 1, 3), 4 downTo 1, 4, screens[1].room))
        assertEquals(packed.places.map { it.first }.sorted(), packed.places.map { it.first })
    }
}
