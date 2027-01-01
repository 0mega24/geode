package dev.omega24.geode

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Settings
import dev.omega24.geode.game.Weight
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.HudPosition
import dev.omega24.geode.hud.HudPositions
import dev.omega24.geode.hud.Layout
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Zone
import net.minecraft.client.gui.navigation.ScreenRectangle
import java.nio.file.Files
import kotlin.io.path.writeText
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Where a part goes that you put somewhere, and what makes room for it. */
class PlacesTest {
    private class Screen(width: Int, height: Int) {
        /** As in the HUD: the strip is 18 high, and parts of Geode stay 4 away from the edges. */
        val limit = ScreenRectangle(0, 0, width, height - 18)
        val area = ScreenRectangle(4, 4, width - 8, height - 25)
    }

    private val screens = listOf(Screen(429, 240), Screen(640, 352), Screen(320, 240))

    private fun at(x: Int, y: Int, width: Int, height: Int) = ScreenRectangle(x, y, width, height)

    private fun free(rect: ScreenRectangle, screen: Screen, weight: Weight = Weight.SMALL, least: Int = rect.height()) =
        HudPositions.Wish(HudPosition.of(rect, screen.area), rect.width(), rect.height(), least, weight)

    @Test
    fun `a place comes back as it was, also from its text`() {
        for (screen in screens) {
            for (x in 0..screen.limit.width() - 100 step 7) {
                for (y in 0..screen.limit.height() - 40 step 5) {
                    val rect = at(x, y, 100, 40)
                    val place = HudPosition.of(rect, screen.area)
                    assertEquals(rect, place.on(screen.area, 100, 40))
                    assertEquals(rect, HudPosition.read("$place")!!.on(screen.area, 100, 40))
                }
            }
        }
    }

    @Test
    fun `in another window it stays at its edge, in its corner and in the middle`() {
        val from = screens[1]
        for (to in screens) {
            val corner = HudPosition.of(at(640 - 4 - 100, 4, 100, 40), from.area).on(to.area, 100, 40)
            assertEquals(to.area.right() to to.area.top(), corner.right() to corner.top())
            val low = HudPosition.of(at(4, from.area.bottom() - 40, 100, 40), from.area).on(to.area, 100, 40)
            assertEquals(to.area.left() to to.area.bottom(), low.left() to low.bottom())
            val middle = HudPosition.of(at(270, 4 + (from.area.height() - 40) / 2, 100, 40), from.area)
            assertEquals("middle middle 0.0 0.0", "$middle")
            val there = middle.on(to.area, 60, 80)
            assertTrue(abs(there.left() + there.right() - to.area.left() - to.area.right()) <= 1)
            assertTrue(abs(there.top() + there.bottom() - to.area.top() - to.area.bottom()) <= 1)
        }
    }

    @Test
    fun `a part that grows goes away from its edge`() {
        val screen = screens[1]
        val low = HudPosition.of(at(530, 280, 100, 40), screen.area).on(screen.area, 130, 60)
        assertEquals(630 to 320, low.right() to low.bottom())
        val high = HudPosition.of(at(20, 30, 100, 40), screen.area).on(screen.area, 130, 60)
        assertEquals(20 to 30, high.left() to high.top())
    }

    @Test
    fun `a text that is no place counts as none`() {
        for (text in listOf(
            "",
            "here",
            "left top",
            "left top 0.1",
            "left top x 0.1",
            "top left 0.1 0.1",
            "left top NaN 0",
        )) {
            assertNull(HudPosition.read(text), text)
        }
    }

