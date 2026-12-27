package dev.omega24.geode

import dev.omega24.geode.hud.Spring
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MotionTest {
    @Test
    fun `a spring goes too far, settles, and looks the same at any frame rate`() {
        fun run(frames: Int): List<Float> {
            val spring = Spring(0f)
            return List(frames) { spring.step(1f, 1f / frames) }
        }
        val slow = run(30)
        val fast = run(300)
        for (path in listOf(slow, fast)) {
            assertTrue(path.max() in 1.05f..1.3f, "highest ${path.max()}")
            assertEquals(1f, path.last(), 0.01f)
        }
        assertEquals(slow[2], fast[29], 0.1f)
        // A frozen game must not throw the items away.
        assertEquals(1f, Spring(0f).step(1f, 5f), 0.01f)
    }
}
