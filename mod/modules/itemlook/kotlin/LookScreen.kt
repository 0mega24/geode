package dev.omega24.geode.module.itemlook

import dev.omega24.geode.game.ItemLook
import dev.omega24.geode.game.ItemLooks
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.uuid
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.CanvasScreen
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.ColorWheel
import dev.omega24.geode.ui.components.MenuPage
import dev.omega24.geode.ui.components.PageFit
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.SideCard
import dev.omega24.geode.ui.components.Sides
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.WheelColor
import dev.omega24.geode.ui.components.button
import dev.omega24.geode.ui.components.centred
import dev.omega24.geode.ui.components.controls
import dev.omega24.geode.ui.components.field
import dev.omega24.geode.ui.components.large
import dev.omega24.geode.ui.components.link
import dev.omega24.geode.ui.components.slot
import dev.omega24.geode.ui.components.slots
import dev.omega24.geode.ui.components.wordTip
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.DyedItemColor

/**
 * One of your items at the left, as you see it with all that you change at the right. After the screen of Skyblocker
 * for the same (LGPL-3.0), own code.
 */
class LookScreen(private val parent: Screen?) :
    CanvasScreen("Item appearance"),
    CoversHud {
    private val all = Wardrobe.items()
    private var stack = all.firstOrNull() ?: ItemStack.EMPTY

    /** Something changed, so the next picture lays the page out again. A color moves with the mouse and needs none. */
    private var isOld = false
    private val patterns = Wardrobe.patterns()
    private val materials = Wardrobe.materials()
    private val wheel = ColorWheel()
    private val name = input("Name") { text -> change { copy(name = text.ifEmpty { null }?.replace('&', '§')) } }
    private val search = input("Model") { isOld = true }
    private val color = WheelColor(
        { look.dye?.let(Theme::write).orEmpty() },
        { DyedItemColor.getOrDefault(stack, DyedItemColor.LEATHER_COLOR) },
    ) { text -> ItemLooks.set(stack, look.copy(dye = Theme.named(text))) }
    private val page = MenuPage(
        widths = WIDTH..WIDTH,
        sides = Sides(left = SideCard(SIDE..SIDE) { item() }),
        fit = PageFit(isFull = true),
    ) { changes() }
    private val look get() = ItemLooks.of(stack) ?: ItemLook()

    init {
        pick(stack)
    }

    private fun input(title: String, changed: (String) -> Unit) =
        EditBox(Minecraft.getInstance().font, 0, 0, WIDTH, LETTER, Component.literal(title)).apply {
            setBordered(false)
            setMaxLength(LONGEST)
            setResponder { if (isFocused) changed(it) }
        }

    private fun pick(stack: ItemStack) {
        this.stack = stack
        name.isFocused = false
        name.value = look.name?.replace('§', '&').orEmpty()
        isOld = true
    }

    private fun change(new: ItemLook.() -> ItemLook) {
        ItemLooks.set(stack, look.new())
        isOld = true
    }

    /** As the server sends it again, and the field for the name says so. */
    private fun reset(new: ItemLook.() -> ItemLook) {
        change(new)
        pick(stack)
    }

    override fun Canvas.draw() {
        if (isOld) page.renew()
        isOld = false
        page.draw(this, this@LookScreen)
    }

    private fun StyledComponents.item(): Box {
        if (stack.isEmpty) return text("§7Wear an item of SkyBlock or put one in your hotbar.")
        val others = all.map { one ->
            val state = MenuItemState.CHOSEN.takeIf { one.uuid == stack.uuid }
            slot(one, state, press = Press(wordTip(one.hoverName.string)) { pick(one) })
        }
        return groups(
            centred(large(stack, LARGE)),
            text(look.name ?: stack.hoverName.coded),
            slots(others, ACROSS),
            button("Reset all") { reset { ItemLook() } },
        )
    }

    private fun StyledComponents.changes(): Box {
        if (stack.isEmpty) return text("§7Nothing to change")
        val parts = listOfNotNull(
            part("Name", field(name, stack.hoverName.coded.replace('§', '&')), look.name) { copy(name = null) },
            part("Color", wheel()).takeIf { Wardrobe.hasColor(stack, look) },
            part("Trim", trims(), look.trim) { copy(trim = null) }.takeIf { Wardrobe.hasTrim(stack) },
            part("Glint", glint()),
            part("Model", models(), look.model) { copy(model = null) },
        )
        return groups(*parts.toTypedArray())
    }

    /** With a way back to what the server sent, once there is something of yours in it. */
    private fun StyledComponents.part(
        title: String,
        inside: Box,
        yours: String? = null,
        old: ItemLook.() -> ItemLook = { this },
    ): Box {
        val head = row("§e$title")
        return rows(if (yours == null) head else ends(head, link("Reset") { reset(old) }), inside)
    }

    private fun StyledComponents.wheel() = controls({ ColorWheel.SIZE }) { clicks, _ ->
        with(wheel) { wheel(color, clicks, 0, 0) }
    }

    private fun StyledComponents.glint(): Box {
        val ways = listOf("Vanilla" to null, "On" to true, "Off" to false)
        return flow(ways.map { (title, way) -> button(title, look.glint == way) { change { copy(glint = way) } } })
    }

    private fun StyledComponents.trims(): Box {
        val now = look.trim?.split(' ').orEmpty()
        val pattern = now.getOrNull(0) ?: patterns.firstOrNull()?.id ?: return text("§7This server has no trims")
        val material = now.getOrNull(1) ?: materials.firstOrNull()?.id.orEmpty()
        return groups(
            choices(patterns, now.getOrNull(0)) { change { copy(trim = "$it $material") } },
            choices(materials, now.getOrNull(1)) { change { copy(trim = "$pattern $it") } },
        )
    }

    private fun StyledComponents.models(): Box {
        val found = Wardrobe.models(search.value)
        val shown = found.take(MOST)
        val list = if (shown.isEmpty()) text("§7No item has this name") else choices(shown, look.model) { model(it) }
        val more = found.size - shown.size
        return rows(listOfNotNull(field(search, "Search"), list, row("§8$more more").takeIf { more > 0 }))
    }

    private fun model(id: String) = change { copy(model = id) }

    private fun StyledComponents.choices(all: List<Choice>, chosen: String?, pick: (String) -> Unit) = slots(
        all.map { one ->
            val state = MenuItemState.CHOSEN.takeIf { one.id == chosen }
            slot(one.stack, state, rarity = null, press = Press(wordTip(one.title)) { pick(one.id) })
        },
        WIDE,
    )

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean): Boolean {
        wheel.stopWriting()
        return super.mouseClicked(event, isDouble)
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        wheel.release()
        return super.mouseReleased(event)
    }

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double) = page.wheel(amount)

    override fun removed() = ItemLooks.save()

    override fun onClose() = minecraft.gui.setScreen(parent)

    private companion object {
        /** In pixels of the game. */
        const val WIDTH = 232
        const val SIDE = 110
        const val LETTER = 9

        /** How much larger than in a slot the item is. */
        const val LARGE = 5

        /** Slots in a row at the left, and at the right. */
        const val ACROSS = 5
        const val WIDE = 12
        const val MOST = 120
        const val LONGEST = 256
    }
}
