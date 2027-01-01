package dev.omega24.geode.module.menu

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.OwnSlots
import dev.omega24.geode.game.SlotUse
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plain
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.around
import dev.omega24.geode.hud.back
import dev.omega24.geode.hud.cell
import dev.omega24.geode.hud.light
import dev.omega24.geode.mixin.MenuSizeAccessor
import dev.omega24.geode.mixin.SlotAccessor
import dev.omega24.geode.ui.Clickable
import dev.omega24.geode.ui.Clicks
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.util.Util
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import kotlin.math.abs

/** A slot that takes more room than its picture. All numbers count from the corner of the menu. */
class Tile(val iconX: Int, val iconY: Int, val x: Int, val y: Int, val width: Int, val height: Int)

/** How a menu is laid out. It is chosen again each time the server changes what is in the menu. */
abstract class Plan(protected val screen: GeodeMenu) {
    abstract val width: Int
    abstract val height: Int

    /** The slots of the chest that are buttons and not content, such as `Go Back`. They go to the [Rail]. */
    open val buttons: List<Int> get() = emptyList()

    /** Our own button below them. */
    open val own: Own? get() = null
    val tiles = mutableListOf<Tile>()

    /** Slots that [move] is not called for are out of sight. */
    abstract fun place(move: (slot: Int, x: Int, y: Int) -> Unit)

    abstract fun Canvas.draw()

    /** Where you see the world as without a menu, because you stand there. It counts in the window. */
    open val hole: ScreenRectangle? get() = null

    /** Where the card is in the window, and where all of it begins at the left; null when the menu puts it there. */
    open val card: ScreenRectangle? get() = null
    open val edge: Int? get() = null

    /** Its own free place for the button to the menu of the server; null leaves that to the [Rail]. */
    open val spare: ScreenRectangle? get() = null

    /** Your own slots, as in every menu of the game. */
    protected fun yours(x: Int, y: Int, move: (Int, Int, Int) -> Unit) {
        for (i in 0 until YOURS) move(screen.size + i, x + i % 9 * 18, y + i / 9 * 18 + if (i >= 27) 4 else 0)
    }

    protected fun Canvas.drawYours() {
        val all = (screen.size until screen.size + YOURS).toList()
        for (slot in all.map(screen.menu.slots::get)) cell(slot.x, slot.y)
        screen.drawSlots(graphics, all)
    }

    /** The slots for the keys of the first, second and so on; null leaves it to the menu of Hypixel. */
    open val order: List<Int>? get() = null

    /** The slot that the mouse should stand on until you move it; null leaves it where it is. */
    open val aim: Int? get() = null

    /** The wheel of the mouse; true when something moved. */
    open fun scroll(by: Int) = false

    /** Whether it draws its slots by itself. */
    open val isWhole get() = false

    /** The item whose tooltip shows, empty for none; null leaves it to the slot under the mouse. */
    open val tip: ItemStack? get() = null

    private companion object {
        const val YOURS = 36
    }
}

/** Every slot where it was, but for the way back and the pages. */
private class Plain(screen: GeodeMenu) : Plan(screen) {
    override val buttons = (0 until screen.size).filter { NAVIGATION.matches(screen.stack(it).plainName) }
    override val own =
        if (screen.isEditing) Own(ItemStack(Items.WRITABLE_BOOK), "As cards") { screen.edit(false) } else null

    /** The last row of the chest often has nothing else; then what is yours moves up. */
    private val less =
        ((screen.size - 9) until screen.size).let { row ->
            if (row.any { it in buttons } && row.all { it in buttons || screen.isHidden(it) }) 18 else 0
        }
    override val width = 176
    override val height = 114 + screen.menu.rowCount * 18 - less

    override fun place(move: (Int, Int, Int) -> Unit) = screen.places.forEachIndexed { i, (x, y) ->
        if (!screen.isHidden(i) && i !in buttons) move(i, x, if (i < screen.size) y else y - less)
    }

    override fun Canvas.draw() {
        back(width, height)
        text(screen.name, 8, 6)
        for (slot in screen.menu.slots) if (slot.x >= 0) cell(slot.x, slot.y)
    }

    private companion object {
        val NAVIGATION by HypixelValues.pattern("menus.navigation")
    }
}

