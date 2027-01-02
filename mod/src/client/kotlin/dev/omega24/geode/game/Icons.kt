package dev.omega24.geode.game

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.SkyItems
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** A picture for a command, such as `/craft`. */
object Icons {
    // The game's own items until the pack has a picture; textures/blank_sheets.py reads these names.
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
        "sacks" to Items.BUNDLE,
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

    /** Where Hypixel itself has a head for the page that everyone knows. */
    private val HEADS = mapOf(
        "hotm" to "86f06eaa3004aeed09b3d5b45d976de584e691c0e9cade133635de93d23b9edb",
        "hotf" to "5ef539b165125cfa46b06ffb9659e7cf89084bbd3ede1b314edc8f443343d61c",
    )

    private val COUNTED by HypixelValues.rows("counts.icons", columns = 2) { (name, icon) -> name to icon }

    /** What Hypixel itself has in its menu for something that it counts: an item, or the picture of a head. */
    fun counted(name: String): ItemStack? {
        val icon = COUNTED.firstOrNull { it.first == name }?.second ?: return null
        val item = BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(icon))
        return item.map(::ItemStack).orElseGet { SkyItems.head(icon) }
    }

    fun of(command: String): ItemStack {
        val word = command.removePrefix("/").substringBefore(' ')
        return GeodeTextures.icon(word, HEADS[word]?.let(SkyItems::head) ?: ItemStack(ICONS[word] ?: Items.PAPER))
    }
}
