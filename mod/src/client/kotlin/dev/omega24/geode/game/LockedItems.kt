package dev.omega24.geode.game

import com.google.gson.Gson
import dev.omega24.geode.core.SafeFile
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.core.log
import net.minecraft.client.Minecraft
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack

/** Items and slots that you want to keep. The protect module acts on it; others may show it. */
object LockedItems {
    private class Data(
        val items: MutableSet<String> = mutableSetOf(),
        val slots: MutableSet<Int> = mutableSetOf(),
        /** Any slot, and the one in the hotbar that it changes places with. */
        val pairs: MutableMap<Int, Int> = mutableMapOf(),
    )

    /** The pictures of a kept item and of a locked slot. */
    const val STAR = "kept"
    const val LOCKED = "locked"

    private val file = SafeFile(dataDir.resolve("kept.json"), "No item and no slot is locked now")

    // Read at once and not when the first item is asked for, so you hear of a broken file before you drop something.
    private val data = file.read { Gson().fromJson(it, Data::class.java) ?: Data() } ?: Data()
    private var isUsed = false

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
        return stack.uuid.let { it.isNotEmpty() && it in data.items }
    }

    /** [index] as the inventory counts: the hotbar is 0 to 8. */
    fun hasSlot(index: Int) = isUsed && index in data.slots

    fun hasSlot(slot: Slot) =
        slot.container === Minecraft.getInstance().player?.inventory && hasSlot(slot.containerSlot)

    /** Returns whether it is kept now; null when the item cannot be told from others. */
    fun toggle(stack: ItemStack): Boolean? {
        val id = stack.uuid.ifEmpty { return null }
        return flip(data.items, id)
    }

    fun toggleSlot(index: Int) = flip(data.slots, index)

    fun partner(slot: Int) = data.pairs[slot] ?: data.pairs.entries
        .firstOrNull { it.value == slot }
        ?.key

    /** A slot has one partner, so the pairs that these two were in are gone. */
    fun pair(slot: Int, hotbar: Int) {
        data.pairs.entries.removeIf { it.key in setOf(slot, hotbar) || it.value in setOf(slot, hotbar) }
        data.pairs[slot] = hotbar
        save()
    }

    fun part(slot: Int) {
        data.pairs.entries.removeIf { it.key == slot || it.value == slot }
        save()
    }

    private fun <T> flip(all: MutableSet<T>, one: T): Boolean {
        val isNew = all.add(one)
        if (!isNew) all.remove(one)
        save()
        return isNew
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
