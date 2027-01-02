package dev.omega24.geode.game

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Signal
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.hud.UseMotion
import dev.omega24.geode.loader.SwappableListener
import dev.omega24.geode.mixin.MenuSizeAccessor
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.chat.Component
import net.minecraft.util.Util
import net.minecraft.world.SimpleContainer
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.InventoryMenu
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack

/** A slot while it is drawn. Its corner is at 0,0 of the menu plus [slot]'s own place. */
class SlotView(
    val graphics: GuiGraphicsExtractor,
    val slot: Slot,
    val menu: String,
    /** How far the box around the item goes past its 16 pixels. */
    val pad: Int,
)

/** A menu that shows by itself which slot the mouse is on. */
interface OwnSlots : StandsFor {
    val pad: Int get() = 0

    /** Whether it needs the room at its sides, so that the item list has to go. */
    val isWide: Boolean get() = false

    /** The slots that the keys for the first, second and so on stand for; null when they are as in the chest. */
    val order: List<Int>? get() = null

    /** Whether it can show what it has now, before it is on the screen. */
    fun isReady(): Boolean = false
}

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

/** The lines of a tooltip, which may be changed. Without a [stack] they are words of ours. */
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
    val title: String get() {
        val text = (Minecraft.getInstance().gui.screen() as? AbstractContainerScreen<*>)?.title ?: return ""
        if (text !== titleText) {
            titleText = text
            plainTitle = text.plain
        }
        return plainTitle
    }

    /** Each slot asks for the title in each picture, so it is read once for a screen. */
    private var titleText: Component? = null
    private var plainTitle = ""

    /** The slot under the mouse. */
    val pointed: Slot? get() = (Minecraft.getInstance().gui.screen() as? MenuSizeAccessor)?.`geode$pointed`()

    private var skins = emptyList<(ChestMenu, Inventory, Component) -> ContainerScreen?>()

    /**
     * [make] may hand out a screen of our own for a chest menu; null leaves it as it is. One that takes [any] menu
     * comes after those for a certain one.
     */
    fun skin(scope: Scope, any: Boolean = false, make: (ChestMenu, Inventory, Component) -> ContainerScreen?) {
        skins = if (any) skins + make else listOf(make) + skins
        scope.onStop { skins -= make }
    }

    private var needsList: (String) -> Boolean = { true }

    /** Whether the item list of the recipe viewer stands beside the menu with this title. */
    fun listBeside(scope: Scope, isNeeded: (String) -> Boolean) {
        needsList = isNeeded
        scope.onStop { needsList = { true } }
    }

    fun hasList(screen: AbstractContainerScreen<*>) =
        (screen as? OwnSlots)?.isWide != true && (!Boards.place.inSkyBlock || needsList(screen.title.plain))

    private var bags = emptyList<(LocalPlayer) -> Screen?>()

    /** The same for your own inventory. */
    fun skinBag(scope: Scope, make: (LocalPlayer) -> Screen?) {
        bags += make
        scope.onStop { bags -= make }
    }

    /** Called with each screen that is about to open. */
    fun dress(screen: Screen?): Screen? {
        if (screen == null) OriginalMenu.closed()
        if (screen == null || OriginalMenu.isWanted || !Boards.place.inSkyBlock) return screen
        val player = Minecraft.getInstance().player ?: return screen
        return try {
            when (screen.javaClass) {
                InventoryScreen::class.java -> {
                    if (player.hasInfiniteMaterials()) null else bags.firstNotNullOfOrNull { it(player) }
                }

                ContainerScreen::class.java -> {
                    skins.firstNotNullOfOrNull {
                        it((screen as ContainerScreen).menu, player.inventory, screen.title)
                    }
                }

                else -> {
                    null
                }
            } ?: screen
        } catch (e: RuntimeException) {
            OriginalMenu.broke(screen.title.string, e)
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

    /** Puts the mouse on a point of the GUI, so that the next click is where you want it. It clicks nothing. */
    fun pointAt(x: Int, y: Int) {
        val game = Minecraft.getInstance()
        val window = game.window
        val toX = x.toDouble() * window.screenWidth / window.guiScaledWidth
        val toY = y.toDouble() * window.screenHeight / window.guiScaledHeight
        InputConstants.releaseMouse(window, toX, toY)
        // Not every system tells the game about a mouse that the game moved by itself.
        game.mouseHandler.onMove(window.handle(), toX, toY, 0.0, 0.0)
    }

    /**
     * Where the game puts the slots of [menu]. A screen of ours moves them, and the next one can be made before that one
     * is gone, so only a new menu of the same kind tells it for sure.
     */
    fun places(menu: AbstractContainerMenu, inventory: Inventory): List<Pair<Int, Int>> = when (menu) {
        is InventoryMenu -> InventoryMenu(inventory, false, inventory.player)
        is ChestMenu -> ChestMenu(menu.type, 0, inventory, SimpleContainer(menu.rowCount * 9), menu.rowCount)
        else -> menu
    }.slots.map { it.x to it.y }

    fun keptCursor() = cursor.also { cursor = null }?.takeIf { Util.getMillis() < cursorUntil }

    private const val CURSOR_MS = 2000

    /** Nothing of ours is on the original menus. */
    private val isActive get() = Boards.place.inSkyBlock && !OriginalMenu.isShown

    internal fun start() =
        SwappableListener.of(ItemTooltipCallback.EVENT).register { stack, _, _, lines ->
            // REI also asks on threads of its own, to search in the text; there no text can be measured.
            if (!isActive || !Minecraft.getInstance().isSameThread) return@register
            tooltip.send(Tooltip(stack, lines))
            lines.replaceAll(RomanLevels::inNumbers)
        }

    /** What [words] of ours look like under the mouse: as all tooltips. */
    fun said(words: String): List<Component> = mutableListOf<Component>(Component.literal(words)).also {
        if (isActive) tooltip.send(Tooltip(ItemStack.EMPTY, it))
    }

    fun drawBehind(graphics: GuiGraphicsExtractor, slot: Slot) {
        if (isActive) behindItem.sendIfHeard { view(graphics, slot) }
    }

    fun drawOver(graphics: GuiGraphicsExtractor, slot: Slot) {
        if (isActive) overItem.sendIfHeard { view(graphics, slot) }
    }

    private fun view(graphics: GuiGraphicsExtractor, slot: Slot) =
        SlotView(graphics, slot, title, (Minecraft.getInstance().gui.screen() as? OwnSlots)?.pad ?: 0)

    private val motion = UseMotion()

    /** Seconds since you used the slot; negative when it rests. */
    fun motion(slot: Slot) = if (isActive) motion.time(slot.index) else -1f

    /** Returns true when the click must not go on. */
    fun use(slot: Slot?, held: ItemStack, input: ContainerInput, button: Int): Boolean =
        Boards.mayBeSkyBlock && SlotUse(slot, held, input, button, title)
            .also(slotUsed::send)
            .also { if (!it.isStopped && slot != null && !slot.item.isEmpty) motion.start(slot.index) }
            .isStopped

    /** Clicks a slot of the open menu for you. It needs a [OneActionPerPress]: one key or click is one click. */
    fun click(slot: Int, input: ContainerInput = ContainerInput.PICKUP, button: Int = 0): Boolean {
        val game = Minecraft.getInstance()
        val menu = (game.gui.screen() as? AbstractContainerScreen<*>)?.menu ?: return false
        val player = game.player ?: return false
        if (slot !in menu.slots.indices || !OneActionPerPress.take()) return false
        if (use(menu.slots[slot], menu.carried, input, button)) return false
        game.gameMode?.handleContainerInput(menu.containerId, slot, button, input, player)
        return true
    }

    fun press(event: KeyEvent, slot: Slot?): Boolean =
        isActive && MenuKey(
            InputConstants.getKey(event).name,
            slot?.item?.takeIf { !it.isEmpty } ?: SkyItems.listed?.invoke() ?: ItemStack.EMPTY,
            slot,
            title,
        ).also(key::send).isUsed
}
