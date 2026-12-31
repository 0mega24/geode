package dev.omega24.geode.module.hotspots

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Where the sparks of a radar fly to. They follow a curve of the third degree that starts in the direction of your view
 * and ends at the goal, so its first points are enough. After ParticlePathBezierFitter of SkyHanni (LGPL-2.1).
 */
class Curve {
    private val points = ArrayList<DoubleArray>()

    fun clear() = points.clear()

    /** False for a spark that is not the next one of this curve. */
    fun add(x: Double, y: Double, z: Double): Boolean {
        val new = doubleArrayOf(x, y, z)
        if (points.isNotEmpty() && distance(points.last(), new) > STEP) return false
        // Hypixel repeats places, and one that counts twice bends the curve.
        if (points.any { distance(it, new) < SAME }) return false
        points += new
        return true
    }

    /** Null while there are too few points. */
    fun end(): DoubleArray? {
        if (points.size <= DEGREE) return null
        val curve = List(3) { axis -> fit(points.map { it[axis] }) ?: return null }
        val (dx, dy, dz) = curve.map { it[1] }
        val speed = sqrt(dx * dx + dy * dy + dz * dz)
        if (speed == 0.0) return null
        val weight = sqrt(24 * sin(pitch(dx, dy, dz) - PI) + 25)
        val t = 3 * weight / speed
        return DoubleArray(3) { axis -> curve[axis].foldRight(0.0) { part, sum -> sum * t + part } }
            .takeIf { end -> end.all(Double::isFinite) }
    }

    /** The view that such a start belongs to: solves y = atan2(sin(x) - 0.75, cos(x)) for x. */
    private fun pitch(dx: Double, dy: Double, dz: Double): Double {
        val wanted = -atan2(dy, hypot(dx, dz))
        var low = -PI / 2
        var high = PI / 2
        repeat(HALVES) {
            val middle = (low + high) / 2
            if (atan2(sin(middle) - 0.75, cos(middle)) < wanted) low = middle else high = middle
        }
        return (low + high) / 2
    }

    /** Least squares: a + b t + c t² + d t³ through [values] at t = 0, 1, 2 and so on. */
    private fun fit(values: List<Double>): DoubleArray? {
        val size = DEGREE + 1
        val rows = Array(size) { DoubleArray(size + 1) }
        values.forEachIndexed { t, value ->
            val powers = DoubleArray(2 * size - 1)
            powers[0] = 1.0
            for (i in 1 until powers.size) powers[i] = powers[i - 1] * t
            for (r in 0 until size) {
                for (c in 0 until size) rows[r][c] += powers[r + c]
                rows[r][size] += powers[r] * value
            }
        }
        for (c in 0 until size) {
            val best = (c until size).maxBy { abs(rows[it][c]) }
            if (abs(rows[best][c]) < TINY) return null
            rows[c] = rows[best].also { rows[best] = rows[c] }
            for (r in 0 until size) {
                if (r == c) continue
                val share = rows[r][c] / rows[c][c]
                for (k in c..size) rows[r][k] -= share * rows[c][k]
            }
        }
        return DoubleArray(size) { rows[it][size] / rows[it][it] }
    }

    private fun distance(one: DoubleArray, other: DoubleArray) =
        sqrt((0..2).sumOf { (one[it] - other[it]) * (one[it] - other[it]) })

    private companion object {
        const val DEGREE = 3
        const val HALVES = 60
        const val STEP = 3.0
        const val SAME = 0.01
        const val TINY = 1e-9
    }
}

/** How wide a hotspot is, by the sparks on its edge. */
class Edge {
    private val distances = ArrayDeque<Double>()
    private var isSure = false

    /** Null until enough sparks agree. */
    var radius: Double? = null
        private set

    /** One [ofEdge] is a kind that only the edge has, so the first is enough and all others count no more. */
    fun add(distance: Double, ofEdge: Boolean = false) {
        if (isSure && !ofEdge) return
        if (ofEdge && !isSure) distances.clear()
        isSure = ofEdge
        distances.addLast(distance)
        if (distances.size > MOST) distances.removeFirst()
        if (!isSure && distances.size < LEAST) return
        val middle = distances.sorted()[distances.size / 2]
        // Bubbles and splashes lie anywhere; those of the edge all have the same distance.
        if (distances.count { abs(it - middle) < WIDTH } >= distances.size * AGREE) radius = middle
    }

    private companion object {
        const val LEAST = 12
        const val MOST = 40
        const val WIDTH = 0.4
        const val AGREE = 0.6
    }
}
