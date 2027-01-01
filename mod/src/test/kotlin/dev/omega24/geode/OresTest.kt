package dev.omega24.geode

import dev.omega24.geode.game.Location
import dev.omega24.geode.module.highlights.Ores
import net.minecraft.SharedConstants
import net.minecraft.core.BlockPos
import net.minecraft.server.Bootstrap
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.EmptyBlockGetter
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockState
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Which blocks a commission wants. The names are recorded, or from getComMax of SkyblockTweaks (LGPL-3.0). */
class OresTest {
    init {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
    }

    /** The commission and the area that you are in. */
    @TestFactory
    fun `a commission wants an ore`() = table(
        ("Mithril Miner" to "Royal Mines") gives "Mithril",
        ("Titanium Miner" to "Royal Mines") gives "Titanium",
        ("Royal Mines Mithril" to "Royal Mines") gives "Mithril",
        ("Rampart's Quarry Titanium" to "Rampart's Quarry") gives "Titanium",
        // Only what is mined there counts.
        ("Royal Mines Mithril" to "Upper Mines") gives null,
        ("Umber Collector" to "Glacite Tunnels") gives "Umber",
        ("Tungsten Collector" to "Glacite Tunnels") gives "Tungsten",
        ("Glacite Collector" to "Glacite Tunnels") gives "Glacite",
        ("Onyx Gemstone Collector" to "Glacite Tunnels") gives "Onyx",
        ("Ruby Gemstone Collector" to "Jungle") gives "Ruby",
        ("2x Mithril Powder Collector" to "Royal Mines") gives null,
        ("Hard Stone Miner" to "Jungle") gives null,
        ("Glacite Walker Slayer" to "Great Ice Wall") gives null,
        ("Jade Crystal Hunter" to "Jungle") gives null,
        ("Lucky Raffle" to "Royal Mines") gives null,
    ) { (task, area) -> Ores.wanted(task, area) }

    private fun looks(ore: String, island: String, isGray: Boolean) =
        Ores.looks(setOf(ore), Location(island, ""), DyeColor.PINK, isGray)

    private fun Map<BlockState, BlockState>.shown(block: Block) = this[block.defaultBlockState()]?.block

    @Test
    fun `hard stone of the Hollows is no mithril`() {
        val mines = looks("Mithril", "Dwarven Mines", false)
        val hollows = looks("Mithril", "Crystal Hollows", false)
        for (block in listOf(Blocks.WOOL.gray(), Blocks.DYED_TERRACOTTA.cyan())) {
            assertEquals(Blocks.WOOL.pink(), mines.shown(block))
            assertEquals(null, hollows.shown(block))
        }
        assertEquals(Blocks.WOOL.pink(), hollows.shown(Blocks.PRISMARINE))
        assertEquals(emptyMap(), looks("Mithril", "Hub", true), "no ore of the Hub")
    }

    @Test
    fun `the others are gray only when you want it`() {
        val red = Blocks.STAINED_GLASS.red()
        val orange = Blocks.STAINED_GLASS.orange()
        val alone = looks("Ruby", "Crystal Hollows", false)
        assertEquals(listOf(Blocks.STAINED_GLASS.pink(), null), listOf(alone.shown(red), alone.shown(orange)))
        val both = looks("Ruby", "Crystal Hollows", true)
        assertEquals(
            listOf(Blocks.STAINED_GLASS.pink(), Blocks.STAINED_GLASS.gray()),
            listOf(red, orange).map { both.shown(it) },
        )
    }

    /** With another shape you would see through a wall where its hidden sides are. */
    @Test
    fun `the picture fills as much as the block`() {
        val all = listOf("Crystal Hollows" to "Ruby", "Dwarven Mines" to "Mithril", "Mineshaft" to "Umber")
            .map { (island, ore) -> looks(ore, island, true) }
        for ((real, shown) in all.flatMap { it.entries }) {
            fun BlockState.shape() = getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs()
            assertEquals(real.shape(), shown.shape(), "$real as $shown")
            assertEquals(real.canOcclude(), shown.canOcclude(), "$real as $shown")
        }
        assertTrue(all.all { it.isNotEmpty() })
    }
}
