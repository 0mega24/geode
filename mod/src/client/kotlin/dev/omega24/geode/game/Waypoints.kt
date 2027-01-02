package dev.omega24.geode.game

import com.mojang.blaze3d.vertex.PoseStack
import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.Scope
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.mixin.SwayInvoker
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import org.joml.Matrix4f
import org.joml.Vector4f
import kotlin.math.max
import kotlin.math.min

/** A place to go to. It shows through walls, because it is about the way and not about what is there. */
class Waypoint(
    val name: String,
    val at: BlockPos,
    val color: Int,
    val untilThere: Boolean = false,
    val isOneOfMany: Boolean = false,
) {
    val middle: Vec3 = Vec3.atCenterOf(at)

    /** Only its square, while you see what is there. */
    var isSilent = false

    /** The line that leads here. Its words stand so high that it runs through none of them. */
    var line = emptyList<Vec3>()
}

/** Squares with a name and the distance. Each module hands out its own. */
object Waypoints {
    private var marked: Waypoint? = null
    private var where = ""

    /** The place that you want to go to, while you are on its island. There is one at a time. */
    val goal get() = marked?.takeIf { Boards.place.let { here -> where == here.island || where == here.area } }

    /** How long the way to [goal] is on foot, when that is known. */
    var walk: Int? = null

    /**
     * Shows the way to this place, until you use the block there or mark another, or
     * with [untilThere] until you stand there. [where] is an island or an area.
     */
    fun mark(
        name: String,
        at: BlockPos,
        where: String = Boards.place.island,
        color: Int = Theme.aqua,
        untilThere: Boolean = false,
    ): Waypoint {
        this.where = where
        return Waypoint(name, at, color, untilThere).also { marked = it }
    }

    /** Takes the goal away, or only [which] when that is still the goal. */
    fun clear(which: Waypoint? = marked) {
        if (marked === which) marked = null
    }

    internal fun start(scope: Scope) = with(scope) {
        GameEvents.usedBlock.listen { at -> if (goal?.at?.closerThan(at, 2.0) == true) clear() }
        waypoints { listOfNotNull(goal) }
    }

    private class WaypointSource(val scope: Scope, val list: () -> List<Waypoint>)

    private var entries = emptyList<WaypointSource>()
    private val signs = ArrayList<Sign>()

    /** What all of them are called, whether you look there or not. */
    val names get() = all.map { it.name }
    val all get() = entries.flatMap { it.list() }
    private val point = Vector4f()
    private var screenX = 0
    private var screenY = 0
    private var screenWidth = 0
    private var screenHeight = 0
    private val matrix = Matrix4f()
    private val sway = PoseStack()

    /** [list] is asked in every frame, so it should only hand out what is known. */
    fun Scope.waypoints(list: () -> List<Waypoint>) {
        val entry = WaypointSource(this, list)
        entries += entry
        onStop { entries -= entry }
    }

    /** Below the HUD: a flat square on each place, with its name and the distance above it. */
    internal fun draw(graphics: GuiGraphicsExtractor) {
        if (entries.isEmpty() || !Boards.place.inSkyBlock) return
        val game = Minecraft.getInstance()
        val state = game.gameRenderer.gameRenderState()
        val camera = state.levelRenderState.cameraRenderState
        if (!camera.initialized) return
        sway.pushPose()
        (game.gameRenderer as SwayInvoker).run {
            `geode$hurt`(camera, sway)
            if (state.optionsRenderState.bobView) `geode$walk`(camera, sway)
        }
        matrix.set(camera.projectionMatrix).mul(sway.last().pose()).mul(camera.viewRotationMatrix)
        sway.popPose()
        val scale = game.window.guiScale
        val width = graphics.guiWidth() * scale
        val height = graphics.guiHeight() * scale
        signs.clear()
        screenWidth = width
        screenHeight = height
        for (entry in entries) {
            Perf.run(entry.scope, Cost.FRAME) {
                for (waypoint in entry.list()) look(waypoint, camera.pos, width, height, game.font)
            }
        }
        if (signs.isEmpty()) return
        Sign
            .arrange(
                signs,
                Hud.drawn.mapNotNull { (part, it) ->
                    if (part.isOfGame) return@mapNotNull null
                    Sign.ScreenBounds(it.left(), it.top(), it.right(), it.bottom()).times(scale)
                },
            )
        graphics.pose().pushMatrix()
        graphics.pose().scale(1f / scale, 1f / scale)
        // The nearest is drawn last, so it lies on top.
        for (sign in signs.asReversed()) graphics.draw(sign, game.font)
        graphics.pose().popMatrix()
    }

