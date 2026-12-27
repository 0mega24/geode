package dev.omega24.geode

import dev.omega24.geode.hud.Row
import dev.omega24.geode.module.damage.Splash
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LookTest {
    @Test
    fun `equal lines of a card become one`() {
        val forges =
            listOf("§5Refined Mithril" to "§b5h", "§5Refined Mithril" to "§b5h", "§6Refined Titanium" to "§b11h")
        val merged = Row.merge(forges.map { (name, time) -> Row(name, time) })
        assertEquals(listOf("§f2x §5Refined Mithril", "§6Refined Titanium"), merged.map { it.left })
    }

    @Test
    fun `damage gets short and names stay`() {
        assertEquals("§712.3M", Splash.shorten("§712,345,678"))
        assertEquals("✧1,234✧", Splash.shorten("§f✧§e1§6,§c234§f✧")!!.replace(Regex("§."), ""))
        assertNull(Splash.shorten("§aGoblin §c1,200❤"))
    }
}
