package dev.omega24.geode.game

import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** A picture for a command, such as `/craft`. */
object Icons {
    // The game's own items until the pack has a picture; textures/kit.py reads these names.
    private val ICONS: Map<String, Item> = mapOf(
        "storage" to Items.ENDER_CHEST,
        "loadouts" to Items.DIAMOND_CHESTPLATE,
        "loadout" to Items.DIAMOND_CHESTPLATE,
        "pets" to Items.BONE,
        "warps" to Items.ENDER_PEARL,
        "bz" to Items.GOLD_INGOT,
        "ah" to Items.GOLDEN_HORSE_ARMOR,
        "geode" to Items.BOOK,
        "craft" to Items.CRAFTING_TABLE,
        "wardrobe" to Items.LEATHER_CHESTPLATE,
        "ec" to Items.ENDER_CHEST,
        "skills" to Items.DIAMOND_SWORD,
        "hotm" to Items.IRON_PICKAXE,
        "sacks" to Items.BUNDLE,
        "hotf" to Items.OAK_SAPLING,
        "warp" to Items.ENDER_PEARL,
        "sbmenu" to Items.NETHER_STAR,
        "quests" to Items.WRITABLE_BOOK,
        "stats" to Items.IRON_CHESTPLATE,
        "levels" to Items.EMERALD,
        "collection" to Items.PAINTING,
        "recipes" to Items.KNOWLEDGE_BOOK,
        "bags" to Items.BUNDLE,
        "calendar" to Items.CLOCK,
        "bank" to Items.GOLD_BLOCK,
        "profiles" to Items.NAME_TAG,
        "boostercookie" to Items.COOKIE,
        "viewsettings" to Items.REDSTONE_TORCH,
        "desk" to Items.WHEAT,
    )

    fun of(command: String): ItemStack {
        val word = command.removePrefix("/").substringBefore(' ')
        return OwnArt.icon(word, ItemStack(ICONS[word] ?: Items.PAPER))
    }
}
