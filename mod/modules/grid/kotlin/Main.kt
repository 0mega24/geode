package dev.omega24.geode.module.grid

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.hide
import dev.omega24.geode.hud.show
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.util.ARGB
import net.minecraft.world.item.ItemStack

/** Hotbar and inventory as one floating 9x4 grid. Slots never move; only the selected item grows. */
class Main : Module() {
    override val help = "hotbar and inventory in one grid at the right"

    override fun Scope.start() {
        hide(VanillaHudElements.HOTBAR)
        show(Grid())
    }
}

private class Grid : HudPart("grid", Zone.RIGHT, 0) {
    override val width get() = 9 * (SLOT_WIDTH + 1) - 1
    override val height get() = 4 * (SLOT_HEIGHT + 1) - 1

    // The rarity stands in the lore, so it is read again only when another stack is in the slot.
    private val stacks = arrayOfNulls<ItemStack>(36)
    private val rarities = arrayOfNulls<Rarity>(36)

    override fun Canvas.draw() {
        val player = Minecraft.getInstance().player ?: return
        for (cell in 0 until 36) slot(player, cell)
    }

    private fun Canvas.slot(player: LocalPlayer, cell: Int) {
        // The game counts the hotbar first; on screen it is the lowest row.
        val index = if (cell < 27) cell + 9 else cell - 27
        val stack = player.inventory.getItem(index)
        val selected = index == player.inventory.selectedSlot
        val x = cell % 9 * (SLOT_WIDTH + 1)
        val y = cell / 9 * (SLOT_HEIGHT + 1)
        if (stacks[index] !== stack) {
            stacks[index] = stack
            rarities[index] = if (stack.isEmpty) null else Rarity.of(stack)
        }
        fill(x, y, SLOT_WIDTH, SLOT_HEIGHT, Theme.slot)
        rarities[index]?.let { fill(x, y, SLOT_WIDTH, SLOT_HEIGHT, ARGB.color(TINT, it.color)) }
        if (selected) {
            at(x - 1f, y - 1f) {
                tile(SLOT_WIDTH + 2, SLOT_HEIGHT + 2, Theme.selected, Theme.selectedTop, Theme.selectedBottom)
            }
        }
        if (stack.isEmpty) return
        val size = if (selected) 1f else OTHER_SCALE
        at(x + (SLOT_WIDTH - 16 * size) / 2, y + (SLOT_HEIGHT - 16 * size) / 2, size) {
            graphics.item(player, stack, 0, 0, index)
        }
        val wait = player.cooldowns.getCooldownPercent(stack, 0f)
        if (wait >
            0
        ) {
            (SLOT_HEIGHT * wait).toInt().coerceAtLeast(1).let {
                fill(x, y + SLOT_HEIGHT - it, SLOT_WIDTH, it, COOLDOWN)
            }
        }
        if (stack.isBarVisible) {
            fill(x + 3, y + SLOT_HEIGHT - 3, SLOT_WIDTH - 6, 2, Theme.barEdge)
            fill(x + 3, y + SLOT_HEIGHT - 3, (SLOT_WIDTH - 6) * stack.barWidth / 13, 1, ARGB.opaque(stack.barColor))
        }
        if (stack.count > 1) smallTextRight(stack.count.toString(), x + SLOT_WIDTH, y + SLOT_HEIGHT + 1)
    }

    private companion object {
        const val SLOT_WIDTH = 18
        const val SLOT_HEIGHT = 16
        const val OTHER_SCALE = 0.625f
        const val TINT = 43
        const val COOLDOWN = 0x4DFFFFFF
    }
}