    /** Where its square stands for an [eye] there. */
    fun spot(waypoint: Waypoint, eye: Vec3): Vec3 {
        val level = Minecraft.getInstance().level
        if (level == null || !eye.closerThan(waypoint.middle, MIDDLE_FROM)) return waypoint.middle
        val shape = level.getBlockState(waypoint.at).getShape(level, waypoint.at)
        if (shape.isEmpty) return waypoint.middle
        return onSide(eye, shape.bounds().move(waypoint.at), waypoint.middle) {
            !level.getBlockState(waypoint.at.relative(it)).isSolidRender
        }
    }

    private fun look(waypoint: Waypoint, eye: Vec3, width: Int, height: Int, font: Font) {
        // Behind you.
        if (project(spot(waypoint, eye), eye) < 0.05f) return
        val x = screenX
        val y = screenY
        if (x !in -EDGE..width + EDGE || y !in -EDGE..height + EDGE) return
        val metres = waypoint.middle.distanceTo(eye)
        val way = walk?.takeIf { waypoint === marked && it > metres * DETOUR }?.let { " · $it m to walk" }.orEmpty()
        val name = if (waypoint.isSilent) "" else waypoint.name
        val distance = if (waypoint.isSilent) "" else "${metres.toInt()} m$way"
        val color = waypoint.color or 0xFF000000.toInt()
        signs += Sign(name, distance, color, metres, x, y, waypoint.isOneOfMany).apply {
            nameWidth = font.width(name) * TEXT
            distanceWidth = font.width(distance) * TEXT
            for (i in 1..waypoint.line.lastIndex) clear(this, waypoint.line[i - 1], waypoint.line[i], eye)
        }
    }

    /** Keeps the words of [sign] off this piece of a line, without what is too near to your eyes to be seen. */
    private fun clear(sign: Sign, from: Vec3, to: Vec3, eye: Vec3) {
        val first = project(from, eye)
        val last = project(to, eye)
        if (first < BEFORE_EYES && last < BEFORE_EYES) return
        val seen = ((BEFORE_EYES - first) / (last - first)).toDouble()
        project(if (first < BEFORE_EYES) from.lerp(to, seen) else from, eye)
        val x = screenX
        val y = screenY
        project(if (last < BEFORE_EYES) from.lerp(to, seen) else to, eye)
        sign.clear(x, y, screenX, screenY)
    }

    /** Puts where that is on the screen in [screenX] and [screenY], and says how far in front of you it is. */
    private fun project(at: Vec3, eye: Vec3): Float {
        matrix.transform(point.set((at.x - eye.x).toFloat(), (at.y - eye.y).toFloat(), (at.z - eye.z).toFloat(), 1f))
        screenX = ((point.x / point.w + 1) / 2 * screenWidth).toInt()
        screenY = ((1 - point.y / point.w) / 2 * screenHeight).toInt()
        return point.w
    }

    private fun GuiGraphicsExtractor.draw(sign: Sign, font: Font) {
        val size = sign.size
        val left = sign.x - size / 2
        val top = sign.y - size / 2
        fill(left, top, left + size, top + size, (sign.color and 0xFFFFFF) or 0x40000000)
        fill(left, top, left + size, top + LINE, sign.color)
        fill(left, top + size - LINE, left + size, top + size, sign.color)
        fill(left, top + LINE, left + LINE, top + size - LINE, sign.color)
        fill(left + size - LINE, top + LINE, left + size, top + size - LINE, sign.color)
        if (sign.shows == Sign.Shows.NOTHING) return
        words(font, sign.distance, sign.x - sign.distanceWidth / 2, sign.distanceTop, Theme.text)
        if (sign.shows == Sign.Shows.ALL) {
            words(font, sign.name, sign.x - sign.nameWidth / 2, sign.nameTop, sign.color)
        }
    }

    private fun GuiGraphicsExtractor.words(font: Font, text: String, x: Int, y: Int, color: Int) {
        pose().pushMatrix()
        pose().translate(x.toFloat(), y.toFloat())
        pose().scale(TEXT.toFloat(), TEXT.toFloat())
        text(font, text, 0, 0, color, true)
        pose().popMatrix()
    }

    /** A way that is about as long as the straight line is not worth a word. */
    private const val DETOUR = 1.15

    /** Blocks: nearer to your eyes a line has faded away. */
    private const val BEFORE_EYES = 0.3f

    /** In pixels of the screen, as on the look board: the edge of the square, and how large a pixel of the text is. */
    private const val LINE = 3
    private const val TEXT = 3
    private const val EDGE = 60
}

/** Blocks: so near the mark is on a side of its block, and from there on in the [middle][Waypoint.middle] of it. */
private const val SIDE_UNTIL = 8.0
private const val MIDDLE_FROM = 12.0

