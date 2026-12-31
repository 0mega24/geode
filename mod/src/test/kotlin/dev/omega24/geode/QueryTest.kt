package dev.omega24.geode

import com.mojang.serialization.JsonOps
import dev.omega24.geode.module.storage.Query
import net.minecraft.nbt.CompoundTag
import org.junit.jupiter.api.TestFactory

/** Real items, from recordings; two enchants in one book are the lines of two of them. */
class QueryTest {
    private class Thing(val name: String, val data: CompoundTag, val lore: List<String>) {
        override fun toString() = "$name $data"
    }

    private fun real(key: String) = TooltipItems.pictured.getValue(key).let { Thing(it.lines[0], it.data, it.lines.drop(1)) }

    private fun book(vararg enchants: Pair<String, Int>, lore: List<String>): Thing {
        val levels = CompoundTag().apply { enchants.forEach { (id, level) -> putInt(id, level) } }
        val data = CompoundTag().apply {
            putString("id", "ENCHANTED_BOOK")
            put("enchantments", levels)
        }
        return Thing("Enchanted Book", data, lore)
    }

    private val looting = real("book-looting")
    private val flowstate = real("book-flowstate")
    private val sword = real("pooch-sword")
    private val both = book("syphon" to 4, "scavenger" to 3, lore = listOf("Combinable in Anvil", "", "Drain IV", "", "Scavenger III"))
    private val none = book(lore = listOf("COMMON"))

    @TestFactory
    fun `a book is found by its enchant, and a sword that has it is not`() = table(
        (looting to "Looting") gives true,
        (looting to "Looting VI") gives true,
        (looting to "looting 6") gives true,
        (looting to "looting 5") gives false,
        (looting to "Enchanted Book") gives true,
        (looting to "magic find") gives false,
        (flowstate to "Flowstate I") gives true,
        (both to "drain iv") gives true,
        (both to "scavenger 3") gives true,
        (both to "scavenger 4") gives false,
        (none to "Enchanted Book") gives true,
        (none to "Looting") gives false,
        (sword to "Looting") gives false,
        (sword to "Pooch") gives true,
        (real("crocodile-shard") to "Pure Reptile") gives true,
        rule = { (item, text) -> item.found(text, readsLore = false) },
    )

    @TestFactory
    fun `with the setting also by its description`() = table(
        (sword to "Looting") gives true,
        (looting to "magic find") gives true,
        rule = { (item, text) -> item.found(text, readsLore = true) },
    )

    private fun Thing.found(text: String, readsLore: Boolean) = Query(text, readsLore).finds(name, data, lore)
}
