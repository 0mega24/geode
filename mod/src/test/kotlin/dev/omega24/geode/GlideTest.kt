package dev.omega24.geode

import dev.omega24.geode.module.light.Glide
import net.minecraft.world.phys.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals

class GlideTest {
    @Test
    fun `the camera glides after a teleport item and jumps for all else`() {
        var now = 10_000L
        val glide = Glide { now }
        assertEquals(0.0, glide.at(Vec3.ZERO, 100).x)
        assertEquals(50.0, glide.at(Vec3(50.0, 0.0, 0.0), 100).x, "a warp without an item")
        glide.used()
        assertEquals(50.0, glide.at(Vec3(60.0, 0.0, 0.0), 100).x)
        now += 50
        assertEquals(55.0, glide.at(Vec3(60.0, 0.0, 0.0), 100).x)
        now += 50
        assertEquals(60.0, glide.at(Vec3(60.0, 0.0, 0.0), 100).x)
    }

    @Test
    fun `a second teleport goes on from where the camera is`() {
        var now = 10_000L
        val glide = Glide { now }
        glide.at(Vec3.ZERO, 100)
        glide.used()
        glide.at(Vec3(10.0, 0.0, 0.0), 100)
        now += 50
        assertEquals(5.0, glide.at(Vec3(10.0, 0.0, 0.0), 100).x)
        assertEquals(5.0, glide.at(Vec3(20.0, 0.0, 0.0), 100).x)
        now += 50
        assertEquals(12.5, glide.at(Vec3(20.0, 0.0, 0.0), 100).x)
    }
}
