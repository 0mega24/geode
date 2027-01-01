package dev.omega24.geode.module.highlights

import dev.omega24.geode.game.Location
import dev.omega24.geode.game.Routes
import net.minecraft.world.item.DyeColor
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.StainedGlassBlock
import net.minecraft.world.level.block.StainedGlassPaneBlock
import net.minecraft.world.level.block.state.BlockState

/**
 * Which blocks a commission wants, and which others of that map are ores too. From OreBlock, OreType and
 * MiningCommissionsBlocksColor of SkyHanni (LGPL-2.1).
 */
object Ores {
    private const val HOLLOWS = "Crystal Hollows"
    private const val MINESHAFT = "Mineshaft"
    private val GEMS = mapOf(
        "Ruby" to DyeColor.RED,
        "Amber" to DyeColor.ORANGE,
        "Amethyst" to DyeColor.PURPLE,
        "Jade" to DyeColor.LIME,
        "Sapphire" to DyeColor.LIGHT_BLUE,
        "Topaz" to DyeColor.YELLOW,
        "Jasper" to DyeColor.MAGENTA,
        "Opal" to DyeColor.WHITE,
        "Aquamarine" to DyeColor.BLUE,
        "Citrine" to DyeColor.BROWN,
        "Onyx" to DyeColor.BLACK,
        "Peridot" to DyeColor.GREEN,
    ).mapValues { (_, dye) -> listOf(Blocks.STAINED_GLASS.pick(dye), Blocks.STAINED_GLASS_PANE.pick(dye)) }

    private val RICH_MITHRIL =
        listOf(Blocks.PRISMARINE, Blocks.PRISMARINE_BRICKS, Blocks.DARK_PRISMARINE, Blocks.WOOL.lightBlue())
    private val MINES = mapOf(
        "Mithril" to RICH_MITHRIL + Blocks.WOOL.gray() + Blocks.DYED_TERRACOTTA.cyan(),
        "Titanium" to listOf(Blocks.POLISHED_DIORITE),
    )
    private val TUNNELS = MINES + GEMS + mapOf(
        "Umber" to listOf(Blocks.TERRACOTTA, Blocks.DYED_TERRACOTTA.brown(), Blocks.SMOOTH_RED_SANDSTONE),
        "Tungsten" to listOf(Blocks.INFESTED_COBBLESTONE, Blocks.CLAY),
        "Glacite" to listOf(Blocks.PACKED_ICE),
    )

    /** `Cliffside Veins Mithril` counts only there, `Mithril Miner` everywhere. */
    private val METAL = Regex("^(?:(.+) )?(Mithril|Titanium)(?: Miner| Everywhere)?$")
    private val COLLECTOR = Regex("^(\\w+)(?: Gemstone)? Collector$")

    /** The ore that [commission] wants in this [area]; null for none. */
    fun wanted(commission: String, area: String): String? {
        val metal = METAL.find(commission)
        if (metal != null) {
            val (place, ore) = metal.destructured
            return ore.takeIf { place.isEmpty() || place == area }
        }
        return COLLECTOR
            .find(commission)
            ?.groupValues
            ?.get(1)
            ?.takeIf(TUNNELS::contains)
    }

    /** In the Hollows gray wool and cyan terracotta are hard stone, and the tungsten of a mineshaft looks like cobble. */
    private fun of(place: Location): Map<String, List<Block>> = when {
        place.island == HOLLOWS -> GEMS + ("Mithril" to RICH_MITHRIL)
        place.island == MINESHAFT -> TUNNELS + ("Tungsten" to listOf(Blocks.COBBLESTONE, Blocks.CLAY))
        Routes.fileOf(place) == Routes.TUNNELS -> TUNNELS
        Routes.fileOf(place) == "dwarven_mines" -> MINES
        else -> emptyMap()
    }

    /** What each block of the [wanted] ores looks like at this [place], and with [isGray] what the others do. */
    fun looks(wanted: Set<String>, place: Location, dye: DyeColor, isGray: Boolean): Map<BlockState, BlockState> {
        val here = of(place)
        if (here.keys.none(wanted::contains)) return emptyMap()
        return here
            .filterKeys { isGray || it in wanted }
            .flatMap { (ore, blocks) -> blocks.map { it to dyed(it, if (ore in wanted) dye else DyeColor.GRAY) } }
            .filter { (real, shown) -> real !== shown }
            .flatMap { (real, shown) -> real.stateDefinition.possibleStates.map { it to shown.withPropertiesOf(it) } }
            .toMap()
    }

    private fun dyed(block: Block, dye: DyeColor) = when (block) {
        is StainedGlassBlock -> Blocks.STAINED_GLASS
        is StainedGlassPaneBlock -> Blocks.STAINED_GLASS_PANE
        else -> Blocks.WOOL
    }.pick(dye)
}
