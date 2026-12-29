package dev.omega24.geode.module.outline

import dev.omega24.geode.data.Values
import dev.omega24.geode.game.Ability
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Stats
import dev.omega24.geode.game.skyId
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.Vec3i
import net.minecraft.tags.BlockTags
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import java.util.ArrayDeque

/**
 * The blocks that one use of the tool in your hand would take or place. The shapes are from CustomItemEffects of
 * NotEnoughUpdates (LGPL-3.0), BlockZapperOverlay of Firmament (GPL-3.0) and PickobulusHelper of Skyblocker
 * (LGPL-3.0). It only shows them, and those behind other blocks stay behind them.
 */
object Reach {
    private const val ZAPPER = 164
    private const val WAND = 241
    private const val PICKOBULUS = 20.0

    /** The ability starts a bit above your eyes; the number is from Skyblocker. */
    private const val ABOVE_EYES = 0.53625

    fun blocks(player: Player, level: ClientLevel): Collection<BlockPos> {
        val stack = player.mainHandItem
        if (stack.isEmpty) return emptyList()
        if (Ability.on(stack) == "Pickobulus") {
            if (Ability.name == "Pickobulus" && Ability.seconds(System.currentTimeMillis()) > 0) return emptyList()
            val start = player.eyePosition.add(0.0, ABOVE_EYES, 0.0)
            val end = start.add(player.lookAngle.scale(PICKOBULUS))
            val hit = level.clip(ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
            return if (hit.type == HitResult.Type.BLOCK) pickobulus(level, hit.blockPos) else emptyList()
        }
        val hit = Minecraft.getInstance().hitResult as? BlockHitResult ?: return emptyList()
        if (hit.type != HitResult.Type.BLOCK) return emptyList()
        return when (stack.skyId) {
            "JUNGLE_AXE" -> tree(level, hit.blockPos, 10)
            "TREECAPITATOR_AXE" -> tree(level, hit.blockPos, 35)
            in SWEEPERS -> tree(level, hit.blockPos, logs(level.getBlockState(hit.blockPos)))
            "BLOCK_ZAPPER" -> if (isHome) zapper(level, hit.blockPos) else emptyList()
            "BUILDERS_WAND" -> if (isHome) wand(level, hit.blockPos, hit.direction) else emptyList()
            "INFINIDIRT_WAND" -> listOf(hit.blockPos.relative(hit.direction)).filter { level.getBlockState(it).isAir }
            else -> emptyList()
        }
    }

    /** How many logs one hit takes with your Sweep, as the tab list tells it. */
    private fun logs(log: BlockState): Int {
        val sweep = Stats.tab.sections
            .flatMap { it.lines }
            .firstNotNullOfOrNull { SWEEP.find(it.replace(CODES, "")) }
            ?.groupValues
            ?.get(1)
            ?.replace(",", "")
            ?.toIntOrNull() ?: return 1
        return logs(log.block, sweep)
    }

    /** From SweepOverlay of Skyblocker (LGPL-3.0): the Sweep that each further log needs. */
    fun logs(log: Block, sweep: Int): Int {
        val steps = when (log) {
            Blocks.STRIPPED_SPRUCE_LOG, Blocks.STRIPPED_SPRUCE_WOOD -> FIG
            Blocks.MANGROVE_LOG, Blocks.MANGROVE_WOOD -> MANGROVE
            in HELIX_LOGS -> HELIX
            else -> return (1 + sweep).coerceAtMost(MOST_SOFT)
        }
        return steps.count { it <= sweep }
    }

    private val isHome get() = Boards.place.island == "Private Island"

    /** Logs that touch, also at an edge or a corner, the nearest first. */
    fun tree(level: BlockGetter, start: BlockPos, most: Int) = flood(start, most, AROUND) {
        level.getBlockState(it).`is`(BlockTags.LOGS)
    }

    /** The same block, side to side, but not under a plant. */
    fun zapper(level: BlockGetter, start: BlockPos): Set<BlockPos> {
        val block = level.getBlockState(start).block
        return flood(start, ZAPPER, Direction.entries.map { it.unitVec3i }) {
            level.getBlockState(it).block === block && block !in NOT_ZAPPED &&
                level.getBlockState(it.above()).block !in NOT_ZAPPED
        }
    }

    /** The free places on that side of a wall of one block; that is where the new ones go. */
    fun wand(level: BlockGetter, start: BlockPos, side: Direction): List<BlockPos> {
        val state = level.getBlockState(start)
        val flat = Direction.entries.filter { it.axis != side.axis }.map { it.unitVec3i }
        return flood(start, WAND, flat) {
            level.getBlockState(it) == state && level.getBlockState(it.relative(side)).isAir
        }.map { it.relative(side) }
    }

    /** Six by six by six, but only what touches air. */
    fun pickobulus(level: BlockGetter, middle: BlockPos): List<BlockPos> = BlockPos
        .betweenClosed(middle.offset(-3, -3, -3), middle.offset(2, 2, 2))
        // The game hands out one and the same object for all of them.
        .map { it.immutable() }
        .filter { pos ->
            val state = level.getBlockState(pos)
            breaks(state) && Direction.entries.any { level.getBlockState(pos.relative(it)).isAir }
        }

    /** Hypixel puts carpets into the veins, and none of them breaks; after CarpetHighlighter of Skyblocker (LGPL-3.0). */
    private fun breaks(state: BlockState) = !state.isAir && state.block !== Blocks.BEDROCK &&
        state.fluidState.isEmpty && !state.`is`(BlockTags.WOOL_CARPETS)

    private fun flood(
        start: BlockPos,
        most: Int,
        steps: List<Vec3i>,
        fits: (BlockPos) -> Boolean,
    ): Set<BlockPos> {
        if (!fits(start)) return emptySet()
        val found = linkedSetOf(start)
        val open = ArrayDeque(listOf(start))
        while (open.isNotEmpty()) {
            val at = open.removeFirst()
            for (step in steps) {
                if (found.size >= most) return found
                val next = at.offset(step)
                if (next !in found && fits(next)) {
                    found += next
                    open += next
                }
            }
        }
        return found
    }

    private val SWEEP by Values.pattern("tab_list.sweep")
    private val CODES = Regex("§.")
    private const val MOST_SOFT = 36
    private val SWEEPERS = setOf(
        "FIG_AXE",
        "FIGSTONE_AXE",
        "HELIX_CHOPPER",
        "ROOKIE_AXE",
        "PROMISING_AXE",
        "SWEET_AXE",
        "EFFICIENT_AXE",
    )
    private val HELIX_LOGS by lazy {
        setOf(
            Blocks.STRIPPED_BIRCH_LOG,
            Blocks.STRIPPED_BIRCH_WOOD,
            Blocks.STRIPPED_MANGROVE_LOG,
            Blocks.STRIPPED_MANGROVE_WOOD,
        )
    }
    private val FIG =
        listOf(7, 9, 11, 16, 21, 26, 34, 42, 50, 62, 74, 86, 102, 118, 134, 154, 174, 194, 214, 234)
    private val MANGROVE =
        listOf(50, 55, 60, 75, 90, 105, 130, 155, 180, 230, 280, 330, 405, 480, 555, 655, 755, 855, 955, 1055)
    private val HELIX =
        listOf(
            150,
            160,
            170,
            200,
            230,
            260,
            320,
            380,
            440,
            540,
            640,
            740,
            890,
            1040,
            1190,
            1390,
            1590,
            1790,
            1990,
            2190,
        )

    private val AROUND = BlockPos
        .betweenClosed(-1, -1, -1, 1, 1, 1)
        .map { it.immutable() }
        .filter { it != BlockPos.ZERO }

    private val NOT_ZAPPED: Set<Block> by lazy {
        setOf(
            Blocks.WHEAT,
            Blocks.CARROTS,
            Blocks.POTATOES,
            Blocks.PUMPKIN,
            Blocks.PUMPKIN_STEM,
            Blocks.MELON,
            Blocks.MELON_STEM,
            Blocks.CACTUS,
            Blocks.SUGAR_CANE,
            Blocks.NETHER_WART,
            Blocks.TALL_GRASS,
            Blocks.SUNFLOWER,
            Blocks.FARMLAND,
            Blocks.BREWING_STAND,
            Blocks.SNOW,
            Blocks.RED_MUSHROOM,
            Blocks.BROWN_MUSHROOM,
        )
    }
}
