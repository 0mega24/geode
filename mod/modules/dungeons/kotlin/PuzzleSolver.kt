package dev.omega24.geode.module.dungeons

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dev.omega24.geode.core.log
import dev.omega24.geode.game.Brush
import dev.omega24.geode.game.DungeonRoom
import dev.omega24.geode.game.PathDrawing
import dev.omega24.geode.game.PathLook
import dev.omega24.geode.game.PathStyle
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.util.ARGB
import net.minecraft.util.Util
import net.minecraft.world.entity.PositionMoveRotation
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.util.concurrent.CompletableFuture

/**
 * The answer to the puzzle of one room. It shows what to do and never does it. All places are counted from the corner
 * of the room as it is stored, like those of Skyblocker and Odin.
 */
abstract class PuzzleSolver(protected val level: ClientLevel, protected val room: DungeonRoom) {
    /** Five times a second while you are in the room. */
    open fun look() {}

    open fun tick() {}

    open fun serverTick() {}

    /** You clicked this block of the world. */
    open fun used(at: BlockPos) {}

    open fun heard(line: String) {}

    /** The server put you somewhere else. */
    open fun jumped(to: PositionMoveRotation) {}

    /** In each frame, so only what is known. */
    abstract fun Brush.draw()

    protected fun world(x: Int, y: Int, z: Int): BlockPos = room.place(BlockPos(x, y, z))

    protected fun state(x: Int, y: Int, z: Int): BlockState = level.getBlockState(world(x, y, z))

    protected fun block(x: Int, y: Int, z: Int): Block = state(x, y, z).block

    /** The room between these two heights, for what stands in it. */
    protected fun space(low: Int, high: Int) = AABB.encapsulatingFullBlocks(world(0, low, 0), world(LAST, high, LAST))

    protected val isLoaded get() = listOf(0 to 0, 0 to LAST, LAST to 0, LAST to LAST).all { (x, z) ->
        level.isLoaded(world(x, 0, z))
    }

    /** What to do now. With [through] you also see it behind blocks. */
    protected fun Brush.now(box: AABB, text: String = "", through: Boolean = false) {
        box(box.inflate(OUT), Theme.green, fill = NOW, through = through)
        label(text, box.top, Theme.green, through)
    }

    /** What comes after that. */
    protected fun Brush.after(box: AABB, text: String = "", through: Boolean = false) {
        box(box.inflate(OUT), DIM, fill = AFTER, through = through)
        label(text, box.top, DIM, through)
    }

    /** As large from afar as from [NEAR] blocks away. Of several, each [row] is over the one before. */
    protected fun Brush.label(text: String, at: Vec3, color: Int, through: Boolean = false, row: Int = 0) {
        if (text.isEmpty()) return
        val size = (at.distanceTo(eye) / NEAR).coerceAtLeast(1.0)
        text(text, at.add(0.0, row * ROW * size, 0.0), SIZE * size.toFloat(), through, color)
    }

    /** Right above it. */
    protected val AABB.top get() = Vec3(center.x, maxY + ABOVE, center.z)

    /** A way through [points] of which you are at the one before [next]. */
    protected fun Brush.way(from: Vec3, points: List<Vec3>, next: Int = 0, through: Boolean = false) =
        PathDrawing(this, PathStyle.LINE, look(through)).draw(from, points, next, goal = null)

    protected companion object {
        const val LAST = 30
        private const val OUT = 0.01
        private const val ABOVE = 0.4
        private const val NOW = 0.4f
        private const val AFTER = 0.1f
        private const val SIZE = 0.4f
        private const val ROW = 0.45
        private const val NEAR = 5.0
        private const val FAR = 16.0
        private const val WIDTH = 7f
        private const val LOW = 0.15
        val DIM get() = ARGB.multiplyAlpha(Theme.green, 0.5f)

        private fun look(through: Boolean) = PathLook(Theme.green, FAR, WIDTH, moves = true, through, LOW)

        /** A table of `puzzles`, whose licence stands beside it. */
        inline fun <reified T> table(name: String): T =
            PuzzleSolver::class.java.getResourceAsStream("/puzzles/$name.json").use {
                Gson().fromJson(checkNotNull(it).reader(), object : TypeToken<T>() {}.type)
            }

        /** Thinks beside the game and tells of it in the game. */
        fun <T : Any> beside(think: () -> T, done: (T?) -> Unit) {
            CompletableFuture.supplyAsync(think, Util.backgroundExecutor()).whenCompleteAsync({ found: T?, error ->
                if (error != null) log.error("A puzzle was not solved", error)
                done(found)
            }, Minecraft.getInstance())
        }
    }
}
