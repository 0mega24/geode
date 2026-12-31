package dev.omega24.geode.game

import com.google.gson.JsonObject
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.SkyItems
import net.minecraft.world.item.ItemStack

/** What lies in the wardrobe, the accessory bag and the vault: each page as it was when you last had it open. */
object Bags {
    private val file = ProfileFile("bags.json")
    private val TITLE by HypixelValues.pattern("storage.bag_title")
    private val NAMES = mapOf("Armor Sets" to "Wardrobe", "Personal Vault" to "Vault")

    internal fun start(scope: Scope) = with(scope) { Menus.filled.listen { read(it.title, it.slots) } }

    private fun read(title: String, slots: List<ItemStack>) {
        val page = page(title) ?: return
        val counts = JsonObject()
        for (stack in slots) {
            val id = SkyItems.id(stack).ifEmpty { continue }
            counts.addProperty(id, (counts[id]?.asLong ?: 0) + stack.count)
        }
        if (file.part(page) != counts) file.change { add(page, counts) }
    }

    /** What we call the page with this title, such as `Wardrobe 2`; null for any other menu. */
    fun page(title: String): String? {
        val (number, name, end) = TITLE.matchEntire(title)?.destructured ?: return null
        return "${NAMES[name] ?: name} ${number + end}".trim()
    }

    /** By page. */
    fun counts(id: String): List<Pair<String, Long>> = file.json.keySet().mapNotNull { page ->
        file.part(page)[id]?.asLong?.let { page to it }
    }
}
