package dev.omega24.geode.module.nucleus

import net.minecraft.world.phys.Vec3

/**
 * Two uses of the Wishing Compass from two places: where their lines of particles meet, there it is. After
 * WishingCompassSolver of Skyblocker (LGPL-3.0).
 */
class Compass {
    private class Line(val from: Vec3, val way: Vec3)

    enum class Answer { NONE, AGAIN, TOO_NEAR, MISSED, FOUND }

    private var first: Line? = null
    private val points = ArrayList<Vec3>()
    private var last: Vec3? = null
    var found: Vec3? = null
        private set

    /** You clicked with it, with your eyes at [eye]. */
    fun use(eye: Vec3) {
        points.clear()
        last = eye
    }

    fun particle(at: Vec3): Answer {
        val before = last ?: return Answer.NONE
        if (at.distanceTo(before) > if (points.isEmpty()) START else STEP) return Answer.NONE
        points += at
        last = at
        if (points.size < ENOUGH) return Answer.NONE
        last = null
        val line = Line(points.first(), points.last().subtract(points.first()).normalize())
        val old = first
        if (old == null) {
            first = line
            return Answer.AGAIN
        }
        if (old.from.closerThan(line.from, APART)) return Answer.TOO_NEAR
        first = null
        found = meet(old, line)
        return if (found == null) Answer.MISSED else Answer.FOUND
    }

    fun clear() {
        first = null
        last = null
    }

    /** The middle between the two nearest points of both lines; null if they pass each other or lead away. */
    private fun meet(a: Line, b: Line): Vec3? {
        val between = a.from.subtract(b.from)
        val along = a.way.dot(b.way)
        val bend = 1 - along * along
        if (bend < PARALLEL) return null
        val onA = (along * b.way.dot(between) - a.way.dot(between)) / bend
        val onB = (b.way.dot(between) - along * a.way.dot(between)) / bend
        val nearA = a.from.add(a.way.scale(onA))
        val nearB = b.from.add(b.way.scale(onB))
        if (onA < 0 || onB < 0 || nearA.distanceTo(nearB) > MISS) return null
        return nearA.add(nearB).scale(0.5)
    }

    private companion object {
        const val ENOUGH = 25
        const val START = 2.0
        const val STEP = 0.9
        const val APART = 8.0
        const val MISS = 5.0
        const val PARALLEL = 1e-6
    }
}
