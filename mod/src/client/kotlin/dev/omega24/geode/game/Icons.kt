package dev.omega24.geode.game

import dev.omega24.geode.data.SkyItems
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** A picture for a command, such as `/craft`. */
object Icons {
    // shortcut: the game's own items until the user has drawn the icons.
    private val ICONS: Map<String, Item> = mapOf(
        "storage" to Items.ENDER_CHEST,
        "loadouts" to Items.DIAMOND_PICKAXE,
        "loadout" to Items.DIAMOND_PICKAXE,
        "pets" to Items.BONE,
        "warps" to Items.ENDER_PEARL,
        "bz" to Items.GOLD_INGOT,
        "ah" to Items.GOLDEN_HORSE_ARMOR,
        "geode" to Items.BOOK,
        "craft" to Items.CRAFTING_TABLE,
        "wardrobe" to Items.LEATHER_CHESTPLATE,
        "ec" to Items.ENDER_CHEST,
        "skills" to Items.DIAMOND_SWORD,
        "hotm" to Items.EMERALD,
        "hotf" to Items.OAK_SAPLING,
        "warp" to Items.ENDER_PEARL,
        "sbmenu" to Items.NETHER_STAR,
        "quests" to Items.WRITABLE_BOOK,
    )

    fun of(command: String): ItemStack {
        val word = command.removePrefix("/").substringBefore(' ')
        ICONS[word]?.let { return ItemStack(it) }
        return if (word == "sacks") SkyItems.stack("LARGE_ENCHANTED_MINING_SACK") else ItemStack(Items.PAPER)
    }
}
