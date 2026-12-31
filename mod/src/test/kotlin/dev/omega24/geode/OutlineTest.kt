package dev.omega24.geode

import dev.omega24.geode.module.outline.Etherwarp
import dev.omega24.geode.module.outline.Reach
import net.minecraft.SharedConstants
import net.minecraft.core.BlockPos
import net.minecraft.server.Bootstrap
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class OutlineTest {
    /** Air with some blocks in it. */
    private class World(private val blocks: Map<BlockPos, Block>) : BlockGetter {
        override fun getBlockState(at: BlockPos): BlockState = (blocks[at] ?: Blocks.AIR).defaultBlockState()

        override fun getFluidState(at: BlockPos) = getBlockState(at).fluidState

        override fun getBlockEntity(at: BlockPos): BlockEntity? = null

        override fun getHeight() = 256

        override fun getMinY() = 0
    }

    @BeforeTest
    fun start() {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
    }

    @Test
    fun `a chest, a lever or a trapdoor takes the click before the etherwarp`() {
        val taken = listOf(Blocks.CHEST, Blocks.LEVER, Blocks.STONE_BUTTON, Blocks.OAK_TRAPDOOR, Blocks.STONE)
            .filter { Etherwarp.takesClick(it.defaultBlockState()) }
        assertEquals(listOf(Blocks.CHEST, Blocks.LEVER, Blocks.STONE_BUTTON, Blocks.OAK_TRAPDOOR), taken)
    }

    @Test
    fun `an etherwarp stops at a sign and at a banner, not at a torch`() {
        fun hit(block: Block): Int? {
            val world = World(mapOf(BlockPos(3, 1, 0) to block, BlockPos(6, 1, 0) to Blocks.STONE))
            return Etherwarp.walk(world, Vec3(0.5, 1.5, 0.5), Vec3(9.5, 1.5, 0.5))?.at?.x
        }
        assertEquals(3, hit(Blocks.OAK_SIGN))
        assertEquals(3, hit(Blocks.BANNER.white()))
        assertEquals(6, hit(Blocks.REDSTONE_TORCH))
    }

    @Test
    fun `in the old mines Pickobulus takes only what can be mined there`() {
        val world = World(
            mapOf(
                BlockPos(0, 0, 0) to Blocks.PRISMARINE,
                BlockPos(2, 0, 0) to Blocks.OAK_PLANKS,
                BlockPos(0, 2, 0) to Blocks.STAINED_GLASS.red(),
            ),
        )
        assertEquals(3, Reach.pickobulus(world, BlockPos.ZERO, onlyOres = false).size)
        assertEquals(2, Reach.pickobulus(world, BlockPos.ZERO, onlyOres = true).size)
    }
}