    @Test
    fun `it snaps to edges, the middle and other parts, and only from near`() {
        val screen = screens[1]
        val edge = HudPositions.snap(at(6, 100, 100, 40), emptyList(), screen.area)
        assertEquals(listOf(4, 100, 4, null), listOf(edge.x, edge.y, edge.lineX, edge.lineY))
        val middle = HudPositions.snap(at(268, 100, 100, 40), emptyList(), screen.area)
        assertEquals(listOf(270, 320), listOf(middle.x, middle.lineX))
        val low = HudPositions.snap(at(100, screen.area.bottom() - 42, 100, 40), emptyList(), screen.area)
        assertEquals(screen.area.bottom() - 40, low.y)

        val other = at(150, 60, 80, 30)
        // The same left edge, and right below it.
        val below = HudPositions.snap(at(152, 92, 100, 40), listOf(other), screen.area)
        assertEquals(listOf(150, 94, 150), listOf(below.x, below.y, below.lineX))
        val alone = HudPositions.snap(at(180, 210, 100, 40), listOf(other), screen.area)
        assertEquals(listOf(180, 210, null, null), listOf(alone.x, alone.y, alone.lineX, alone.lineY))
    }

    @Test
    fun `it goes to where the gaps of a row or a column are the same`() {
        val area = screens[1].area
        val row = listOf(at(20, 100, 40, 40), at(161, 104, 50, 30))
        // 101 are free between them: 31 on each side of 39.
        val between = HudPositions.snap(at(93, 111, 39, 25), row, area)
        assertEquals(91, between.x)
        assertEquals(listOf(60 to 91, 130 to 161), between.gaps.map { it.from to it.to })
        assertTrue(between.gaps.all { it.isAcross } && between.isHeldX && between.lineX == null)
        // Behind the second one, as far as that is from the first one.
        val behind = HudPositions.snap(at(314, 111, 39, 25), row, area)
        assertEquals(listOf(60 to 161, 211 to 312), behind.gaps.map { it.from to it.to })
        val column = row.map { at(it.top(), it.left(), it.height(), it.width()) }
        val down = HudPositions.snap(at(111, 93, 25, 39), column, area)
        assertEquals(91, down.y)
        assertTrue(down.gaps.size == 2 && down.gaps.none { it.isAcross })
        assertTrue(HudPositions.snap(at(97, 111, 39, 25), row, area).gaps.isEmpty())
    }

    @Test
    fun `what is dropped on another part lands beside it`() {
        val screen = screens[1]
        val other = at(200, 100, 100, 60)
        assertEquals(at(10, 10, 50, 20), HudPositions.beside(at(10, 10, 50, 20), listOf(other), screen.limit))
        assertEquals(at(304, 120, 50, 20), HudPositions.beside(at(280, 120, 50, 20), listOf(other), screen.limit))
        assertEquals(at(230, 76, 50, 20), HudPositions.beside(at(230, 90, 50, 20), listOf(other), screen.limit))
        // Outside of the screen and under the strip there is no place.
        assertEquals(at(590, 314, 50, 20), HudPositions.beside(at(620, 330, 50, 20), listOf(other), screen.limit))
        assertNull(HudPositions.beside(at(0, 0, 50, 20), listOf(screen.limit), screen.limit))
    }

    @Test
    fun `two that touch - the one that matters less goes beside, gets shorter, waits, and is back with room`() {
        val screen = screens[1]
        val main = at(200, 40, 100, 60)
        val near = at(200, 104, 100, 100)
        val wishes = listOf(free(near, screen, least = 40), free(main, screen, Weight.BIG))
        assertEquals(listOf(near, main), HudPositions.arrange(wishes, screen.area, screen.limit))

        // The first grew.
        val grown = listOf(wishes[0], HudPositions.Wish(wishes[1].place, 100, 90, 90, Weight.BIG))
        val (moved, kept) = HudPositions.arrange(grown, screen.area, screen.limit)
        assertEquals(at(200, 40, 100, 90), kept)
        assertEquals(100, moved!!.height())
        assertFalse(moved.overlaps(kept!!))
        assertEquals(listOf(near, main), HudPositions.arrange(wishes, screen.area, screen.limit))

        // Only 60 are left below it.
        val low = Screen(110, 185)
        val big = HudPositions.Wish(HudPosition.of(at(4, 4, 100, 99), low.area), 100, 99, 99, Weight.BIG)
        val small = HudPositions.Wish(HudPosition.of(at(4, 107, 100, 100), low.area), 100, 100, 40, Weight.SMALL)
        val (short, _) = HudPositions.arrange(listOf(small, big), low.area, low.limit)
        assertTrue(short!!.height() in 40..64 && low.limit.encompasses(short), "$short")
        val stiff = HudPositions.Wish(small.place, 100, 100, 100, Weight.SMALL)
        assertNull(HudPositions.arrange(listOf(stiff, big), low.area, low.limit)[0])
    }

