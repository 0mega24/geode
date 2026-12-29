package dev.omega24.geode

import dev.omega24.geode.module.tooltips.Area
import dev.omega24.geode.module.tooltips.Block
import dev.omega24.geode.module.tooltips.Places
import dev.omega24.geode.module.tooltips.Section
import dev.omega24.geode.module.tooltips.Way
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TooltipWayTest {
    private fun block(section: Section, line: String, isApart: Boolean = true) = Block(section, listOf(line), isApart)

    private val blocks = listOf(
        block(Section.NAME, "§6Sword"),
        block(Section.STATS, "§7Damage: §c+10"),
        block(Section.ENCHANTS, "§9Sharpness V"),
        block(Section.METER, "§7Kills: §610"),
        block(Section.OTHER, "§8Next at 20", isApart = false),
        block(Section.ABILITY, "§6Ability: Beam"),
        block(Section.TEXT, "§7It is old."),
        block(Section.METER, "§8Cooldown: §a5s"),
        block(Section.RARITY, "§6§lLEGENDARY SWORD"),
    )

    private fun lines(way: Way) = Places.of(blocks, way).flatMap { it.lines }.map { it.replace(Regex("§."), "") }

    private fun first(vararg areas: Area) = areas.toList() + (Area.ORDER - areas.toSet())

    @Test
    fun `each section stands in one place of the order`() {
        val sections = Area.entries.flatMap { it.sections }
        assertEquals(sections.distinct(), sections)
        assertEquals(Section.entries - Section.NAME, sections.sorted())
    }

    @Test
    fun `the usual order leaves all as Hypixel wrote it`() {
        assertEquals(blocks.map { it.lines }, Places.of(blocks, Way.ALT).map { it.lines })
    }

    @Test
    fun `another order takes along what belongs together, and the name stays on top`() {
        assertEquals(
            listOf(
                "Sword",
                "LEGENDARY SWORD",
                "Ability: Beam",
                "Cooldown: 5s",
                "Kills: 10",
                "Next at 20",
                "Damage: +10",
                "Sharpness V",
                "It is old.",
            ),
            lines(Way.ALT.copy(order = first(Area.FOOT, Area.ABILITIES, Area.COUNTERS))),
        )
    }

    @Test
    fun `never is never, and nothing else goes`() {
        // A cost and the line below a counter go with what they are about.
        for (area in Area.entries - setOf(Area.COUNTERS, Area.TEXT)) {
            val left = Places.of(blocks, Way.ALT.copy(away = setOf(area))).map { it.section }
            assertTrue(left.none { it in area.sections }, "$area")
        }
        assertEquals(
            listOf("Sword", "Damage: +10", "Sharpness V", "Kills: 10", "Next at 20", "It is old.", "LEGENDARY SWORD"),
            lines(Way.ALT.copy(away = setOf(Area.ABILITIES))),
        )
        assertEquals(
            listOf(
                "Sword",
                "Damage: +10",
                "Sharpness V",
                "Ability: Beam",
                "It is old.",
                "Cooldown: 5s",
                "LEGENDARY SWORD",
            ),
            lines(Way.ALT.copy(away = setOf(Area.COUNTERS))),
        )
    }
}
