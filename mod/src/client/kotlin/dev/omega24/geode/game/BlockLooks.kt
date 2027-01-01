package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.block.state.BlockState

/**
 * Blocks with the picture of another block. Nothing but the picture changes: the shape, the light and which sides are
 * hidden go by the real block, so you never see more of them than before. After MiningCommissionsBlocksColor of
 * SkyHanni (LGPL-2.1), which draws the whole world anew for it; here only the parts that have such a block are.
 */
object BlockLooks {
    /** The threads that build the world read it while the game runs, so it is replaced and never changed. */
    @Volatile
    private var looks = emptyMap<BlockState, BlockState>()

    /** What looks different since the world was last drawn, and where that is still to be looked for, the nearest first. */
    private val changed = HashSet<BlockState>()
    private val chunks = ArrayDeque<ChunkPos>()

    /** How many parts of the world were drawn anew. */
    var redrawn = 0
        private set

    /** Whether all of the world that you see is looked through. */
    val isDone get() = changed.isEmpty()

    fun of(block: BlockState) = looks[block] ?: block

    /** From now on each block of [new] has the picture of the one beside it. The same again costs nothing. */
    fun show(new: Map<BlockState, BlockState>) {
        val old = looks
        if (new == old) return
        looks = new
        changed += (old.keys + new.keys).filter { old[it] !== new[it] }
        chunks.clear()
        val game = Minecraft.getInstance()
        val here = game.player?.chunkPosition() ?: return
        val far = game.options.effectiveRenderDistance
        chunks += (-far..far)
            .flatMap { x -> (-far..far).map { z -> ChunkPos(here.x + x, here.z + z) } }
            .sortedBy(here::distanceSquared)
    }

    internal fun start(scope: Scope) = with(scope) {
        GameEvents.world.listen { chunks.clear() }
        GameEvents.tick.listen { Minecraft.getInstance().level?.let(::tick) }
    }

    private fun tick(level: ClientLevel) {
        if (changed.isEmpty()) return
        repeat(minOf(AT_ONCE, chunks.size)) { redraw(level, chunks.removeFirst()) }
        if (chunks.isEmpty()) changed.clear()
    }

    private fun redraw(level: ClientLevel, at: ChunkPos) {
        val chunk = level.getChunk(at.x, at.z)
        chunk.sections.forEachIndexed { i, section ->
            if (section.hasOnlyAir() || !section.maybeHas(changed::contains)) return@forEachIndexed
            val y = level.getSectionYFromSectionIndex(i)
            level.setSectionRangeDirty(at.x, y, at.z, at.x, y, at.z)
            redrawn++
        }
    }

    /** Chunks in a tick: all that you see with a view of 12 is through in a second. */
    private const val AT_ONCE = 32
}
