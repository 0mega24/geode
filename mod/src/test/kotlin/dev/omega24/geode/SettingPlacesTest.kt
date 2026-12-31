package dev.omega24.geode

import dev.omega24.geode.core.SettingPlaces
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingPlacesTest {
    @TestFactory
    fun `a line of the order is read`() = table(
        "bars.style" gives listOf("bars.style, HUD, Bars, , false"),
        "a.b=New name | a.c" gives listOf("a.b, HUD, Bars, New name, false", "a.c, HUD, Bars, , false"),
        "a.b + a.c=C | a.d" gives
            listOf("a.b, HUD, Bars, , false", "a.c, HUD, Bars, C, true", "a.d, HUD, Bars, , true"),
        "a.b=Edit as + | a.c" gives listOf("a.b, HUD, Bars, Edit as +, false", "a.c, HUD, Bars, , false"),
        "a.b=Lines (0 = all)" gives listOf("a.b, HUD, Bars, Lines (0 = all), false"),
        "bars | bars.style" gives listOf("bars, HUD, Bars, , false", "bars.style, HUD, Bars, , false"),
        "> Commissions | Powder" gives emptyList(),
        "@keys" gives emptyList(),
        "" gives emptyList(),
    ) { line ->
        SettingPlaces
            .read(listOf("# HUD | clock | Your screen", "## Bars", line))
            .flatMap { it.groups }
            .flatMap { it.places }
            .map {
                listOf(it.key, it.topic, it.group, it.name, it.isMore).joinToString()
            }
    }

    @Test
    fun `no setting has two places, and each one has words of a player`() {
        val keys = SettingPlaces.all.map { it.key }
        assertEquals(emptySet(), keys.groupBy { it }.filter { it.value.size > 1 }.keys)
        assertEquals(keys.toSet(), SettingPlaces.words.filterValues(String::isNotEmpty).keys)
    }

    @Test
    fun `a module is called as the group that it leads`() {
        assertEquals("Bottom bar", SettingPlaces.groupOf("strip"))
        assertEquals("HUD: Bottom bar", SettingPlaces.nameOf("strip"), "where it stands alone")
        assertEquals(null, SettingPlaces.nameOf("itemlook"), "it stands in the group of another")
    }

    @Test
    fun `each link names a group`() {
        val lines = checkNotNull(javaClass.getResource("/geode-settings/places.txt")).readText().lines()
        val groups = lines.filter { it.startsWith("## ") }.map { it.removePrefix("## ") }.toSet()
        val links = lines.filter { it.startsWith("> ") }.flatMap { it.removePrefix("> ").split(" | ") }.toSet()
        assertEquals(emptySet(), links - groups)
    }

    @Test
    fun `no group shows more than 12 rows before More`() {
        val shown = SettingPlaces.all
            .filterNot { it.isMore }
            .groupingBy { "${it.topic}: ${it.group}" }
            .eachCount()
        assertEquals(emptyMap(), shown.filter { it.value > 12 })
    }
}
