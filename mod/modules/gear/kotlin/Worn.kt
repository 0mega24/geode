package dev.omega24.geode.module.gear

import com.google.gson.JsonArray
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.FilledMenu
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.SavedItems
import net.minecraft.client.Minecraft
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** The equipment that you wear, for each profile, and another set for the Rift. */
class Worn {
    private val file = ProfileFile("equipment.json")
    private var readFrom: Any? = null
    private var set = ""

    var items = emptyList<ItemStack>()
        get() {
            val now = if (Boards.place.island == "The Rift") "rift" else "worn"
            // Another profile has another file, and so another object.
            if (readFrom !== file.json || set != now) {
                readFrom = file.json
                set = now
                field = load()
            }
            return field
        }
        private set

    fun read(menu: FilledMenu) {
        val slots = slots(menu.title) { menu.slots.getOrNull(it)?.item == Items.DYE.lime() } ?: return
        val new =
            slots.map { menu.slots.getOrNull(it) ?: ItemStack.EMPTY }.map {
                if (isPane(it)) ItemStack.EMPTY else it.copy()
            }
        val old = items
        if (old.size == new.size && old.indices.all { ItemStack.matches(old[it], new[it]) }) return
        items = new
        save(new)
    }

    private fun isPane(stack: ItemStack) = "glass_pane" in stack.item.descriptionId

    private fun load() = if (Minecraft.getInstance().level == null) {
        emptyList()
    } else {
        file.json[set]
            ?.asJsonArray
            ?.map(SavedItems::read)
            .orEmpty()
    }

    private fun save(new: List<ItemStack>) {
        if (Minecraft.getInstance().level == null) return
        file.change { add(set, JsonArray().also { new.map(SavedItems::write).forEach(it::add) }) }
        readFrom = file.json
    }

    companion object {
        private val ONE = Regex("""^(?:\(\d+/\d+\) Loadouts|Your Equipment and Stats|Stats & Equipment)$""")
        private val SETS = Regex("""^\(\d+/\d+\) Equipment Sets$""")

        /** Where necklace, cloak, belt and gloves stand. In the sets, [isLime] marks the column that you wear. */
        fun slots(title: String, isLime: (Int) -> Boolean): List<Int>? = when {
            ONE.matches(title) -> listOf(10, 19, 28, 37)
            SETS.matches(title) -> (0..8).firstOrNull { isLime(36 + it) }?.let { column -> List(4) { column + 9 * it } }
            else -> null
        }
    }
}
