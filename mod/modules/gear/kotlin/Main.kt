package dev.omega24.geode.module.gear

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.OwnPet
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.Sidebars
import dev.omega24.geode.game.WornEquipment
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CardRows
import dev.omega24.geode.hud.Cards
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.PartStyle
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.show
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** Armor, equipment, pet and arrows above the item grid. */
class Main : Module() {
    override val title = "Armor, equipment and pet"
    override val onByDefault get() = false

    override fun Scope.start() {
        val armor by switch("armor", "Armor")
        val equipment by switch("equipment", "Equipment")
        val pet by switch("pet", "Active pet and its level")
        val arrows by switch("arrows", "Arrows left, red when few")
        val quiver = Quiver()
        val petLine = Pet()
        GameEvents.tick.listen { game ->
            val slot = game.player?.inventory?.getItem(8) ?: return@listen
            quiver.read(slot)
        }
        ScreenTextReader.tabRead.listen { petLine.read() }
        OwnPet.changed.listen { petLine.read() }
        Theme.changed.listen { petLine.read() }
        petLine.read()
        show(Armor { armor })
        show(Equipment { equipment })
        show(petLine.apply { isWanted = { pet } })
        GameEvents.tick.listen { Sidebars.blocks = if (petLine.isHere) setOf(PET) else emptySet() }
        onStop { Sidebars.blocks = emptySet() }
        show(quiver.apply { isWanted = { arrows } })
    }
}

private class Armor(private val isWanted: () -> Boolean) : HudPart("armor", Zone.RIGHT, 1) {
    override val kind get() = PartKind.PICTURE
    private val pictures = List(4) { ItemPicture() }

    override val width get() = 4 * 18
    override val height get() = 16

    /** Without a card its room stays free, so that nothing moves when you put a piece on. */
    override val visible get() = isWanted() && (!card || SLOTS.any { !worn(it).isEmpty })
    override val inMenus get() = false

    override fun Canvas.draw() {
        SLOTS.forEachIndexed { i, slot -> pictures[i].draw(graphics, worn(slot), i * 18 + 1, 0) }
    }

    private fun worn(slot: EquipmentSlot) = Minecraft.getInstance().player?.getItemBySlot(slot) ?: ItemStack.EMPTY

    private companion object {
        val SLOTS = listOf(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)
    }
}

/** Hypixel shows these only in a menu, so they are as they were when you last had one open. */
private class Equipment(private val isWanted: () -> Boolean) : HudPart("equipment", Zone.RIGHT, 1) {
    override val kind get() = PartKind.PICTURE
    private val pictures = List(4) { ItemPicture() }

    override val width get() = 4 * 18
    override val height get() = 16
    override val visible get() = isWanted() && WornEquipment.items.any { !it.isEmpty }
    override val inMenus get() = false

    override fun Canvas.draw() =
        WornEquipment.items.forEachIndexed { i, stack -> pictures[i].draw(graphics, stack, i * 18 + 1, 0) }
}

private const val PET = "Pet"

/** From the pet block of the tab list, which you can turn on in Hypixel's tab settings. */
private class Pet : HudPart("pet", Zone.RIGHT, 2) {
    override val kind get() = PartKind.VALUE
    var isWanted = { true }
    private var rows: CardRows? = null

    override val width get() = rows?.width ?: LEAST
    override val comes get() = TEXT + (Style.NUMBERS to "full")
    override val height get() = rows?.height ?: 0
    override val visible get() = isWanted() && rows != null
    override val inMenus get() = false

    /** Whether it shows on this island, so that no other part has to. */
    val isHere get() = visible && layout.isHere

    fun read() {
        rows = Cards.petLine(ScreenTextReader.tab)?.let { CardRows(it, maxOf(LEAST, CardRows.wish(it)), look) }
    }

    override fun Canvas.draw() {
        rows?.draw(this, 0, 0)
    }

    private companion object {
        const val LEAST = 120
    }
}

/** Hypixel puts the arrow in the last slot while you hold a bow, with the count in its text. */
private class Quiver : HudPart("quiver", Zone.RIGHT, 3) {
    override val kind get() = PartKind.VALUE
    var isWanted = { true }
    private var stack: ItemStack = ItemStack.EMPTY
    private var shown: PartStyle? = null
    private var text: Component = Component.empty()

    override val width get() = Minecraft.getInstance().font.width(text)
    override val height get() = 9
    override val comes get() = TEXT + (Style.NUMBERS to "full")
    override val visible get() = isWanted() && !stack.isEmpty
    override val inMenus get() = false

    fun read(slot: ItemStack) {
        if (slot === stack && look === shown) return
        shown = look
        stack = if (slot.item in ARROWS) slot else ItemStack.EMPTY
        if (stack.isEmpty) return
        val left = stack.lore
            .firstNotNullOfOrNull { LEFT.find(it) }
            ?.groupValues
            ?.drop(1)
            ?.first(String::isNotEmpty) ?: "${stack.count}"
        val few = (left.replace(",", "").toIntOrNull() ?: 0) < FEW
        text = Theme.paint("§7${stack.plainName} ${if (few) "§c" else "§f"}${look.numbers(left)}", look.ink)
    }

    override fun Canvas.draw() = text(text, width - font.width(text), 0)

    private companion object {
        const val FEW = 200
        val ARROWS = setOf(Items.ARROW, Items.SPECTRAL_ARROW, Items.TIPPED_ARROW)
        val LEFT by HypixelValues.pattern("items.left")
    }
}