    @Test
    fun `nothing leaves a small window and nothing lies on another`() {
        val large = Screen(858, 480)
        val parts = listOf(
            free(at(350, 180, 156, 120), large, least = 40),
            free(at(670, 4, 180, 13), large, Weight.BIG),
            free(at(4, 200, 170, 75), large, Weight.BIG),
            free(at(400, 320, 120, 30), large),
        )
        for (screen in screens + Screen(214, 120)) {
            val all = HudPositions.arrange(parts, screen.area, screen.limit).filterNotNull()
            for ((i, one) in all.withIndex()) {
                assertTrue(screen.limit.encompasses(one), "$one is outside of ${screen.limit}")
                assertTrue(all.drop(i + 1).none(one::overlaps), "$all")
            }
        }
        assertEquals(4, HudPositions.arrange(parts, screens[0].area, screens[0].limit).filterNotNull().size)
    }

    @Test
    fun `a part of a column makes room for a free one, and stays where it is without a need`() {
        val card = at(4, 42, 156, 60)

        fun column(card: ScreenRectangle, vararg free: ScreenRectangle, least: Int = card.height()) =
            HudPositions.clear(card, false, 42, 300, least, free.toList())
        assertEquals(card, column(card))
        assertEquals(card, column(card, at(4, 102, 100, 20), at(170, 42, 100, 100)))
        // It grew next to the free one: past it, or shorter when there is no room behind it.
        val grown = at(4, 42, 156, 80)
        assertEquals(at(4, 126, 156, 80), column(grown, at(4, 102, 100, 20)))
        assertEquals(at(4, 42, 156, 78), column(grown, at(4, 120, 100, 150), least = 40))
        assertNull(column(grown, at(4, 120, 100, 150)))

        // The same from the bottom up.
        val bars = at(100, 280, 200, 13)
        assertEquals(bars, HudPositions.clear(bars, true, 0, 293, 13, listOf(at(100, 200, 50, 80))))
        assertEquals(at(100, 183, 200, 13), HudPositions.clear(bars, true, 0, 293, 13, listOf(at(100, 200, 50, 90))))
    }

    @Test
    fun `saved places of before stay, and a free place stands beside them`() {
        val file = Files.createTempDirectory("geode").resolve("settings.json")
        file.writeText("""{"board.column": "right", "board.row": 2}""")
        val part = object : HudPart("board", Zone.LEFT, 0) {
            override val kind = PartKind.LIST
            override val width = 10
            override val height = 10

            override fun Canvas.draw() = Unit
        }

        fun layout() = Layout(Settings(file), Scope("board"), part)
        val old = layout()
        assertEquals("right" to 2, old.column!!.value to old.row.value)
        assertNull(old.free)

        val place = HudPosition.of(at(100, 100, 10, 10), screens[0].area)
        old.place.set("$place")
        val again = layout()
        assertEquals("$place", "${assertNotNull(again.free)}")
        assertEquals("right" to 2, again.column!!.value to again.row.value)
        again.place.set("reset")
        assertNull(again.free)
        assertEquals("right" to 2, again.column!!.value to again.row.value)
    }

    @Test
    fun `the chat takes the lowest room that is enough, or the highest one`() {
        val grid = 128 to 219
        val board = 88 to 128
        assertEquals(42 to 219, HudPositions.room(42, 219, 62, emptyList()))
        assertEquals(128 to 219, HudPositions.room(0, 219, 62, listOf(board)))
        // Between the two is nothing, so it goes above both, in any order.
        assertEquals(0 to 88, HudPositions.room(0, 219, 62, listOf(grid, board)))
        assertEquals(0 to 88, HudPositions.room(0, 219, 62, listOf(board, grid)))
        assertEquals(42 to 88, HudPositions.room(42, 219, 62, listOf(board, grid)))
    }
}