/** Blocks in front of a side from which the mark is all on it. */
private const val BEFORE = 0.5

/**
 * The middle of the side of [box] that you see. Of more than one the one that you are most in front of counts most, so it
 * slides from side to side as you walk around. A side with a block before it is not open, and far away it is [middle].
 */
fun onSide(eye: Vec3, box: AABB, middle: Vec3, isOpen: (Direction) -> Boolean): Vec3 {
    val away = eye.subtract(box.center)
    var sides = Vec3.ZERO
    var all = 0.0
    var most = 0.0
    for (side in Direction.entries) {
        val half = (box.max(side.axis) - box.min(side.axis)) / 2
        val before = away.get(side.axis) * side.axisDirection.step - half
        if (before <= 0 || !isOpen(side)) continue
        sides = sides.add(Vec3.ZERO.relative(side, half * before * before))
        all += before * before
        most = max(most, before)
    }
    if (all == 0.0) return middle
    val near = ((MIDDLE_FROM - eye.distanceTo(middle)) / (MIDDLE_FROM - SIDE_UNTIL)).coerceIn(0.0, 1.0)
    return middle.lerp(box.center.add(sides.scale(1 / all)), near * (most / BEFORE).coerceAtMost(1.0))
}

/** A waypoint on the screen, in pixels. Its text stands above its square. */
class Sign(
    val name: String,
    val distance: String,
    val color: Int,
    val metres: Double,
    val x: Int,
    val y: Int,
    val isOneOfMany: Boolean = false,
) {
    enum class Shows { ALL, DISTANCE, NOTHING }

    class ScreenBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        fun times(scale: Int) = ScreenBounds(left * scale, top * scale, right * scale, bottom * scale)

        fun touches(other: ScreenBounds) =
            left < other.right && other.left < right && top < other.bottom && other.top < bottom
    }

    var nameWidth = 0
    var distanceWidth = 0
    var shows = Shows.ALL
        private set
    private var isCrowded = false

    /** 38 at 11 m, 21 at 20 m; from 28 m on it stays as it is. */
    val size = (NEAR / metres).toInt().coerceIn(SMALLEST, LARGEST)
    private var bottom = y - size / 2
    val distanceTop get() = bottom - GAP - ROW
    val nameTop get() = distanceTop - ROW

    /** Lifts its words above this piece of a line, as far as there is room on the screen. */
    fun clear(fromX: Int, fromY: Int, toX: Int, toY: Int) {
        val beside = max(nameWidth, distanceWidth) / 2 + GAP
        val across = x - beside..x + beside
        if (max(fromX, toX) < across.first || min(fromX, toX) > across.last) return

        fun height(at: Int) = fromY + (toY - fromY).toLong() * (at.coerceIn(across) - fromX) / (toX - fromX)
        val highest = if (fromX == toX) min(fromY, toY) else min(height(fromX), height(toX)).toInt()
        bottom = min(bottom, highest - 2 * GAP).coerceAtLeast(min(bottom, 2 * ROW + GAP))
    }

    private fun box(width: Int, top: Int) = ScreenBounds(x - width / 2 - GAP, top, x + width / 2 + GAP, bottom)

    companion object {
        private const val NEAR = 420
        private const val SMALLEST = 15
        private const val LARGEST = 60
        private const val GAP = 6
        private const val ROW = 30

        /**
         * Sorts by distance. Where two texts would touch, the nearer keeps its own and the other only tells how far
         * it is, or nothing. There is no text under a part of the HUD. When one of many has no room for its name, only
         * the nearest of them keeps its text.
         */
        fun arrange(signs: MutableList<Sign>, hud: List<ScreenBounds>) {
            signs.sortBy { it.metres }
            write(signs, hud)
            val many = signs.filter { it.isOneOfMany }
            if (many.none { it.isCrowded }) return
            val silent = many.drop(1)
            write(signs - silent.toSet(), hud)
            silent.forEach { it.shows = Shows.NOTHING }
        }

        private fun write(signs: List<Sign>, hud: List<ScreenBounds>) {
            val taken = ArrayList<ScreenBounds>()
            for (sign in signs) {
                val all = sign.box(maxOf(sign.nameWidth, sign.distanceWidth), sign.nameTop)
                val short = sign.box(sign.distanceWidth, sign.distanceTop)
                sign.isCrowded = taken.any(all::touches)
                sign.shows = when {
                    hud.any(all::touches) -> Shows.NOTHING
                    taken.none(all::touches) -> Shows.ALL
                    taken.none(short::touches) -> Shows.DISTANCE
                    else -> Shows.NOTHING
                }
                if (sign.shows == Shows.ALL) taken += all
                if (sign.shows == Shows.DISTANCE) taken += short
            }
        }
    }
}
