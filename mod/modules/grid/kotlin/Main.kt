package dev.omega24.geode.module.grid

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Ability
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.LockedItems
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.Weight
import dev.omega24.geode.game.fuel
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Shape
import dev.omega24.geode.hud.Spring
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.UseMotion
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.hide
import dev.omega24.geode.hud.light
import dev.omega24.geode.hud.mark
import dev.omega24.geode.hud.show
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.util.ARGB
import net.minecraft.world.item.ItemStack

/** Hotbar and inventory as one floating 9x4 grid, or only one of them. Slots never move; items grow, swing and hop. */
class Main : Module() {
    override val title = "Hotbar and inventory"
    override val onByDefault = false

    override fun Scope.start() {
        val fuel by switch("fuel", "Drill fuel")
        val ability by switch("ability", "Item ability cooldowns")
        lateinit var grid: Grid
        val place = part()

        fun put(rows: String) {
            place.stop()
            grid = Grid(Rows.entries.first { it.word == rows }, { fuel }, { ability })
            place.run {
                if (grid.holdsItems) hide(VanillaHudElements.HOTBAR)
                GameEvents.used.listen(grid.motion::start)
                Theme.changed.listen { grid.backs = null }
                show(grid)
            }
        }
        val rows = setting("rows", "Shown rows", Rows.BOTH.word, Kind.Choice(Rows.entries.map { it.word }), ::put)
        val use = setting("use", "Use animation", "press", UseMotion.STYLES) {
            UseMotion.style = it
        }
        UseMotion.style = use.value
        onStop { UseMotion.style = "off" }
        put(rows.value)
    }
}

/** Which slots of you it has, as the game counts them. Without the hotbar that of the game stays. */
private enum class Rows(val slots: IntRange) {
    BOTH(0 until 36),
    HOTBAR(0 until 9),
    INVENTORY(9 until 36),
    ;

    val word = name.lowercase()
}

