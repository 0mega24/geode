package dev.omega24.geode.game

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.log
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.hud.UseMotion
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import net.minecraft.util.Util
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.ChestMenu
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

/** A key in a menu with items. [stack] is what the mouse points at, in a slot or in the item list. */
class MenuKey(val key: String, val stack: ItemStack, val slot: Slot?, val menu: String) {
    /** The game does not get the key then. */
    var isUsed = false
}

/** The lines of a tooltip, which may be changed. */
class Tooltip(val stack: ItemStack, val lines: MutableList<Component>)

/** What stands in the upper part of an open menu. */
class FilledMenu(val title: String, val slots: List<ItemStack>)

/** Menus with items: chests, which Hypixel uses for all its menus, and the inventory. */
object Menus {
    val behindItem = Signal<SlotView>(Cost.FRAME)
    val overItem = Signal<SlotView>(Cost.FRAME)
    val slotUsed = Signal<SlotUse>()
    val key = Signal<MenuKey>()
    val tooltip = Signal<Tooltip>(Cost.FRAME)

    /** A chest menu that the server has filled, and again after each change in it. */
    val filled = Signal<FilledMenu>()

    /** The title of the open menu, or empty. */
    val title: String get() =
        (Minecraft.getInstance().gui.screen() as? AbstractContainerScreen<*>)?.title?.plain.orEmpty()

    private var skins = emptyList<(ChestMenu, Inventory, Component) -> ContainerScreen?>()

    /** [make] may hand out a screen of our own for a chest menu; null leaves it as it is. */
    fun skin(scope: Scope, make: (ChestMenu, Inventory, Component) -> ContainerScreen?) {
        skins += make
        scope.onStop { skins -= make }
    }

    /** Called with each screen that is about to open. */
    fun dress(screen: Screen?): Screen? {
        if (skins.isEmpty() || !isActive || screen?.javaClass != ContainerScreen::class.java) return screen
        val inventory = Minecraft.getInstance().player?.inventory ?: return screen
        return try {
            skins.firstNotNullOfOrNull { it((screen as ContainerScreen).menu, inventory, screen.title) } ?: screen
        } catch (e: RuntimeException) {
            log.error("The menu {} stays as it is", screen.title.string, e)
            screen
        }
    }

    private var cursor: DoubleArray? = null
    private var cursorUntil = 0L

    /** The next menu, if it comes soon, finds the cursor where it is now. */
    fun keepCursor() {
        val mouse = Minecraft.getInstance().mouseHandler
        cursor = doubleArrayOf(mouse.xpos(), mouse.ypos())
        cursorUntil = Util.getMillis() + CURSOR_MS
    }

    fun keptCursor() = cursor.also { cursor = null }?.takeIf { Util.getMillis() < cursorUntil }

    private const val CURSOR_MS = 2000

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
        isActive && MenuKey(
            InputConstants.getKey(event).name,
            slot?.item?.takeIf { !it.isEmpty } ?: SkyItems.listed?.invoke() ?: ItemStack.EMPTY,
            slot,
            title,
        ).also(key::send).isUsed
}
