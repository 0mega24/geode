package dev.omega24.geode.module.slots

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.SlotView
import dev.omega24.geode.hud.MenuTheme
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.frame
import dev.omega24.geode.hud.spot
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.util.ARGB
import net.minecraft.world.item.ItemStack
import java.util.WeakHashMap

/** What stands behind and on the items in menus. */
class Main : Module() {
    override val page = SettingsPage.ITEMS
    override val title = "Item labels and rarity colours"

    private class Look(val rarity: Rarity?, val note: Note?, val text: Component?, val state: MenuItemState?)

    override fun Scope.start() {
        val rarity by switch("rarity", "Rarity behind the item")
        val strength by setting("strength", "Rarity colour strength", 25, Kind.Number(5..80, 5, "%"))
        val texts by switch("texts", "Levels and tiers")
        val states by switch("states", "New, claimable, done and locked")
        // Reading lore is slow and a menu draws 90 slots, so each stack is read once for each menu.
        val looks = WeakHashMap<ItemStack, Look>()
        var menu = ""

        fun look(stack: ItemStack, title: String): Look {
            if (title != menu) looks.clear()
            menu = title
            return looks.getOrPut(stack) {
                val note = Notes.of(title, stack)
                Look(
                    Rarity.of(stack),
                    note,
                    note?.let { Theme.paint((if (it.isDone) "§6" else "§e") + it.text) },
                    MenuItemState.of(stack),
                )
            }
        }
        Theme.changed.listen { looks.clear() }
        Menus.behindItem.listen { view ->
            val slot = view.slot
            if (!rarity || slot.item.isEmpty) return@listen
            look(slot.item, view.menu).rarity?.let {
                val color = ARGB.color(strength * 255 / 100, it.color)
                val box = 16 + 2 * view.pad
                view.graphics.spot(slot.x - view.pad, slot.y - view.pad, box, box, color)
            }
        }
        Menus.overItem.listen { view ->
            val slot = view.slot
            if (slot.item.isEmpty || !(texts || states)) return@listen
            val look = look(slot.item, view.menu)
            if (states) look.state?.let { mark(view, it) }
            val text = look.text?.takeIf { texts } ?: return@listen
            val font = Minecraft.getInstance().font
            // The count of a stack is at the bottom right, so the note moves up.
            val isLow = look.note?.isLow == true && slot.item.count == 1
            // What is still too long gets smaller, or it would lie on the next slot.
            val size = minOf(1f, WIDEST / font.width(text))
            val pose = view.graphics.pose()
            pose.pushMatrix()
            pose.translate(slot.x + 17 - font.width(text) * size, slot.y + if (isLow) 17 - 8 * size else 0f)
            pose.scale(size)
            view.graphics.text(font, text, 0, 0, -1, true)
            pose.popMatrix()
        }
    }

    private companion object {
        const val WIDEST = 18f
    }

    private fun mark(view: SlotView, state: MenuItemState) {
        val (x, y) = view.slot.x - view.pad to view.slot.y - view.pad
        val size = 16 + 2 * view.pad
        when (state) {
            MenuItemState.NEW -> view.graphics.spot(x + size - 6, y + 1, 5, 5, Theme.title)
            MenuItemState.LOCKED -> view.graphics.fill(x, y, x + size, y + size, Theme.shade)
            else -> MenuTheme.color(state)?.let { view.graphics.frame(x, y, size, it, MenuTheme.BREATH) }
        }
    }
}
