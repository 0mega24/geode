package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.log
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.gizmos.GizmoStyle
import net.minecraft.gizmos.Gizmos
import net.minecraft.gizmos.TextGizmo
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.sqrt

/** A place to go to. It shows through walls, because it is about the way and not about what is there. */
class Waypoint(val name: String, val at: BlockPos, val color: Int) {
    val middle: Vec3 = Vec3.atCenterOf(at)
}

/** Boxes with a name and the distance, in the world. Each module hands out its own. */
object Waypoints {
    private val sources = LinkedHashMap<Scope, () -> List<Waypoint>>()

    /** [list] is asked in every frame, so it should only hand out what is known. */
    fun Scope.waypoints(list: () -> List<Waypoint>) {
        sources[this] = list
        onStop { sources.remove(this) }
    }

    internal fun start() =
        LevelExtractionEvents.END_EXTRACTION.register {
            if (sources.isEmpty() || !Boards.place.inSkyBlock) return@register
            val game = Minecraft.getInstance()
            val eye = game.gameRenderer.mainCamera().position()
            game.levelRenderer.collectPerFrameRenderThreadGizmos().use {
                for ((scope, list) in sources.toList()) {
                    try {
                        list().forEach { draw(it, eye) }
                    } catch (e: RuntimeException) {
                        log.error("The waypoints of {} failed", scope.name, e)
                        scope.fail(e)
                    }
                }
            }
        }

    /** Fog hides what is far, so that is drawn at [NEAR] and smaller, which looks the same. */
    private fun draw(waypoint: Waypoint, eye: Vec3) {
        val distance = waypoint.middle.distanceTo(eye)
        val share = (NEAR / distance).coerceAtMost(1.0)

        fun near(point: Vec3) = eye.add(point.subtract(eye).scale(share))
        val solid = waypoint.color or 0xFF000000.toInt()
        val style = GizmoStyle.strokeAndFill(solid, LINE, waypoint.color and 0xFFFFFF or FILL)
        val box = AABB.ofSize(near(waypoint.middle), share, share, share)
        Gizmos.cuboid(box, style).setAlwaysOnTop()
        if (distance > TALL) {
            val top = waypoint.middle.add(0.0, 0.5, 0.0)
            Gizmos.line(near(top), near(top.add(0.0, HEIGHT, 0.0)), solid, LINE).setAlwaysOnTop()
        }
        // Far away the name grows, so it can always be read.
        val scale = (sqrt(distance) * GROWTH).coerceAtLeast(LEAST)
        val text = "§f${waypoint.name} §7${distance.toInt()}m"
        val spot = near(waypoint.middle.add(0.0, 0.8 + (if (share < 1) FAR_TEXT / share else scale), 0.0))
        val size = TextGizmo.Style.forColorAndCentered(-1).withScale((if (share < 1) FAR_TEXT else scale).toFloat())
        Gizmos.billboardText(text, spot, size).setAlwaysOnTop()
    }

    private const val LINE = 2.5f
    private const val FILL = 0x40000000
    private const val TALL = 12.0
    private const val HEIGHT = 60.0
    private const val NEAR = 32.0
    private const val GROWTH = 0.22
    private const val LEAST = 0.4
    private const val FAR_TEXT = 1.7
}
