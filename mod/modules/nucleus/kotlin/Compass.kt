package dev.omega24.geode.module.nucleus

import net.minecraft.world.phys.Vec3

/**
 * Two uses of the Wishing Compass from two places: where their lines of particles meet, there it is. After
 * WishingCompassSolver of Skyblocker (LGPL-3.0). A miss keeps its lines, and the next use tries them all.
 */
class Compass {
    private class Line(val from: Vec3, val way: Vec3)

    private class Meeting(val at: Vec3, val gap: Double)

    enum class Answer { NONE, AGAIN, TOO_NEAR, MISSED, FOUND }

    private val lines = ArrayList<Line>()
    private val points = ArrayList<Vec3>()
    private var last: Vec3? = null
    var found: Vec3? = null
        private set

    /** Where you used it last. In another part of the Hollows it can lead to another thing. */
    var zone = Zone.NUCLEUS
        private set
    val isWaiting get() = lines.isNotEmpty()

    /** You clicked with it, with your eyes at [eye]. */
    fun use(eye: Vec3) {
        val now = Zone.of(eye)
        if (now != zone) lines.clear()
        zone = now
        points.clear()
        last = eye
    }

    fun isTooNear(eye: Vec3) = Zone.of(eye) == zone && lines.any { it.from.closerThan(eye, APART) }

    fun particle(at: Vec3): Answer {
        val before = last ?: return Answer.NONE
        if (at.distanceTo(before) > if (points.isEmpty()) START else STEP) return Answer.NONE
        points += at
        last = at
        if (points.size < ENOUGH) return Answer.NONE
        last = null
        val line = Line(points.first(), points.last().subtract(points.first()).normalize())
        if (isTooNear(line.from)) return Answer.TOO_NEAR
        found = lines.mapNotNull { meet(it, line) }.minByOrNull { it.gap }?.at
        if (found != null) {
            lines.clear()
            return Answer.FOUND
        }
        lines += line
        if (lines.size > MOST) lines.removeFirst()
        return if (lines.size == 1) Answer.AGAIN else Answer.MISSED
    }

    fun clear() {
        lines.clear()
        last = null
    }

    /** The middle between the two nearest points of both lines; null if they pass each other or lead away. */
    private fun meet(a: Line, b: Line): Meeting? {
        val between = a.from.subtract(b.from)
        val along = a.way.dot(b.way)
        val bend = 1 - along * along
        if (bend < PARALLEL) return null
        val onA = (along * b.way.dot(between) - a.way.dot(between)) / bend
        val onB = (b.way.dot(between) - along * a.way.dot(between)) / bend
        val nearA = a.from.add(a.way.scale(onA))
        val nearB = b.from.add(b.way.scale(onB))
        val gap = nearA.distanceTo(nearB)
        val middle = nearA.add(nearB).scale(0.5)
        return Meeting(middle, gap).takeIf { onA >= 0 && onB >= 0 && gap <= MISS && Zone.isInHollows(middle) }
    }

    private companion object {
        const val ENOUGH = 25
        const val START = 2.0
        const val STEP = 0.9
        const val APART = 8.0
        const val MISS = 5.0

        /** Less than 3 degrees between two lines says too little: the square of its sine. */
        const val PARALLEL = 0.0027

        /** So many old lines are kept, and one more is new. */
        const val MOST = 3
    }
}
