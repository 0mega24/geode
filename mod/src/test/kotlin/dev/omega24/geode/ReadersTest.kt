package dev.omega24.geode

import dev.omega24.geode.game.ActionBar
import dev.omega24.geode.game.ActionBar.Amount
import dev.omega24.geode.game.ActionBar.Skill
import dev.omega24.geode.game.Place
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.SidebarLine
import dev.omega24.geode.game.SidebarLine.Kind
import dev.omega24.geode.game.TabList
import dev.omega24.geode.game.TabList.Commission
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
            ActionBar.read("§c1/1❤     §b-50 Mana (§6Instant Transmission§b)").notes,
        )
    }

    @Test
    fun `reads what Hypixel really sends`() {
        val bar = ActionBar.read("§65,635/5,260\uE010     §a300\uE008     §b607/610\uE003     §4105/105\uE028     ")
        assertEquals(ActionBar(Amount(5635, 5260), 300, Amount(607, 610)), bar)
        val area = ActionBar.read("§65,635/5,260\uE010     §7\uE067 §bUpper Mines     §b-50 Mana (§6Maniac Miner§b)")
        assertEquals(emptyList(), area.rest)
        assertEquals(listOf("§b-50 Mana (§6Maniac Miner§b)"), area.notes)
        assertEquals(listOf("§21,250/3k Drill Fuel"), ActionBar.read("§21,250/3k Drill Fuel     §a300\uE008").notes)
        assertEquals(Kind.AREA, SidebarLine.read(listOf("SKYBLOCK ♲", " §7\uE067 §bForge Basin"))[1].kind)
        assertEquals("Forge Basin", Place.read(listOf(" \uE067 Forge Basin"), emptyList()).area)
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

    @Test
    fun `reads commissions and lobby size from the tab list`() {
        val tab =
            listOf(
                "Players (19)",
                "Area: Hub",
                " Server: m1",
                "Commissions:",
                " Ruby Collector: 64.5%",
                " Hard Stone: DONE",
                "",
                " Other: 5%",
            )
        assertEquals(
            listOf(Commission("Ruby Collector", 64.5f), Commission("Hard Stone", 100f)),
            TabList.commissions(tab),
        )
        assertEquals("19/26", TabList.players(tab, "Hub"))
        assertEquals("19/24", TabList.players(tab, "Crystal Hollows"))
        assertEquals("19/60", TabList.players(listOf("Players (19)", " Server: mega12A"), "Hub"))
    }
}
