package dev.omega24.geode

import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.module.tooltips.Enchants
import dev.omega24.geode.module.tooltips.Item
import dev.omega24.geode.module.tooltips.Options
import dev.omega24.geode.module.tooltips.Reader
import dev.omega24.geode.module.tooltips.View
import dev.omega24.geode.module.tooltips.Way
import net.minecraft.nbt.CompoundTag
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

/** The lines are those of real items, from recordings. */
class TooltipCompactTest {
    private val enchants = Enchants.load()
    private val own = mapOf("Efficiency V" to "efficiency", "Aqua Affinity I" to "aqua_affinity")
    private val lore = listOf("Sweep: +25.5", "", "Efficiency X", "Increases how quickly your tool")
    private val twice = enchants.twice(own, lore)
    private val once =
        Item(listOf("Treecapitator", "Efficiency V", "Aqua Affinity I") + lore, CompoundTag(), twice = twice).once

    @Test
    fun `an enchant that game and lore name stands once`() {
        assertEquals(setOf("Efficiency V"), twice)
        assertEquals(listOf("Treecapitator", "Aqua Affinity I") + lore, once)
    }

    @Test
    fun `one that stands only there is kept, and the stats below it are not its text`() {
        val blocks = Reader(enchants).read(once, own.keys - twice, isItem = true, isPet = false)
        assertEquals(
            listOf("Treecapitator", "Aqua Affinity I", "", "§7Sweep: +25.5", "", "Efficiency X"),
            View(Way(Options(), isWhole = false), enchants).write(blocks).flatMap { it.texts },
        )
    }

    private class Tall(val guiScale: Int, val percent: Int, val high: Int) {
        /** The window of the user at scale 6 is 240 high, less the strip. */
        val room = if (guiScale == 6) 222 else 334

        override fun toString() = "$percent % of scale $guiScale, $high high"
    }

    @TestFactory
    fun `a tooltip is as large as you want, smaller when it is tall, and never below half`() = table(
        Tall(6, 70, 200) gives 4,
        Tall(6, 70, 400) gives 3,
        Tall(6, 70, 4000) gives 3,
        Tall(6, 100, 100) gives 6,
        Tall(3, 70, 4000) gives 2,
        Tall(1, 70, 4000) gives 1,
        rule = { TallTooltip.dots(it.guiScale, it.percent, it.room, it.high) },
    )
}
