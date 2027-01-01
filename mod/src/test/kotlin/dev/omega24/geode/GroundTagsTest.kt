package dev.omega24.geode

import dev.omega24.geode.module.beams.Tag
import net.minecraft.world.phys.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals

class GroundTagsTest {
    private val eye = Vec3(0.0, 1.6, 0.0)

    private fun free(vararg at: Vec3) = Tag.free(at.toList(), eye) { Tag(it, 0.5, 0.1) }

    @Test
    fun `of two names that touch the first one stays`() {
        val near = Vec3(0.0, 0.5, 4.0)
        val far = Vec3(0.3, 0.5, 4.5)
        assertEquals(listOf(near), free(near, far))
        assertEquals(listOf(far), free(far, near))
    }

    @Test
    fun `names beside, above and behind you have room`() {
        val all = listOf(Vec3(0.0, 0.5, 4.0), Vec3(1.2, 0.5, 4.0), Vec3(0.0, 0.8, 4.0), Vec3(0.0, 0.5, -4.5))
        assertEquals(all.toSet(), free(*all.toTypedArray()).toSet())
    }

    @Test
    fun `one far behind another one is covered, and seen from above it is not`() {
        val near = Vec3(0.0, 1.5, 4.0)
        assertEquals(listOf(near), free(near, Vec3(0.0, 1.4, 12.0)))
        val low = Vec3(0.0, 0.3, 2.0)
        assertEquals(2, free(low, Vec3(0.0, 0.3, 6.0)).size)
    }

    @Test
    fun `of many on one spot one is left`() {
        assertEquals(1, free(*Array(40) { Vec3(it * 0.005, 0.5, 4.0) }).size)
    }

    @Test
    fun `right under you nothing breaks`() {
        assertEquals(1, free(Vec3(0.0, 0.0, 0.0), Vec3(0.1, 0.0, 0.0)).size)
    }
}
