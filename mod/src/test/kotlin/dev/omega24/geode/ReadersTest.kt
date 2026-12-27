package dev.omega24.geode

import dev.omega24.geode.game.ActionBar
import dev.omega24.geode.game.ActionBar.Amount
import dev.omega24.geode.game.ActionBar.Skill
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.SidebarLine
import dev.omega24.geode.game.SidebarLine.Kind
import dev.omega24.geode.hud.Theme
import kotlin.test.Test
import kotlin.test.assertEquals

class ReadersTest {
    @Test
    fun `reads the action bar`() {
        assertEquals(
            ActionBar(Amount(1992, 2400), 318, Amount(844, 1170)),
            ActionBar.read("§c1,992/2,400❤     §a318§a❈ Defense     §b844/1,170✎ Mana"),
        )
        // Absorption goes over the maximum, and the wand adds what it will heal.
        assertEquals(1f, ActionBar.read("§62,900/2,400❤+§c120▅").health?.share)
        assertEquals(Skill("274.4", "Mining", 62.1f), ActionBar.read("§3+274.4 Mining (62.1%)").skill)
        assertEquals(50f, ActionBar.read("§3+10 Farming (1,000,000/2M)").skill?.percent)
        assertEquals(
            listOf("§b-50 Mana (§6Instant Transmission§b)"),
            ActionBar.read("§c1/1❤     §b-50 Mana (§6Instant Transmission§b)").rest,
        )
    }

    @Test
    fun `sorts the sidebar lines`() {
        val lines =
            listOf(
                "§e§lSKYBLOCK" to Kind.TITLE,
                "§712/26/26 §8m123AB" to Kind.LOBBY,
                " " to Kind.BLANK,
                " §fLate Winter 16th" to Kind.DATE,
                " §710:50pm §b☽" to Kind.TIME,
                " §5ф §dWyld Woods" to Kind.AREA,
                "§fPiggy: §61,234,567.8 §e(+5)" to Kind.PURSE,
                "Bits: §b26,923" to Kind.BITS,
                "Heat: §c♨ 12" to Kind.PAIR,
                "§fObjective" to Kind.OBJECTIVE,
                "§eMine some coal" to Kind.OBJECTIVE,
                "" to Kind.BLANK,
                "Something else" to Kind.UNKNOWN,
                "§ewww.hypixel.net" to Kind.ADDRESS,
            )
        val read = SidebarLine.read(lines.map { it.first })
        assertEquals(lines.map { it.second }, read.map { it.kind })
        assertEquals("1,234,567.8", read[6].value)
        assertEquals("10:50pm", read[4].value)
    }

    @Test
    fun `reads the rarity from the lore`() {
        assertEquals(Rarity.MYTHIC, Rarity.read("a MYTHIC DRILL a"))
        assertEquals(Rarity.UNCOMMON, Rarity.read("UNCOMMON"))
        assertEquals(Rarity.SPECIAL, Rarity.read("VERY SPECIAL HATCESSORY"))
        assertEquals(null, Rarity.read("Grants RARE drops"))
    }

    @Test
    fun `theme colours have alpha at the end`() {
        assertEquals(0x70121216, Theme.parse("#12121670"))
        assertEquals("#12121670", Theme.write(0x70121216))
        assertEquals(0xFFFFB84D.toInt(), Theme.parse("#FFB84D"))
        assertEquals(null, Theme.parse("orange"))
    }
}
