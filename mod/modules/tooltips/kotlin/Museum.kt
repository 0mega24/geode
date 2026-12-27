package dev.omega24.geode.module.tooltips

import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.hidden
import net.minecraft.world.item.ItemStack

/** Which of the items that the museum takes you have given. An item that was there says so in its hidden data. */
class Museum {
    private val file = ProfileFile("museum.json")

    /** Remembers the donated ones, because a second one of the same kind does not say it. */
    fun see(stacks: List<ItemStack>) {
        val new = stacks.mapNotNull { id(it, donated = true) }.filterNot(file.json::has)
        if (new.isNotEmpty()) file.change { new.forEach { addProperty(it, true) } }
    }

    fun isMissing(stack: ItemStack): Boolean {
        val id = id(stack, donated = false) ?: return false
        return SkyItems.catalog?.museum?.contains(id) == true && !file.json.has(id)
    }

    /** Null when the item is not [donated] as asked. */
    private fun id(stack: ItemStack, donated: Boolean): String? {
        val data = stack.hidden ?: return null
        if (data.contains("donated_museum") != donated) return null
        return data.getStringOr("id", "").removePrefix("STARRED_").ifEmpty { null }
    }
}
