package dev.omega24.geode.module.itemlook

import dev.omega24.geode.game.ItemLook
import dev.omega24.geode.game.uuid
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.tags.ItemTags
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack

/** Something to pick: the [id] as the look has it, a name to read and what stands in its slot. */
class Choice(val id: String, val title: String, val stack: ItemStack)

/** What you have that can look different, and what it can look like. */
object Wardrobe {
    private val WORN = listOf(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)
    private const val HOTBAR = 9

    private val models by lazy {
        BuiltInRegistries.ITEM.keySet().filter { it.path != "air" }.sortedBy { it.path }.map { id ->
            val stack = ItemStack(BuiltInRegistries.ITEM.getValue(id))
            Choice(id.path, stack.hoverName.string, stack)
        }
    }

    /** The one in your hand, then what you wear, then the rest of your hotbar. One without a number cannot be told apart. */
    fun items(): List<ItemStack> {
        val player = Minecraft.getInstance().player ?: return emptyList()
        val all = listOf(player.mainHandItem) + WORN.map(player::getItemBySlot) +
            List(HOTBAR, player.inventory::getItem)
        return all.filter { it.uuid.isNotEmpty() }.distinctBy { it.uuid }
    }

    /** All items of the game with each word of [text] in their name. */
    fun models(text: String): List<Choice> {
        val words = text.trim().split(' ')
        return models.filter { one -> words.all { one.title.contains(it, ignoreCase = true) } }
    }

    private fun item(id: String): Item? = Identifier
        .tryParse(id)
        ?.let(BuiltInRegistries.ITEM::getOptional)
        ?.orElse(null)

    /** Whether a color shows on it, as it looks now. */
    fun hasColor(stack: ItemStack, look: ItemLook): Boolean {
        val shown = look.model?.let(::item)?.let(::ItemStack) ?: stack
        return stack.has(DataComponents.DYED_COLOR) || shown.`is`(ItemTags.CAULDRON_CAN_REMOVE_DYE)
    }

    fun hasTrim(stack: ItemStack) = stack.`is`(ItemTags.TRIMMABLE_ARMOR)

    fun patterns() = Minecraft
        .getInstance()
        .level
        ?.registryAccess()
        ?.lookupOrThrow(Registries.TRIM_PATTERN)
        ?.entrySet()
        .orEmpty()
        .mapNotNull { (key, pattern) ->
            val id = key.identifier().path
            val stack = item("${id}_armor_trim_smithing_template")?.let(::ItemStack) ?: return@mapNotNull null
            Choice(id, pattern.description().string, stack)
        }.sortedBy { it.title }

    /** Each with the item that an armorer takes for it. */
    fun materials() = BuiltInRegistries.ITEM
        .map(::ItemStack)
        .mapNotNull { stack ->
            val material = stack.get(DataComponents.PROVIDES_TRIM_MATERIAL) ?: return@mapNotNull null
            val id = material
                .unwrapKey()
                .orElse(null)
                ?.identifier()
                ?.path ?: return@mapNotNull null
            Choice(id, stack.hoverName.string, stack)
        }.sortedBy { it.title }
}
