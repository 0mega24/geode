package dev.omega24.geode.module.dungeons

import dev.omega24.geode.game.Brush
import dev.omega24.geode.game.PathDrawing
import dev.omega24.geode.game.PathLook
import dev.omega24.geode.game.PathStyle
import dev.omega24.geode.game.RouteUpdater
import dev.omega24.geode.game.bend
import dev.omega24.geode.game.raise
import dev.omega24.geode.hud.Theme
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

/** What the world shows of the way to a secret. */
internal object SecretDrawing {
    /** The line, with dashes where a tool takes you over a gap, and a box around each block to break. */
    fun way(brush: Brush, way: RouteUpdater) {
        val route = way.route ?: return
        val look = PathLook(Theme.yellow, FAR, WIDTH, moves = true, through = false, height = HEIGHT)
        val path = PathDrawing(brush, PathStyle.LINE, look)
        var from = way.here
        var next = way.next
        for ((land, hop) in route.hops.entries.sortedBy { it.key }) {
            if (land < next) continue
            if (land > next) {
                path.draw(from, route.points.subList(0, land), next, null)
                from = route.points[land - 1]
            }
            val to = route.points[land]
            dashes(brush, from.add(0.0, HEIGHT, 0.0), to.add(0.0, HEIGHT, 0.0), hop.word)
            from = to
            next = land + 1
        }
        path.draw(from, route.points, next, route.end)
        for (block in route.breaks) brush.box(AABB(block), Theme.yellow, fill = 0.15f, through = true)
        route.breaks.firstOrNull()?.let { word(brush, "Break", Vec3.atCenterOf(it), Theme.yellow) }
    }

    /** Its last piece on foot as it is drawn. */
    fun end(way: RouteUpdater): List<Vec3> {
        val route = way.route ?: return emptyList()
        val land = route.hops.keys
            .maxOrNull()
            ?.takeIf { it >= way.next }
        val from = land?.let(route.points::get) ?: way.here
        return bend(raise(from, route.points, land?.plus(1) ?: way.next, HEIGHT), route.end, HEIGHT)
    }

    private fun dashes(brush: Brush, from: Vec3, to: Vec3, word: String) {
        val count = (from.distanceTo(to) / DASH).toInt().coerceAtLeast(1)
        for (i in 0..count step 2) {
            val end = ((i + 1.0) / count).coerceAtMost(1.0)
            brush.line(from.lerp(to, i.toDouble() / count), from.lerp(to, end), Theme.aqua, WIDTH)
        }
        word(brush, word, from.lerp(to, 0.5).add(0.0, 0.4, 0.0), Theme.aqua)
    }

    /** As large from far as from near. */
    private fun word(brush: Brush, word: String, at: Vec3, color: Int) {
        val size = (brush.eye.distanceTo(at) * TEXT).toFloat().coerceAtLeast(SMALLEST)
        brush.text(word, at, size, true, color)
    }

    /** A block of TNT that you see through. */
    fun charge(brush: Brush, at: BlockPos) {
        brush.box(AABB(at).deflate(0.01), Theme.red, fill = 0.4f)
        val band = AABB(at).inflate(0.002).run { AABB(minX, minY + BAND, minZ, maxX, maxY - BAND, maxZ) }
        brush.box(band, Theme.text, width = 0f, fill = 0.55f)
    }

    private const val FAR = 64.0
    private const val WIDTH = 7f

    /** A little below your eyes, as the line of Paths. */
    private const val HEIGHT = 1.35
    private const val DASH = 0.5

    /** How large a word is for each block that it is away, and at least. */
    private const val TEXT = 0.08
    private const val SMALLEST = 0.4f
    private const val BAND = 0.33
}
