package dev.omega24.geode

import dev.omega24.geode.data.SkyItem
import dev.omega24.geode.module.tooltips.Enchants
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class EnchantsTest {
    private val enchants = Enchants.load()

    private fun colors(line: String, all: Enchants = enchants) = all.names(line, isFirst = true)?.map { all.paint(it) }

    @TestFactory
    fun `enchants show how high they are, and other lines stay`() = table(
        "§9Sharpness VII, Smite II" gives listOf("§6Sharpness VII", "§7Smite II"),
        "§9Sharpness VII, Brand New Thing IV" gives listOf("§6Sharpness VII", "§9Brand New Thing IV"),
        "§7Gain §a+5 Strength II" gives null,
        "§9Brand New II" gives null,
        "" gives null,
        rule = ::colors,
    )

    @Test
    fun `the line of an unknown enchant keeps its colours`() =
        assertEquals(listOf("§9Compact IX"), enchants.names("§9Compact IX §8899,493", isFirst = true))

    private fun book(level: Int, name: String) = SkyItem(
        "BRAND_NEW;$level",
        "§fEnchanted Book",
        listOf("§8Combinable in Anvil", "", "§9$name"),
        "minecraft:enchanted_book",
        0,
        "",
    )

    @TestFactory
    fun `new enchants come from the item data`() = table(
        Case(
            "a new one",
            "§9Brand New II, §9Brand New I" to listOf(book(1, "Brand New I"), book(2, "Brand New II")),
            listOf("§6Brand New II", "§7Brand New I"),
        ),
        Case(
            "a higher level of one that we have counts nothing",
            "§9Sharpness VIII" to listOf(book(9, "Sharpness IX")),
            listOf("§5Sharpness VIII"),
        ),
        rule = { (line, books) -> colors(line, Enchants.load().apply { learn(books) }) },
    )

    private class On(val type: String, val own: Set<String>, val lore: List<String> = emptyList()) {
        override fun toString() = "$type with ${own + lore}"
    }

    /** `Applied To: Sword, Longsword, Bow` says the book of Swarm. An item has one ultimate. */
    @TestFactory
    fun `what is missing on an item`() = table(
        (On("HELMET", setOf("protection", "ultimate_wisdom")) to "Rejuvenate") gives "missing",
        (On("HELMET", setOf("protection", "ultimate_wisdom")) to "Protection") gives "no",
        (On("HELMET", setOf("protection", "ultimate_wisdom")) to "Blast Protection") gives "no",
        (On("HELMET", setOf("protection", "ultimate_wisdom")) to "Legion") gives "no",
        (On("DRILL", setOf("experience")) to "Flowstate") gives "ultimate",
        (On("SWORD", setOf("looting"), listOf("Chimera V, Looting III")) to "Looting") gives "no",
        (On("SWORD", setOf("critical"), listOf("Critical VI")) to "Looting") gives "missing",
        (On("HELMET", setOf("growth")) to "Looting") gives "no",
        (On("BOW", setOf("power")) to "Swarm") gives "ultimate",
        (On("GAUNTLET", setOf("experience")) to "Swarm") gives "no",
        rule = { (item, name) ->
            when (name) {
                in enchants.missing(item.type, item.own, item.lore) -> "missing"
                in enchants.ultimates(item.type, item.own, item.lore) -> "ultimate"
                else -> "no"
            }
        },
    )

    /** Hypixel's own book: "Looting VI ... Applicable on: Axes, Fishing Rods, Mining Tools, Weapons". */
    @TestFactory
    fun `looting goes on each tool and weapon that its book names`() =
        each(listOf("AXE", "FISHING_ROD", "PICKAXE", "DRILL", "GAUNTLET", "SWORD", "BOW")) { type ->
            enchants.missing(type, setOf("experience")).let { all -> "$all".takeIf { "Looting" !in all } }
        }

    @TestFactory
    fun `an item has one ultimate`() = table(
        On("DRILL", setOf("ultimate_flowstate")) gives emptyList(),
        Case(
            "its name is on the item, also when our list has another id for it",
            On("DRILL", setOf("experience"), listOf("Flowstate III")),
            emptyList(),
        ),
        rule = { enchants.ultimates(it.type, it.own, it.lore) },
    )

    @Test
    fun `an ultimate is not among the others that are missing`() {
        val ultimates = enchants.ultimates("DRILL", setOf("experience"))
        assertFalse(enchants.missing("DRILL", setOf("experience")).any(ultimates::contains))
    }

    @Test
    fun `growing enchants tell the next level`() = assertEquals(
        listOf("§7Expertise 3: §f70§7/100"),
        enchants.growing(mapOf("expertise" to 2)) { if (it == "expertise_kills") 70 else null },
    )
}
