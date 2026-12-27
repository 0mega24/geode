package dev.omega24.geode

import dev.omega24.geode.module.nucleus.Compass
import dev.omega24.geode.module.nucleus.Compass.Answer
import dev.omega24.geode.module.nucleus.Detector
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals

/** A wrong place costs a long walk. */
class NucleusTest {
    @Test
    fun `each look at the metal detector leaves fewer places`() {
        val detector = Detector()
        val chest = BlockPos(12, -22, 31)

        fun look(x: Double, z: Double) {
            val from = Vec3(x, -20.0, z)
            detector.measure(from, from.distanceTo(Vec3.atLowerCornerOf(chest.above())), BlockPos.ZERO)
        }
        look(0.0, 0.0)
        check(chest in detector.spots) { detector.spots }
        look(20.0, -5.0)
        look(-9.0, 14.0)
        assertEquals(listOf(chest), detector.spots)
        // A distance that fits nowhere starts all over.
        detector.measure(Vec3.ZERO, 900.0, BlockPos.ZERO)
        assertEquals(emptyList(), detector.spots)
    }

    @Test
    fun `two lines of the compass meet at the place`() {
        val compass = Compass()
        val place = Vec3(300.0, 90.0, 420.0)

        fun use(eye: Vec3): Answer {
            compass.use(eye)
            val way = place.subtract(eye).normalize()
            return (1..25).map { compass.particle(eye.add(way.scale(it * 0.5))) }.last()
        }
        assertEquals(Answer.AGAIN, use(Vec3(250.0, 80.0, 300.0)))
        assertEquals(Answer.TOO_NEAR, use(Vec3(252.0, 80.0, 300.0)))
        assertEquals(Answer.FOUND, use(Vec3(280.0, 85.0, 300.0)))
        check(compass.found!!.distanceTo(place) < 0.1) { "${compass.found}" }
        assertEquals(Answer.NONE, compass.particle(place))
    }
}
