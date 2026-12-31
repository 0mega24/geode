package dev.omega24.geode.module.flowstate

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.MixinEvents.BlockSaid
import dev.omega24.geode.game.Stat
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks

/**
 * Counts the blocks that you break, also those that go with the one you hit. The server says it with a sound and then
 * the block, in turns. After MiningApi of SkyHanni (LGPL-2.1). [broken] gets how many went at once.
 */
class Breaks(private val now: () -> Long, private val broken: (Int) -> Unit) {
    private class Gone(val at: BlockPos, val block: Block, val time: Long, var isSure: Boolean)

    private enum class Next { FIRST_SOUND, BLOCK, SOUND }

    private val clicked = HashMap<BlockPos, Long>()
    private var hit: Pair<BlockPos, Block>? = null
    private var hitTime = NEVER
    private val gone = ArrayList<Gone>()
    private var next = Next.FIRST_SOUND
    private var began = NEVER
    private var first: BlockPos? = null
    private var isQuiet = false
    private var blastUsed = NEVER
    private var isBlasting = false

    fun click(at: BlockPos, block: Block) {
        clicked[at] = now()
        hit = at to block
        hitTime = now()
    }

    fun sound(name: String, pitch: Float, at: BlockPos) {
        if (name == EXPLOSION && now() - blastUsed < BLAST) isBlasting = true
        if (name !in SOUNDS || isInBlast()) return
        when (next) {
            Next.FIRST_SOUND -> if (if (name == ORB) isQuietHit() else pitch == PITCH && at in clicked) begin(name, at)
            Next.SOUND -> confirm()
            Next.BLOCK -> Unit
        }
    }

    /** Metal blocks have no sound of their own, only that of the experience. */
    private fun isQuietHit() = now() - hitTime <= CLICK && hit?.second in QUIET

    private fun begin(name: String, at: BlockPos) {
        isQuiet = name == ORB
        first = at.takeUnless { isQuiet }
        began = now()
        next = Next.BLOCK
    }

    private fun confirm() {
        gone.lastOrNull()?.isSure = true
        next = Next.BLOCK
    }

    fun change(said: BlockSaid) {
        val was = said.was.block
        val isGone = said.was != said.now && was !in EMPTY && (said.now.block in EMPTY || said.now.block == TITANIUM)
        if (!isGone || isInBlast() || now() - began > TOGETHER) return
        if (said.at == first) {
            gone += Gone(said.at, was, now(), true)
            finish()
        } else if (next == Next.BLOCK && (!isQuiet || was in QUIET) && gone.none { it.at == said.at }) {
            gone += Gone(said.at, was, now(), false)
            next = Next.SOUND
        }
    }

    /** Pickobulus tells its number itself. */
    fun hear(line: String) {
        if (BLAST_USED.containsMatchIn(line)) {
            blastUsed = now()
            isBlasting = false
            return
        }
        val count = BLAST_DONE.find(line)?.groupValues?.get(1)
        if (count == null && !BLAST_FAILED.containsMatchIn(line)) return
        if (count != null && now() - blastUsed < BLAST) broken(Stat.number(count).toInt())
        blastUsed = NEVER
        isBlasting = false
    }

    private fun isInBlast() = isBlasting && now() - blastUsed < BLAST_BREAKS

    fun tick() {
        clicked.values.removeIf { now() - it >= LONGEST }
        gone.removeIf { now() - it.time >= FORGET }
        if (next == Next.FIRST_SOUND || now() - began <= WAIT) return
        if (isQuiet) finish() else reset()
    }

    private fun finish() {
        val sure = gone.firstOrNull { it.isSure }
        val count = gone.count { if (isQuiet) it.block == sure?.block else it.isSure }
        reset()
        gone.clear()
        if (sure == null) return clicked.clear()
        clicked.values.removeIf { it <= sure.time }
        hit = null
        broken(count)
    }

    private fun reset() {
        next = Next.FIRST_SOUND
        began = NEVER
        first = null
        isQuiet = false
    }

    fun clear() {
        reset()
        clicked.clear()
        gone.clear()
        hit = null
        blastUsed = NEVER
        isBlasting = false
    }

    private companion object {
        const val NEVER = 0L
        const val CLICK = 1_000L
        const val TOGETHER = 100L
        const val WAIT = 200L
        const val FORGET = 5_000L
        const val LONGEST = 10_000L
        const val BLAST = 5_000L
        const val BLAST_BREAKS = 2_000L

        /** The sound of a block that you broke, and not one of a step or of others. */
        const val PITCH = 0.7936508f
        const val ORB = "entity.experience_orb.pickup"
        const val EXPLOSION = "entity.generic.explode"
        val SOUNDS = setOf("glass", "stone", "gravel", "wool").map { "block.$it.break" } + ORB + "block.metal.place"
        val EMPTY = setOf(Blocks.AIR, Blocks.BEDROCK)
        val QUIET = setOf(
            Blocks.IRON_BLOCK,
            Blocks.GOLD_BLOCK,
            Blocks.REDSTONE_BLOCK,
            Blocks.EMERALD_BLOCK,
            Blocks.DIAMOND_BLOCK,
        )

        /** Mithril can turn into it when it breaks. */
        val TITANIUM: Block = Blocks.POLISHED_DIORITE
        val BLAST_USED by HypixelValues.pattern("mining.pickobulus_used")
        val BLAST_DONE by HypixelValues.pattern("mining.pickobulus_done")
        val BLAST_FAILED by HypixelValues.pattern("mining.pickobulus_failed")
    }
}
