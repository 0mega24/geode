package dev.omega24.geode.module.slots

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.SlotView
import dev.omega24.geode.game.State
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.spot
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.util.ARGB
import net.minecraft.world.item.ItemStack
import java.util.WeakHashMap

/** What stands behind and on the items in menus. */
class Main : Module() {
    override val page = Page.ITEMS
    override val title = "Text and rarity on items"
    override val help = "Levels, tiers and years as small numbers on the item, and the colour of its rarity behind it"

    private class Look(val rarity: Rarity?, val note: Note?, val text: Component?, val state: State?)

    override fun Scope.start() {
        val rarity by switch("rarity", "Rarity behind the item")
        val strength by setting("strength", "Strength of the rarity colour", 25, Kind.Number(5..80, 5, "%"))
        val texts by switch("texts", "Levels and tiers on the item")
        val states by switch("states", "Marks for new, ready to claim, done, chosen and locked")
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
                    State.of(stack),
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
            view.graphics.text(font, text, slot.x + 17 - font.width(text), slot.y + if (isLow) 9 else 0, -1, true)
        }
    }

    private fun mark(view: SlotView, state: State) {
        val (x, y) = view.slot.x - view.pad to view.slot.y - view.pad
        val size = 16 + 2 * view.pad
        when (state) {
            State.CLAIM -> frame(view, Theme.coins, 0x40)
            State.CHOSEN -> frame(view, Theme.aqua, 0x28)
            State.DONE -> tick(view.graphics, x + 1, y + size - 7)
            State.NEW -> view.graphics.spot(x + size - 5, y, 5, 5, Theme.title)
            State.LOCKED -> view.graphics.fill(x, y, x + size, y + size, DIM)
        }
    }

    /** A line around the item and a breath of the same colour over it. */
    private fun frame(view: SlotView, color: Int, fill: Int) {
        val (x, y) = view.slot.x - view.pad to view.slot.y - view.pad
        val size = 16 + 2 * view.pad
        with(view.graphics) {
            fill(x, y, x + size, y + size, ARGB.color(fill, color))
            fill(x, y, x + size, y + 1, color)
            fill(x, y + size - 1, x + size, y + size, color)
            fill(x, y + 1, x + 1, y + size - 1, color)
            fill(x + size - 1, y + 1, x + size, y + size - 1, color)
        }
    }

    private fun tick(graphics: GuiGraphicsExtractor, x: Int, y: Int) {
        for (i in TICK.indices) {
            // A dark edge first, so it can be seen on any item.
            graphics.fill(x + i, y + TICK[i] - 1, x + i + 1, y + TICK[i] + 3, SHADE)
            graphics.fill(x + i, y + TICK[i], x + i + 1, y + TICK[i] + 2, Theme.green)
        }
    }

    private companion object {
        const val DIM = 0x90101014.toInt()
        const val SHADE = 0xB0000000.toInt()

        /** How far down each column of the tick starts. */
        val TICK = intArrayOf(2, 3, 4, 3, 2, 1, 0)
    }
}
