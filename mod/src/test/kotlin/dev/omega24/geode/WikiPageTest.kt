package dev.omega24.geode

import dev.omega24.geode.module.wiki.Block.Fact
import dev.omega24.geode.module.wiki.Block.Grid
import dev.omega24.geode.module.wiki.Block.Heading
import dev.omega24.geode.module.wiki.Block.Table
import dev.omega24.geode.module.wiki.Block.Text
import dev.omega24.geode.module.wiki.Cell
import dev.omega24.geode.module.wiki.Field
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
        val eye = Cell("Test Eye", 16, picture = "Test Eye")
        val body = listOf(
            Text(listOf(Span("The Test Drill is a "), Span("Drill", 'b', "Drill"), Span(" & more."))),
            Heading("Usage", 2),
            Text(listOf(Span("First")), 1),
            Text(listOf(Span("Second")), 1),
            Table(
                listOf(
                    listOf(
                        Field(listOf(Text(listOf(Span("Name", 'e')))), isHead = true),
                        Field(listOf(Text(listOf(Span("Cost", 'e')))), isHead = true, across = 2),
                    ),
                    listOf(
                        Field(listOf(Text(listOf(Span("Drill"))))),
                        Field(
                            listOf(
                                Text(listOf(Span("5 "), Span("Test Eye", 'b', "Test Eye")), icon = "Test Eye"),
                                Text(listOf(Span("2 coins"))),
                            ),
                            down = 2,
                        ),
                    ),
                ),
            ),
            Grid(listOf(listOf(null, eye), listOf(null, Cell("Test Diamond", 1))), Cell("Test Drill", 1)),
        )
        assertEquals(body, page.body)
    }

    @Test
    fun `a collection is a table of its levels, with those of the next page and without the pages of the rewards`() {
        fun slot(name: String, text: String) = "<span class='invslot'><span class='invslot-item' " +
            "data-minetip-title='&amp;e$name' data-minetip-text='$text'><img alt='Red Dye.png' /></span></span>"

        fun level(name: String, needs: String, gift: String) =
            slot(
                name,
                "/&amp;7Progress: &amp;e0&amp;6\\/&amp;e$needs//" +
                    "&amp;7Rewards:/&amp;#160;&amp;7$gift/&amp;8+&amp;b4 XP//Click!",
            )

        fun menu(slots: String) = "<div class='mcui mcui-Chest'><div class='mcui-row'>$slots</div></div>"

        fun tab(slots: String, style: String = "") = "<div class='sbw-ui-tab-content'$style>${menu(slots)}</div>"
        val trade = "&amp;fBean &amp;7Trade"
        val hidden = " style='display: none;'"
        val html =
            tab(level("Bean I", "50", "&amp;9Bean Hat &amp;7Recipe") + level("Bean II", "1k", trade)) +
                tab(slot("Bean Hat", "&amp;7A hat"), hidden) +
                tab(level("Bean III", "2k", "&amp;aLuck") + level("Bean IV", "5k", "&amp;aLuck"), hidden)
        val table = WikiPage.read("Bean", html.replace('\'', '"')).body.single() as Table
        val texts =
            table.rows.map { row ->
                row.map { field -> (field.blocks.single() as Text).spans.joinToString("") { it.text } }
            }
        val expected = listOf(
            listOf("Level", "Needs", "Rewards"),
            listOf("I", "50", "Bean Hat Recipe, +4 XP"),
            listOf("II", "1k", "Bean Trade, +4 XP"),
            listOf("III", "2k", "Luck, +4 XP"),
            listOf("IV", "5k", "Luck, +4 XP"),
        )
        assertEquals(expected, texts)
        val hat = (table.rows[1][2].blocks.single() as Text).spans.first()
        assertEquals(Span("Bean Hat", '9', "Bean Hat"), hat)
    }
}
