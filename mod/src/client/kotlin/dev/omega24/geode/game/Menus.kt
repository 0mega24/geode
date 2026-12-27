package dev.omega24.geode.game

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Signal
import dev.omega24.geode.hud.UseMotion
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack

/** A slot while it is drawn. Its corner is at 0,0 of the menu plus [slot]'s own place. */
class SlotView(val graphics: GuiGraphicsExtractor, val slot: Slot, val menu: String)

/** A click or a key on a slot, before the server hears of it. [slot] is null outside the window. */
class SlotUse(
    val slot: Slot?,
    val held: ItemStack,
    val input: ContainerInput,
    /** The mouse button, or for a swap the slot of the hotbar. */
    val button: Int,
    val menu: String,
) {
    var isStopped = false

    /** What would move. */
    val stack: ItemStack get() = slot?.item ?: held
}

/** A key in a menu with items. [slot] is what the mouse points at. */
class MenuKey(val key: String, val slot: Slot?, val menu: String) {
    /** The game does not get the key then. */
    var isUsed = false
}

/** The lines of a tooltip, which may be changed. */
class Tooltip(val stack: ItemStack, val lines: MutableList<Component>)

/** Menus with items: chests, which Hypixel uses for all its menus, and the inventory. */
object Menus {
    val behindItem = Signal<SlotView>(Cost.FRAME)
    val overItem = Signal<SlotView>(Cost.FRAME)
    val slotUsed = Signal<SlotUse>()
    val key = Signal<MenuKey>()
    val tooltip = Signal<Tooltip>(Cost.FRAME)

    /** The title of the open menu, or empty. */
    val title: String get() =
        (Minecraft.getInstance().gui.screen() as? AbstractContainerScreen<*>)?.title?.plain.orEmpty()

    private val isActive get() = Boards.place.inSkyBlock

    internal fun start() =
        ItemTooltipCallback.EVENT.register { stack, _, _, lines ->
            if (isActive) tooltip.send(Tooltip(stack, lines))
        }

    fun drawBehind(graphics: GuiGraphicsExtractor, slot: Slot) {
        if (isActive) behindItem.send(SlotView(graphics, slot, title))
    }

    fun drawOver(graphics: GuiGraphicsExtractor, slot: Slot) {
        if (isActive) overItem.send(SlotView(graphics, slot, title))
    }

    private val motion = UseMotion()

    /** Seconds since you used the slot; negative when it rests. */
    fun motion(slot: Slot) = if (isActive) motion.time(slot.index) else -1f

    /** Returns true when the click must not go on. */
    fun use(slot: Slot?, held: ItemStack, input: ContainerInput, button: Int): Boolean =
        isActive && SlotUse(slot, held, input, button, title)
            .also(slotUsed::send)
            .also { if (!it.isStopped && slot != null && !slot.item.isEmpty) motion.start(slot.index) }
            .isStopped

    fun press(event: KeyEvent, slot: Slot?): Boolean =
        isActive && MenuKey(InputConstants.getKey(event).name, slot, title).also(key::send).isUsed
}
