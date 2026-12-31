package dev.omega24.geode.game

import com.google.common.collect.MapMaker
import com.google.gson.Gson
import dev.omega24.geode.core.SafeFile
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.core.log
import dev.omega24.geode.data.HypixelValues
import net.minecraft.client.Minecraft
import net.minecraft.core.component.DataComponents
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.CustomData

/** Items and slots that you want to keep. The protect module acts on it; others may show it. */
object LockedItems {
    /** The pictures of a kept item and of a locked slot. */
    const val STAR = "kept"
    const val LOCKED = "locked"
    private const val ANY_HUNTING_BOX = "hunting box"
    private val HUNTING_BOX by HypixelValues.pattern("items.hunting_box")

    private val file = SafeFile(dataDir.resolve("kept.json"), "No item and no slot is locked now")

    // Read at once and not when the first item is asked for, so you hear of a broken file before you drop something.
    private val data = file.read { Gson().fromJson(it, LockedSlots::class.java) ?: LockedSlots() } ?: LockedSlots()
    private val boxes = MapMaker().weakKeys().makeMap<CustomData, Boolean>()
    private var isUsed = false

    /** While you change worlds nothing tells where you are, so the island before counts. */
    private var island = ""
    private val here: LockedSlots.Locks get() {
        island = Boards.place.island.ifEmpty { island }
        return data.at(StorageContents.profile, island == "The Rift")
    }

    /** Before the held item is dropped. Whoever sets [Drop.isStopped] keeps it. */
    val dropping = Signal<Drop>()

    class Drop(val stack: ItemStack, val slot: Int) {
        var isStopped = false
    }

    fun start() {
        isUsed = true
    }

    fun stop() {
        isUsed = false
    }

    fun has(stack: ItemStack): Boolean {
        if (!isUsed || stack.isEmpty || data.items.isEmpty()) return false
        return stack.uuid in data.items || (ANY_HUNTING_BOX in data.items && isHuntingBox(stack))
    }

    /** [index] as the inventory counts: the hotbar is 0 to 8. */
    fun hasSlot(index: Int) = isUsed && index in here.slots

    fun hasSlot(slot: Slot) =
        slot.container === Minecraft.getInstance().player?.inventory && hasSlot(slot.containerSlot)

    /** Returns whether it is kept now; null when the item cannot be told from others. */
    fun toggle(stack: ItemStack): Boolean? {
        val name = if (isHuntingBox(stack)) ANY_HUNTING_BOX else stack.uuid.ifEmpty { return null }
        val isNew = name !in data.items && stack.uuid !in data.items
        if (isNew) data.items += name else data.items -= setOf(name, stack.uuid)
        save()
        return isNew
    }

    /** The hunting box gets another uuid whenever it changes, so it is told by its id or by what only it has. */
    private fun isHuntingBox(stack: ItemStack): Boolean {
        val data = stack.get(DataComponents.CUSTOM_DATA) ?: return false
        return boxes.getOrPut(data) { (stack.hidden?.keySet().orEmpty() + stack.skyId).any(HUNTING_BOX::matches) }
    }

    fun toggleSlot(index: Int): Boolean {
        val slots = here.slots
        val isNew = slots.add(index)
        if (!isNew) slots.remove(index)
        save()
        return isNew
    }

    fun partner(slot: Int) = here.pairs[slot] ?: here.pairs.entries
        .firstOrNull { it.value == slot }
        ?.key

    /** A slot has one partner, so the pairs that these two were in are gone. */
    fun pair(slot: Int, hotbar: Int) {
        val pairs = here.pairs
        pairs.entries.removeIf { it.key in setOf(slot, hotbar) || it.value in setOf(slot, hotbar) }
        pairs[slot] = hotbar
        save()
    }

    fun part(slot: Int) {
        here.pairs.entries.removeIf { it.key == slot || it.value == slot }
        save()
    }

    private fun save() {
        file.write(Gson().toJson(data))
    }

    fun drop(stack: ItemStack, slot: Int): Boolean {
        if (!Boards.mayBeSkyBlock) return false
        return try {
            Drop(stack, slot).also(dropping::send).isStopped
        } catch (e: RuntimeException) {
            log.error("Could not tell whether to keep the item, so it stays", e)
            true
        }
    }
}
