package dev.omega24.geode

import dev.omega24.geode.core.grouped
import dev.omega24.geode.core.readCount
import dev.omega24.geode.core.readNumber
import dev.omega24.geode.game.short
import dev.omega24.geode.hud.CardRows
import org.junit.jupiter.api.TestFactory
import java.util.Locale

class NumbersTest {
    @TestFactory
    fun `numbers of Hypixel are read`() = table(
        "1,234,567.8" gives 1_234_567.8,
        "25k" gives 25_000.0,
        "1.2M" gives 1_200_000.0,
        "3B" gives 3e9,
        "-5" gives -5.0,
        "k" gives null,
        "" gives null,
        "Maxed" gives null,
        rule = ::readNumber,
    )

    @TestFactory
    fun `a count is a whole number`() = table(
        "1,234" gives 1_234L,
        "+64" gives 64L,
        "1.5" gives null,
        "20k" gives null,
        rule = ::readCount,
    )

    /** Hypixel writes `1,234`, and a point there would say another number. */
    @TestFactory
    fun `numbers look the same on a German PC`() = table(
        Case("in full", { grouped(1_234_567) }, "1,234,567"),
        Case("without a comma", { grouped(123) }, "123"),
        Case("one more digit", { grouped(1_234) }, "1,234"),
        Case("below zero", { grouped(-123_456) }, "-123,456"),
        Case("few below zero", { grouped(-123) }, "-123"),
        Case("a part is left out", { grouped(1_999.9) }, "1,999"),
        Case("short, below ten thousand", { short(1_234.0) }, "1,234"),
        Case("short", { short(38_500.0) }, "38.5k"),
        Case("in a card without room", { CardRows.brief("1,234 of 5,678") }, "1.2k of 5.7k"),
    ) { write ->
        val before = Locale.getDefault()
        Locale.setDefault(Locale.GERMANY)
        try {
            write()
        } finally {
            Locale.setDefault(before)
        }
    }
}
