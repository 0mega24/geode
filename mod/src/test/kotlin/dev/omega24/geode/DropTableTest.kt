package dev.omega24.geode

import dev.omega24.geode.module.rates.DropTable
import dev.omega24.geode.module.rates.DropTable.Column
import dev.omega24.geode.module.rates.Recent
import kotlin.test.Test
import kotlin.test.assertEquals

class DropTableTest {
    private val rows = listOf(
        DropTable.Row("§5Flawless Ruby", 2.0, 60.0, 0.0),
        DropTable.Row("§fCoal", 640.0, null, 1280.0),
        DropTable.Row("§aEnchanted Coal", 4.0, 120.0, 1280.0),
    )

    private fun DropTable.names() = read(rows).map { it.name.drop(2) }

    @Test
    fun `a column sorts by the most first, and again the other way`() {
        val table = DropTable()
        assertEquals(listOf("Coal", "Enchanted Coal", "Flawless Ruby"), table.names())
        table.sort(Column.HOUR)
        assertEquals(listOf("Enchanted Coal", "Flawless Ruby", "Coal"), table.names())
        table.sort(Column.HOUR)
        assertEquals(listOf("Coal", "Flawless Ruby", "Enchanted Coal"), table.names())
        table.sort(Column.NAME)
        assertEquals(listOf("Coal", "Enchanted Coal", "Flawless Ruby"), table.names())
        table.sort(Column.COINS)
        assertEquals(listOf("Coal", "Enchanted Coal", "Flawless Ruby"), table.names(), "equal ones stand by name")
    }

    @Test
    fun `the search takes words in any order`() {
        val table = DropTable()
        table.words = "coal ench"
        assertEquals(listOf("Enchanted Coal"), table.names())
        table.words = "ruby coal"
        assertEquals(emptyList(), table.names())
    }

    @Test
    fun `the same drop adds up for a moment, and what a compactor took is none`() {
        val recent = Recent()
        recent.add("Coal", 3.0, 1_000)
        recent.add("Ruby", 1.0, 2_000)
        recent.add("Coal", 2.0, 3_000)
        recent.add("Coal", -5.0, 3_500)
        assertEquals(listOf("Coal" to 5.0, "Ruby" to 1.0), recent.last(5) { false }.map { it.name to it.count })
        recent.add("Coal", 1.0, 60_000)
        assertEquals(listOf(1.0, 5.0), recent.last(2) { it == "Ruby" }.map { it.count })
        assertEquals(listOf("Ruby"), recent.last(1) { it == "Coal" }.map { it.name })
    }
}
