package dev.omega24.geode

import dev.omega24.geode.module.wiki.Block.Fact
import dev.omega24.geode.module.wiki.Block.Grid
import dev.omega24.geode.module.wiki.Block.Heading
import dev.omega24.geode.module.wiki.Block.Text
import dev.omega24.geode.module.wiki.Cell
import dev.omega24.geode.module.wiki.Span
import dev.omega24.geode.module.wiki.WikiPage
import kotlin.test.Test
import kotlin.test.assertEquals

/** The same tags and classes as the pages of the wiki, with a text of our own. */
class WikiPageTest {
    private val page = WikiPage.read("Test Drill", javaClass.getResource("/wiki/page.html")!!.readText())

    @Test
    fun `the box holds the facts, without prices that a browser would load`() {
        val facts = listOf(
            Fact("Rarity", listOf(Span("RARE", '9', "Rarity"))),
            Fact("Stats", listOf(Span("Damage", 'c', "Damage"), Span(": 100"), Span(", ", '7'), Span("Speed: 5"))),
            Heading("Shop", 3),
            Fact("Sell", listOf(Span("56,000", '6'))),
        )
        assertEquals(facts, page.facts)
    }

    @Test
    fun `the text keeps links, lists, tables and grids`() {
        val eye = Cell("Test Eye", 16)
        val body = listOf(
            Text(listOf(Span("The Test Drill is a "), Span("Drill", 'b', "Drill"), Span(" & more."))),
            Heading("Usage", 2),
            Text(listOf(Span("First")), 1),
            Text(listOf(Span("Second")), 1),
            Text(listOf(Span("Name", 'e'), Span("  |  ", '8'), Span("Cost", 'e'))),
            Text(listOf(Span("Drill"), Span("  |  ", '8'), Span("5"))),
            Grid(listOf(listOf(null, eye), listOf(null, Cell("Test Diamond", 1))), Cell("Test Drill", 1)),
        )
        assertEquals(body, page.body)
    }
}
