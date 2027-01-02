package dev.omega24.geode

import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.CardRows
import dev.omega24.geode.hud.HudSpace
import dev.omega24.geode.hud.Sections
import dev.omega24.geode.hud.ShrinkStep
import org.junit.jupiter.api.TestFactory

/** How a part gives way when there is not enough room. */
class RoomTest {
    private class Column(val heights: List<List<Int>>, val room: Int)

    @TestFactory
    fun `text gets smaller first, the last of the column begins, and nothing gives way without need`() = table(
        Case("all have room", Column(listOf(listOf(90, 60, 40), listOf(30, 20)), 120), listOf(0, 0)),
        Case("the last one is enough", Column(listOf(listOf(90, 60, 40), listOf(30, 20)), 110), listOf(0, 1)),
        Case("both", Column(listOf(listOf(90, 60, 40), listOf(30, 20)), 80), listOf(1, 1)),
        Case("then the shorter form", Column(listOf(listOf(90, 60, 40), listOf(30, 20)), 60), listOf(2, 1)),
        Case("nothing is left to give", Column(listOf(listOf(90, 60, 40), listOf(30, 20)), 10), listOf(2, 1)),
    ) { column ->
        HudSpace.choose(column.heights.map { it.size - 1 }) { steps ->
            steps.withIndex().sumOf { (i, step) -> column.heights[i][step] } <= column.room
        }
    }

    @TestFactory
    fun `small text is three quarters in whole pixels, also of the size that you chose`() = table(
        Case("GUI scale 4", 1f to 4, 3),
        Case("GUI scale 3", 1f to 3, 2),
        Case("large at GUI scale 3", 4 / 3f to 3, 3),
        Case("GUI scale 1", 1f to 1, 1),
    ) { (scale, guiScale) -> Math.round(HudSpace.small(scale, guiScale) * guiScale) }

    private val board = listOf(
        listOf(CardRow("Marsh", "10/12"), CardRow("South Reaches")),
        listOf(CardRow("Contest 9m40s"), CardRow("Uncommon with 299")),
        listOf(CardRow("Beacon", "1 Stack"), CardRow("Fig Fortune"), CardRow("Cooldown", "AVAILABLE")),
        listOf(CardRow("Traps"), CardRow("Trap", "Empty")),
    ).flatMap { listOf(CardRow.SPACE) + it }.drop(1)

    /** The first word of each line, with `_` for the room between two sections. */
    private fun words(form: Int, way: ShrinkStep) = Sections
        .short(board, form, way.word)
        .joinToString(" ") { if (it === CardRow.SPACE) "_" else it.left.substringBefore(' ') }

    @TestFactory
    fun `a list folds from its end, what runs out last, and never where you are`() = table(
        Case("whole", 0 to ShrinkStep.FOLDED, "Marsh South _ Contest Uncommon _ Beacon Fig Cooldown _ Traps Trap"),
        Case("one", 1 to ShrinkStep.FOLDED, "Marsh South _ Contest Uncommon _ Beacon Fig Cooldown _ Traps"),
        Case("two", 2 to ShrinkStep.FOLDED, "Marsh South _ Contest Uncommon _ Beacon _ Traps"),
        Case("what goes on", 3 to ShrinkStep.FOLDED, "Marsh South _ Contest _ Beacon _ Traps"),
        Case("no room between", 4 to ShrinkStep.FOLDED, "Marsh South Contest Beacon Traps"),
        Case("shorter", 1 to ShrinkStep.SHORTER, "Marsh South Contest Uncommon Beacon Fig Cooldown Traps Trap"),
    ) { (form, way) -> words(form, way) }

    @TestFactory
    fun `what the tab list says again is left out, by whole words`() = table(
        Case("the same", listOf("§3Whispers" to "§b101.4k", "Forest Whispers" to "101.2k"), listOf("§3Whispers")),
        Case("the end of a word", listOf("Gold" to "3", "Marigold" to "5"), listOf("Gold", "Marigold")),
        Case("without a name", listOf("§a" to "3", "Marigold" to "5"), listOf("§a", "Marigold")),
        Case("no number", listOf("Mode" to "Fast", "Drill Mode" to "Slow"), listOf("Mode", "Drill Mode")),
    ) { rows -> Sections.once(rows.map { (left, right) -> listOf(CardRow(left, right)) }).map { it[0].left } }

    @TestFactory
    fun `a value gets shorter and stays true`() = table(
        Case("a word behind it", "§a1,234 left", "§a1.2k"),
        Case("another number behind the word", "3 of 5", "3 of 5"),
        Case("only what is behind the last number", "3 of 5 §7rooms", "3 of 5"),
        Case("a share in brackets", "§e33,915§6/§e179.7k XP §6(18.9%)", "§e33.9k§6/§e179.7k"),
        Case("a colour is no number", "12 §7days §7left", "12"),
        Case("words alone", "AVAILABLE", "AVAILABLE"),
    ) { value -> CardRows.briefer(value).last() }

    @TestFactory
    fun `a line of a longer section counts too, and that section stays`() = table(
        Case("first", listOf(listOf("Whispers" to "101.4k", "Bits" to "9"), listOf("Forest Whispers" to "101.2k")), 1),
        Case(
            "Jerry's Workshop",
            listOf(listOf("Breeze" to "in 39m", "North Stars" to "§d638"), listOf("North Stars" to "§d638")),
            1,
        ),
        Case("a share", listOf(listOf("Raffle" to "0%", "Veins Mithril" to "4%"), listOf("Mithril" to "86")), 2),
        Case("behind", listOf(listOf("Forest Whispers" to "9"), listOf("Whispers" to "9", "Bits" to "9")), 2),
    ) { groups -> Sections.once(groups.map { group -> group.map { (left, right) -> CardRow(left, right) } }).size }

    private fun traps(vararg states: String) =
        listOf(CardRow("§eShard Traps")) + states.mapIndexed { i, state -> CardRow("§fTrap ${i + 1}", state) }

    @TestFactory
    fun `lines that differ only in their number are one with a count`() = table(
        Case("all done", traps("§aCaptured", "§aCaptured", "§aCaptured"), listOf("§eShard Traps §a3/3")),
        Case("one open", traps("§aCaptured", "§7Empty"), listOf("§eShard Traps §f1/2", "§fTrap §7Empty")),
        Case("two open", traps("§7Empty", "§7Empty"), listOf("§eShard Traps §f0/2", "§f2x §fTrap §7Empty")),
        Case(
            "a head that says something itself",
            listOf(CardRow("§eForges", "§f(1/7)"), CardRow("§fSlot 1", "§aReady"), CardRow("§fSlot 2", "§aReady")),
            listOf("§eForges §f(1/7)", "§fSlot 1 §aReady", "§fSlot 2 §aReady"),
        ),
    ) { rows -> CardRow.merge(rows).map { "${it.left} ${it.right}" } }
}
