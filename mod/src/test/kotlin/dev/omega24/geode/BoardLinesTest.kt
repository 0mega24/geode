package dev.omega24.geode

import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.hud.BoardLines
import dev.omega24.geode.hud.BoardLines.PowderShown
import dev.omega24.geode.module.board.SpentPowder
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class BoardLinesTest {
    @AfterTest
    fun usual() = BoardLines.reset()

    @Test
    fun `the lines keep your order, each once and only those that exist`() =
        assertEquals(
            listOf(BoardLines.PURSE, "Skills", BoardLines.ISLAND),
            BoardLines.read(listOf("Purse", "skills", "nonsense", "purse", "island")),
        )

    /** The two lines of the item `Reset Heart of the Mountain`, as recorded. */
    @Test
    fun `the powder in the tree counts for the total`(
        @TempDir folder: Path,
    ) {
        val spent = SpentPowder(ProfileFile("powder_spent.json", { folder }) { "Coconut" })
        BoardLines.spent = spent::of
        assertEquals("99,918", BoardLines.amount("Mithril", "99,918"))
        BoardLines.powder = PowderShown.BOTH
        assertEquals("99,918 / ?", BoardLines.amount("Mithril", "99,918"))
        spent.read(
            listOf("  - 25 Token of the Mountain", "  - 1,000,000 Mithril Powder", "  - 1,000,000 Gemstone Powder"),
        )
        assertEquals("99,918 / 1,099,918", BoardLines.amount("Mithril", "99,918"))
        assertEquals("37,670 / 37,670", BoardLines.amount("Glacite", "37,670"))
        BoardLines.powder = PowderShown.TOTAL
        assertEquals("1,099,918", BoardLines.amount("Mithril", "99,918"))
        spent.read(emptyList())
        assertEquals("99,918", BoardLines.amount("Mithril", "99,918"))
    }
}