private class Grid(
    private val rows: Rows,
    private val showsFuel: () -> Boolean,
    private val showsAbility: () -> Boolean,
) : HudPart("grid", Zone.RIGHT, 0) {
    override val kind get() = PartKind.PICTURE
    override val width get() = 9 * (SLOT_WIDTH + 1) - 1
    override val height get() = rows.slots.count() / 9 * (SLOT_HEIGHT + 1) - 1

    override val weight get() = Weight.BIG
    override val holdsItems get() = rows != Rows.INVENTORY

    // The menu shows the same items, larger.
    override val inMenus get() = false

    private class Slot {
        var stack: ItemStack = ItemStack.EMPTY
        var count = 0

        // The rarity stands in the lore, so it is read again only when another stack is in the slot.
        var rarity: Rarity? = null
        var ability = ""
        var text = ""
        var textWidth = 0
        var fuel: Float? = null
        val size = Spring(OTHER_SCALE)
        val picture = ItemPicture()
    }

    val motion = UseMotion { look }

    /** The backgrounds of all slots; null when one of them has changed. */
    var backs: Shape? = null
    private val slots = List(36) { Slot() }
    private val frame = Spring(-1f, stiffness = 700f, damping = 38f)

    override fun Canvas.draw() {
        val player = Minecraft.getInstance().player ?: return
        val selected = player.inventory.selectedSlot
        for (index in rows.slots) {
            val slot = slots[index]
            update(slot, player.inventory.getItem(index))
            slot.size.step(if (index == selected) 1f else OTHER_SCALE, seconds)
        }
        (backs ?: backs().also { backs = it }).draw(graphics)
        if (holdsItems) frame(selected)
        for (index in rows.slots) {
            if (index != selected) item(player, index, cell(index))
        }
        // On top of its neighbours while it is larger than its slot.
        if (holdsItems) item(player, selected, cell(selected))
    }

    /** Around the slot that you hold. */
    private fun Canvas.frame(selected: Int) {
        if (frame.value < 0) frame.value = selected.toFloat()
        val row = cell(selected) / 9f
        at(frame.step(selected.toFloat(), seconds) * (SLOT_WIDTH + 1), row * (SLOT_HEIGHT + 1)) {
            light(0, 0, SLOT_WIDTH, SLOT_HEIGHT)
        }
    }

    private fun update(slot: Slot, stack: ItemStack) {
        if (slot.stack === stack && slot.count == stack.count) return
        // Hypixel sends the same item again all the time; only something new makes it hop.
        val isNew = !stack.isEmpty && (!ItemStack.isSameItem(slot.stack, stack) || stack.count > slot.count)
        if (isNew) slot.size.speed += HOP
        if (slot.stack !== stack) {
            slot.rarity = if (stack.isEmpty) null else Rarity.of(stack)
            backs = null
            slot.ability = Ability.on(stack)
            slot.fuel = stack.fuel
        }
        slot.stack = stack
        slot.count = stack.count
        slot.text = "${stack.count}"
        slot.textWidth = Minecraft.getInstance().font.width(slot.text)
    }

    private fun backs() = Shape(width, height, 6 * slots.size).apply {
        for (index in rows.slots) {
            val x = cell(index) % 9 * (SLOT_WIDTH + 1)
            val y = cell(index) / 9 * (SLOT_HEIGHT + 1)
            spot(x, y, SLOT_WIDTH, SLOT_HEIGHT, Theme.slot)
            slots[index].rarity?.let { spot(x, y, SLOT_WIDTH, SLOT_HEIGHT, ARGB.color(TINT, it.color)) }
        }
    }

    /** The game counts the hotbar first; on screen it is the lowest row. */
    private fun cell(index: Int) = (index - if (rows == Rows.HOTBAR) 0 else 9).mod(36)

    private fun Canvas.item(player: LocalPlayer, index: Int, cell: Int) {
        val slot = slots[index]
        val stack = slot.stack
        if (stack.isEmpty) return
        val x = cell % 9 * (SLOT_WIDTH + 1)
        val y = cell / 9 * (SLOT_HEIGHT + 1)
        val size = slot.size.value
        val time = motion.time(index)
        UseMotion.light(graphics, x, y, SLOT_WIDTH, SLOT_HEIGHT, time)
        at(x + SLOT_WIDTH / 2f, y + SLOT_HEIGHT / 2f, size) {
            // Leans into the movement and comes to rest with it.
            graphics.pose().rotate((slot.size.speed * LEAN).coerceIn(-MOST_LEAN, MOST_LEAN))
            UseMotion.move(graphics.pose(), 0f, 0f, time)
            graphics.pose().translate(-8f, -8f)
            slot.picture.draw(graphics, stack, 0, 0, index, player, index == player.inventory.selectedSlot)
            val fuel = slot.fuel
            if (fuel != null && showsFuel()) {
                bar((13 * fuel).toInt(), if (fuel < LOW) Theme.red else Theme.green)
            } else if (stack.isBarVisible) {
                bar(stack.barWidth, ARGB.opaque(stack.barColor))
            }
            // The same place on the item as in every other menu, so it grows with it.
            if (stack.count > 1) text(slot.text, 17 - slot.textWidth, 9)
        }
        val mark = if (LockedItems.hasSlot(index)) {
            LockedItems.LOCKED
        } else if (LockedItems.has(stack)) {
            LockedItems.STAR
        } else {
            null
        }
        if (mark != null) graphics.mark(mark, x + 1, y + 1, 0.5f)
        // One wait on one item: the game often shows the same one.
        if (showsAbility() && slot.ability.isNotEmpty() && wait(slot.ability, x, y)) return
        val wait = player.cooldowns.getCooldownPercent(stack, 0f)
        if (wait > 0) {
            val part = (SLOT_HEIGHT * wait).toInt().coerceAtLeast(1)
            fill(x, y + SLOT_HEIGHT - part, SLOT_WIDTH, part, Theme.cooldown)
        }
    }

    private fun Canvas.bar(width: Int, color: Int) {
        // As in the game: dark where it is empty, or that looks like a second bar.
        fill(2, 13, 13, 2, Theme.meter)
        fill(2, 13, width, 1, color)
    }

    /** The slot fills up from below, with the seconds that are left. */
    private fun Canvas.wait(ability: String, x: Int, y: Int): Boolean {
        val now = Dates.now()
        val seconds = Ability.seconds(now, ability)
        if (seconds == 0) return false
        val part = (SLOT_HEIGHT * Ability.share(now, ability)).toInt()
        fill(x, y, SLOT_WIDTH, part, Theme.shade)
        val text = "$seconds"
        text(text, x + (SLOT_WIDTH - font.width(text) + 1) / 2, y + 5, Theme.aqua)
        return true
    }

    private companion object {
        const val LOW = 0.1f
        const val SLOT_WIDTH = 18
        const val SLOT_HEIGHT = 18
        const val OTHER_SCALE = 0.625f
        const val HOP = 9f
        const val LEAN = 0.035f
        const val MOST_LEAN = 0.3f
        const val TINT = 43
    }
}
