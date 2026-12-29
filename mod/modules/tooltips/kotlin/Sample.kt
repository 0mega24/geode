package dev.omega24.geode.module.tooltips

import dev.omega24.geode.game.Tooltip
import dev.omega24.geode.hud.Theme
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.CustomData

/** An item that nobody has, with something of each kind that a card can show. */
fun sample(): Tooltip {
    val data = CompoundTag().apply {
        putString("id", "SAMPLE")
        putString("drill_part_engine", "titanium_drill_engine")
        put("enchantments", CompoundTag().apply { putInt("efficiency", 5) })
        put("gems", CompoundTag().apply { putString("AMBER_0", "FINE") })
    }
    val stack = ItemStack(Items.DIAMOND_PICKAXE).apply { set(DataComponents.CUSTOM_DATA, CustomData.of(data)) }
    return Tooltip(stack, LINES.mapTo(mutableListOf(), Theme::paint))
}

private val LINES =
    """
    §dSample Drill §6✪✪
    §7Damage: §c+75
    §7Mining Speed: §6+1,960 §9(+75)
    §7Wheat Fortune: §6+40
    §7Gemstones: §9[§6${'\uE015'}§9] §8[§7${'\uE053'}§8]

    §9Efficiency V§9, §9Experience IV, §9Fortune IV, §d§lFlowstate III

    §aTitanium Drill Engine
    §6+150${'\uE015'} Mining Speed

    §7Fuel: §26,798§8/25k

    §6Ability: Pickobulus  §e§lRIGHT CLICK
    §7Throw your pickaxe to create an
    §7explosion that mines §6+5${'\uE053'} Mining Fortune§7.
    §8Cooldown: §a50s

    §8This item can be reforged!
    §d§lMYTHIC DRILL
    """.trimIndent().lines()
