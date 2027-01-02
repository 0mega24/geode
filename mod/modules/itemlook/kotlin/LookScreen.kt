package dev.omega24.geode.module.itemlook

import dev.omega24.geode.game.Doll
import dev.omega24.geode.game.ItemLook
import dev.omega24.geode.game.ItemLooks
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.TrimFolder
import dev.omega24.geode.game.uuid
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.ui.CanvasScreen
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.LayoutBuilder
import dev.omega24.geode.ui.components.MenuPage
import dev.omega24.geode.ui.components.PageFit
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.SideCard
import dev.omega24.geode.ui.components.Sides
import dev.omega24.geode.ui.components.StillParts
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.WordTip
import dev.omega24.geode.ui.components.button
import dev.omega24.geode.ui.components.centred
import dev.omega24.geode.ui.components.controls
import dev.omega24.geode.ui.components.large
import dev.omega24.geode.ui.components.slot
import dev.omega24.geode.ui.components.slots
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.DyedItemColor
import java.nio.file.Path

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
    private val wheel = PageWheel { isOld = true }
    private val name = NamePart(wheel)
    private val trim = TrimPart(wheel) { stack }
    private var doll: Doll? = null
    private var seen = TrimFolder.OWN.changes
    private val color = ColorPicker(
        wheel,
        Colored(
            now = { look.dye },
            usual = { DyedItemColor.getOrDefault(stack, DyedItemColor.LEATHER_COLOR) },
            set = { color -> ItemLooks.change(stack) { copy(dye = color) } },
        ),
    )
    private var chosen = Topic.NAME
    private val page: MenuPage = MenuPage(
        widths = WIDTH..WIDTH,
        sides = Sides(left = SideCard(SIDE..SIDE) { item() }),
        still = StillParts(top = { topics() }, foot = { reset() }),
        fit = PageFit(isFull = true, most = HIGH),
    ) { changes() }
    private val look get() = ItemLooks.of(stack) ?: ItemLook()

    init {
        pick(stack)
    }

    private fun pick(stack: ItemStack) {
        this.stack = stack
        name.show(stack)
        doll = Wardrobe.doll(stack)
        isOld = true
    }

    private fun change(new: ItemLook.() -> ItemLook) {
        ItemLooks.change(stack, new)
        isOld = true
    }

    /** As the server sends it again, and the field for the name says so. */
    private fun reset(new: ItemLook.() -> ItemLook) {
        change(new)
        pick(stack)
    }

    override fun Canvas.draw() {
        if (isOld || seen != TrimFolder.OWN.changes) page.renew()
        seen = TrimFolder.OWN.changes
        isOld = false
        page.draw(this, this@LookScreen)
    }

    private fun StyledComponents.item(): Box {
        if (stack.isEmpty) return text("§7Wear a SkyBlock item or put one in your hotbar.")
        val others = all.map { one ->
            val state = MenuItemState.CHOSEN.takeIf { one.uuid == stack.uuid }
            slot(one, state, press = Press(WordTip(one.hoverName.string)) { pick(one) })
        }
        return groups(
            if (doll != null && (topic == Topic.DYE || topic == Topic.TRIM)) worn() else centred(large(stack, LARGE)),
            shownName(),
            list("Items", listOf(slots(others, ACROSS))),
            button("Reset all") { reset { ItemLook() } },
        )
    }

    /** Color and trim look another way on you than in a slot. */
    private fun StyledComponents.worn() = controls({ TALL }) { clicks, width ->
        doll?.draw(graphics, clicks.place(0, 0, width, TALL), this@LookScreen.mouseX, this@LookScreen.mouseY)
    }

    /** The name on the other pages; on its own it stands there already, and large. */
    private fun StyledComponents.shownName() = controls({ LayoutBuilder.LETTER }) { _, width ->
        if (topic == Topic.NAME) return@controls
        val name = ItemLooks.name(stack, stack.hoverName)
        val scale = (width / font.width(name).toFloat()).coerceAtMost(1f)
        at((width - font.width(name) * scale) / 2, 0f, scale) { text(name, 0, 0) }
    }

    private enum class Topic(val title: String) {
        NAME("Name"),
        DYE("Dye"),
        TRIM("Trim"),
        GLINT("Glint"),
        MODEL("Model"),
    }

    /** What this item can have; a sword takes no dye and no trim. */
    private fun fits(topic: Topic) = when (topic) {
        Topic.DYE -> Wardrobe.hasColor(stack, look)
        Topic.TRIM -> Wardrobe.hasTrim(stack)
        Topic.NAME, Topic.GLINT, Topic.MODEL -> true
    }

    private val topic get() = chosen.takeIf(::fits) ?: Topic.NAME

    /** One at a time, so all of it can be seen. */
    private fun StyledComponents.topics() = flow(
        Topic.entries.filter(::fits).map { one ->
            button(one.title, one == topic) {
                chosen = one
                page.restart()
            }
        },
    )

    private fun StyledComponents.changes(): Box {
        if (stack.isEmpty) return text("§7Nothing to change")
        return when (topic) {
            Topic.NAME -> with(name) { name() }
            Topic.DYE -> with(color) { colors() }
            Topic.TRIM -> with(trim) { trims() }
            Topic.GLINT -> glint()
            Topic.MODEL -> models()
        }
    }

    /** Back to what the server sent, for this topic alone. */
    private fun StyledComponents.reset(): Box {
        val new = when (topic) {
            Topic.NAME -> look.copy(name = null)
            Topic.DYE -> look.copy(dye = null)
            Topic.TRIM -> look.copy(trim = null, trimColors = null, trimFile = null, trimMoves = null)
            Topic.GLINT -> look.copy(glint = null)
            Topic.MODEL -> look.copy(model = null)
        }
        return if (new == look) row("") else button("Reset ${topic.title.lowercase()}") { reset { new } }
    }

    private fun StyledComponents.glint(): Box {
        val ways = listOf("Vanilla" to null, "On" to true, "Off" to false)
        return flow(ways.map { (title, way) -> button(title, look.glint == way) { change { copy(glint = way) } } })
    }

    private fun StyledComponents.models(): Box {
        val now = Wardrobe.models.find { it.id == look.model }
        return choices("Model", Wardrobe.models, now) { change { copy(model = it.id) } }
    }

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean): Boolean {
        wheel.wheel.stopWriting()
        return super.mouseClicked(event, isDouble)
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        wheel.release()
        name.release()
        return super.mouseReleased(event)
    }

    /** Pictures of a trim, which the item has on at once. */
    override fun onFilesDrop(files: List<Path>) {
        if (!fits(Topic.TRIM)) return
        chosen = Topic.TRIM
        trim.take(files)
        page.restart()
    }

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double) = page.wheel(amount)

    override fun removed() = ItemLooks.save()

    override fun onClose() = minecraft.gui.setScreen(parent)

    private companion object {
        /** In pixels of the game. */
        const val WIDTH = 232
        const val SIDE = 110

        /** As much as the name needs, which is the most of all but the models. */
        const val HIGH = 232

        /** How much larger than in a slot the item is. */
        const val LARGE = 5

        /** You, with the item on. */
        const val TALL = 100

        /** Slots in a row at the left. */
        const val ACROSS = 5
    }
}
