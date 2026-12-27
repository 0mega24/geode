package dev.omega24.geode.module.slots

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.spot
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.util.ARGB
import net.minecraft.world.item.ItemStack
import java.util.WeakHashMap

/** What stands behind and on the items in menus. */
class Main : Module() {
    override val page = Page.ITEMS
    override val title = "Text and rarity on items"
    override val help = "Levels, tiers and years as small numbers on the item, and the colour of its rarity behind it"

    private class Look(val rarity: Rarity?, val note: Note?, val text: Component?)

    override fun Scope.start() {
        val rarity by switch("rarity", "Rarity behind the item")
        val strength by setting("strength", "Strength of the rarity colour", 25, Kind.Number(5..80, 5, "%"))
        val texts by switch("texts", "Levels and tiers on the item")
        // Reading lore is slow and a menu draws 90 slots, so each stack is read once for each menu.
        val looks = WeakHashMap<ItemStack, Look>()
        var menu = ""

        fun look(stack: ItemStack, title: String): Look {
            if (title != menu) looks.clear()
            menu = title
            return looks.getOrPut(stack) {
                val note = Notes.of(title, stack)
                Look(Rarity.of(stack), note, note?.let { Theme.paint((if (it.isDone) "§6" else "§e") + it.text) })
            }
        }
        Theme.changed.listen { looks.clear() }
        Menus.behindItem.listen { view ->
            val slot = view.slot
            if (!rarity || slot.item.isEmpty) return@listen
            look(slot.item, view.menu).rarity?.let {
                val color = ARGB.color(strength * 255 / 100, it.color)
                view.graphics.spot(slot.x, slot.y, 16, 16, color)
            }
        }
        Menus.overItem.listen { view ->
            val slot = view.slot
            if (!texts || slot.item.isEmpty) return@listen
            val look = look(slot.item, view.menu)
            val text = look.text ?: return@listen
            val font = Minecraft.getInstance().font
            // The count of a stack is at the bottom right, so the note moves up.
            val isLow = look.note?.isLow == true && slot.item.count == 1
            view.graphics.text(font, text, slot.x + 17 - font.width(text), slot.y + if (isLow) 9 else 0, -1, true)
        }
    }
}