/** A chest menu of the server as a card. Clicks are the game's own and go to the real slots. */
class GeodeMenu(
    val style: Style,
    menu: ChestMenu,
    inventory: Inventory,
    title: Component,
    private val clicks: Clicks = Clicks(),
) : ContainerScreen(menu, inventory, title),
    Clickable by clicks,
    OwnSlots {
    val name = title.plain
    val places = Menus.places(menu, inventory)

    /** A button that you clicked: the game takes it on the mouse until the server says no. */
    private var pressed: Pressed? = null

    /** How many slots are the server's; yours come behind them. */
    val size = menu.container.containerSize
    private val side = Side(style, this)
    private var plan: Plan = Plain(this)
    private var rail = Rail(this, emptyList(), null, 0)

    /** The server takes most clicks back; until then the item hangs on the mouse and the menu has a hole. */
    private var isWaiting = false

    override val isWide get() = plan is SkyMenu || plan is Shop ||
        plan.card.let { it != null && width - it.right() < LIST }
    val text get() = font
    val guiScale get() = minecraft.window.guiScale

    /** False for the slots where Hypixel has them. */
    val hasOwnLook get() = plan !is Plain

    /** Sets and loadouts as the chest has them, to change what is in them. */
    val isEditing get() = isEdited && OUTFITS.containsMatchIn(name)

    /** Which of the sets of a page is open while you change them one by one. */
    var picked
        get() = lastPicked
        set(new) {
            lastPicked = new
        }

    fun edit(isOn: Boolean, column: Int = lastPicked) {
        isEdited = isOn
        lastPicked = column
        changed(isSure = true)
    }

    override val order get() = plan.order
    override val spare get() = plan.spare ?: rail.spare

    override fun isReady(): Boolean {
        val window = minecraft.window
        init(window.guiScaledWidth, window.guiScaledHeight)
        return plan !is Plain
    }

    /** The line that a page shows while you write a name in it. [done] gets that on Enter or a click elsewhere. */
    class Naming(val box: EditBox, val done: (String) -> Unit)

    var naming: Naming? = null
        private set

    fun write(old: String, done: (String) -> Unit) {
        stopWriting(isKept = true)
        val box = EditBox(font, 0, 0, NAME, font.lineHeight, Component.literal("Name"))
        box.setBordered(false)
        box.setMaxLength(24)
        box.value = old
        naming = Naming(box, done)
        focused = box
        changed()
    }

    private fun stopWriting(isKept: Boolean) {
        val old = naming ?: return
        naming = null
        if (isKept) old.done(old.box.value.trim())
        changed()
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val typed = naming?.box ?: return super.keyPressed(event)
        when (event.key()) {
            InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> stopWriting(isKept = true)
            InputConstants.KEY_ESCAPE -> stopWriting(isKept = false)
            else -> typed.keyPressed(event)
        }
        // No key does anything else while you type.
        return true
    }

    override fun mouseScrolled(x: Double, y: Double, byX: Double, byY: Double): Boolean {
        if (!plan.scroll(-byY.toInt())) return super.mouseScrolled(x, y, byX, byY)
        arrange()
        return true
    }

    val left get() = leftPos
    val top get() = topPos
    val hovered: Slot? get() = hoveredSlot

    fun stack(slot: Int): ItemStack = menu.slots[slot].item

    /** The black panes with no name, which only fill the room. */
    fun isHidden(slot: Int) = slot < size && style.hidesPanes() && isFiller(stack(slot))

    /** Ticks until a card that no longer fits gives way to the chest. */
    private var doubt = 0

    /** [isSure]: what is there now counts, also when it is only the chest. */
    fun changed(isSure: Boolean = false) {
        isWaiting = !menu.carried.isEmpty
        if (isWaiting) return
        val old = plan as? PagePlan
        val page = SkyMenu.of(this, style.sky()) ?: page()
        if (old != null) page?.follow(old)
        val found = page ?: (
            listOfNotNull(
                if (style.hasShops()) Shop.of(this) else null,
                if (style.hasPowers()) Powers.of(this) else null,
                if (style.hasAnvil()) Anvil.of(this) else null,
            )
        ).firstOrNull { rail(it).width + it.width <= width - 2 * EDGE && it.height <= height - 2 * EDGE }
        // While the server changes many slots, the card may miss some for a moment. The chest must not flash up then.
        if (found == null && plan !is Plain && !isSure) {
            if (doubt == 0) doubt = DOUBT
            return
        }
        doubt = 0
        plan = found ?: Plain(this)
        rail = rail(plan)
        side.changed()
        arrange()
    }

    private fun page() = listOfNotNull(
        if (style.hasLists()) Lines.of(this) else null,
        if (isEditing) null else Pets.of(this),
        when {
            !style.hasOutfits() -> null
            isEditing -> SetsEdit.of(this)
            else -> Loadouts.of(this, style.outfits) ?: Sets.of(this, style.outfits)
        },
        if (style.hasMinions()) Minion.of(this) else null,
        if (style.hasStash()) Stash.of(this) else null,
        if (style.hasTrees() && !isEditing) Tree.of(this, style.outfits) else null,
    ).firstOrNull()

    private var hasAimed = false
    private val openedAt = Util.getMillis()

    /** Where the mouse was put, or where you claimed something. When you move it away, it is yours again. */
    private var restX = 0.0
    private var restY = 0.0

    private fun rest() {
        hasAimed = true
        restX = minecraft.mouseHandler.xpos()
        restY = minecraft.mouseHandler.ypos()
    }

    private fun isResting() = abs(minecraft.mouseHandler.xpos() - restX) <= STILL &&
        abs(minecraft.mouseHandler.ypos() - restY) <= STILL

    /**
     * From the first picture on: until then the game itself puts the mouse in the middle. When the menu changes, what
     * you want may move away under a mouse that rests, and then the mouse goes along.
     */
    private fun aim(mouseX: Int, mouseY: Int) {
        // Something that is finished only later must not pull the mouse away.
        val isFree = if (hasAimed) isResting() else Util.getMillis() - openedAt < SOON
        if (!isFree) return
        val slot = menu.slots[plan.aim ?: return]
        // What the server did not send yet has no place.
        if (slot.x == AWAY) return
        val tile = tile(slot.x, slot.y) ?: Tile(slot.x, slot.y, slot.x, slot.y, 16, 16)
        val isThere = mouseX - leftPos - tile.x in 0 until tile.width && mouseY - topPos - tile.y in 0 until tile.height
        if (hasAimed && isThere) return
        Menus.pointAt(leftPos + tile.x + tile.width / 2, topPos + tile.y + tile.height / 2)
        rest()
        // On the way back from the loadouts of a tree you want something else.
        if (style.outfits.wanted < 0) style.outfits.wanted = 0
    }

    override fun init() {
        super.init()
        // Turning a page is a new menu at once; one that you open later is there to be used.
        if (Util.getMillis() - closedAt > SOON || name.substringAfter(") ") != closed) isEdited = false
        changed(isSure = true)
    }

    override fun containerTick() {
        super.containerTick()
        if (isWaiting && menu.carried.isEmpty) changed()
        if (doubt > 0 && --doubt == 0) changed(isSure = true)
    }

    private fun rail(plan: Plan) = Rail(this, plan.buttons, plan.own, plan.height)

    fun arrange() {
        plan.tiles.clear()
        menu.slots.indices.forEach { move(it, AWAY, AWAY) }
        plan.place(::move)
        rail.place(plan.tiles, ::move)
        val sizes = (this as AbstractContainerScreen<*>) as MenuSizeAccessor
        sizes.`geode$width`(plan.width)
        sizes.`geode$height`(plan.height)
        leftPos = plan.card?.left() ?: maxOf((width - plan.width) / 2, EDGE + rail.width)
        topPos = plan.card?.top() ?: ((height - plan.height) / 2)
    }

    override fun removed() {
        closedAt = Util.getMillis()
        closed = name.substringAfter(") ")
        // The next screen may show the same menu in the usual way.
        places.forEachIndexed { i, (x, y) -> move(i, x, y) }
        super.removed()
    }

    private fun move(index: Int, x: Int, y: Int) {
        val slot = menu.slots[index] as SlotAccessor
        slot.`geode$x`(x)
        slot.`geode$y`(y)
    }

    fun used(use: SlotUse) {
        val slot = use.slot?.index?.takeIf { it < size } ?: return
        if (use.input != ContainerInput.PICKUP || !use.held.isEmpty || use.stack.isEmpty) return
        pressed = Pressed(slot, use.stack.copy(), Util.getMillis())
        if (MenuItemState.of(use.stack) == MenuItemState.CLAIM) rest()
    }

    /** What you pressed stands where it was, so that it does not jump to the mouse and back. */
    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        aim(mouseX, mouseY)
        val button = pressed?.takeIf { !menu.carried.isEmpty && Util.getMillis() - it.at < ANSWER }
        if (button == null) return super.extractRenderState(graphics, mouseX, mouseY, delta)
        val carried = menu.carried
        val left = menu.container.getItem(button.slot)
        menu.container.setItem(button.slot, button.stack)
        menu.carried = ItemStack.EMPTY
        try {
            super.extractRenderState(graphics, mouseX, mouseY, delta)
        } finally {
            menu.container.setItem(button.slot, left)
            menu.carried = carried
        }
    }

    private class Pressed(val slot: Int, val stack: ItemStack, val at: Long)

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        graphics.around(plan.hole) { extractTransparentBackground(graphics) }
        clicks.draw(mouseX, mouseY) {
            val canvas = Canvas(graphics, font, minecraft.window.guiScale, delta)
            canvas.at(leftPos.toFloat(), topPos.toFloat()) {
                with(plan) { canvas.draw() }
                with(rail) { canvas.draw() }
            }
            with(side) { canvas.draw(plan.edge ?: (leftPos - rail.width), topPos, hoveredSlot?.item) }
        }
    }

    override fun extractCarriedItem(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        style.preview.drawLast(graphics)
        super.extractCarriedItem(graphics, mouseX, mouseY)
    }

    override fun extractLabels(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) = Unit

    override fun extractTooltip(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        if (rail.tip(graphics, mouseX, mouseY)) return
        val tip = plan.tip
        if (tip == null) {
            // Beside a list, so that it does not lie on the next rows.
            val x = if (plan is Lines) leftPos + plan.width - 6 else mouseX
            return super.extractTooltip(graphics, x, mouseY)
        }
        if (!tip.isEmpty) graphics.setTooltipForNextFrame(font, tip, mouseX, mouseY)
    }

    /** What is in a slot, where the [canvas] is. */
    fun drawSlot(canvas: Canvas, index: Int) {
        val slot = menu.slots[index]
        canvas.at(-slot.x.toFloat(), -slot.y.toFloat()) { extractSlot(canvas.graphics, slot, mouseX, mouseY) }
    }

    fun drawSlots(graphics: GuiGraphicsExtractor, slots: List<Int>) {
        for (slot in slots.map(menu.slots::get)) {
            if (slot === hoveredSlot) Canvas(graphics, font, 1, 0f).light(slot.x, slot.y)
            extractSlot(graphics, slot, mouseX, mouseY)
        }
    }

    override fun extractSlots(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        if (plan.isWhole) return
        for (slot in menu.slots) if (slot.x >= 0) extractSlot(graphics, slot, mouseX, mouseY)
        val slot = hoveredSlot ?: return
        if (tile(slot.x, slot.y) == null) Canvas(graphics, font, 1, 0f).light(slot.x, slot.y)
    }

    private fun tile(x: Int, y: Int) = plan.tiles.firstOrNull { it.iconX == x && it.iconY == y }

    fun isOver(tile: Tile) = over(leftPos + tile.x, topPos + tile.y, tile.width, tile.height)

    override fun isHovering(left: Int, top: Int, width: Int, height: Int, x: Double, y: Double): Boolean {
        val tile = tile(left, top) ?: return super.isHovering(left, top, width, height, x, y)
        return x >= leftPos + tile.x &&
            x < leftPos + tile.x + tile.width &&
            y >= topPos + tile.y &&
            y < topPos + tile.y + tile.height
    }

    /** A click beside the card drops what you hold, but not one on a button there. */
    override fun hasClickedOutside(x: Double, y: Double, left: Int, top: Int) =
        hoveredSlot == null && !clicks.has(x.toInt(), y.toInt()) && super.hasClickedOutside(x, y, left, top)

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean): Boolean {
        focused = null
        val isTaken = event.button() == 1 && clicks.click(event.x().toInt(), event.y().toInt())
        // A click in the line gives it the keys again.
        if (focused !== naming?.box) stopWriting(isKept = true)
        return isTaken || super.mouseClicked(event, isDouble)
    }

    companion object {
        private const val AWAY = -1000

        /** The system may round where the mouse is. */
        private const val STILL = 2.0
        private const val EDGE = 4

        /** A line has its own width only when it is drawn, and with none it would not show what is in it. */
        private const val NAME = 200

        /** The item list needs so much beside a card. With less it goes. */
        private const val LIST = 90
        private const val DOUBT = 6

        /** The server has this many milliseconds to take a click back; then you see what the game knows. */
        private const val ANSWER = 600
        private val OUTFITS by HypixelValues.pattern("menus.outfits")

        /** Stays while you turn the pages. */
        private var isEdited = false
        private var lastPicked = 0
        private var closedAt = 0L
        private var closed = ""
        private const val SOON = 1500
        private val PANES by lazy { setOf(Items.STAINED_GLASS_PANE.black(), Items.STAINED_GLASS_PANE.gray()) }

        fun isFiller(stack: ItemStack) = stack.item in PANES && stack.plainName.isBlank() && stack.lore.isEmpty()
    }
}
