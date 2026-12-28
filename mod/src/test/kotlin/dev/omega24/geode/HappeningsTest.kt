package dev.omega24.geode

import dev.omega24.geode.game.Happening
import dev.omega24.geode.game.Happenings
import dev.omega24.geode.game.TabList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HappeningsTest {
    @Test
    fun `events are read from recorded boss bars, and other bars are not events`() {
        assertEquals(
            Happening("§6Raffle", "2:43", "Divan's Gateway"),
            Happenings.bar("§e§lEVENT §6§LRAFFLE §e§lACTIVE IN §b§lDIVAN'S GATEWAY §e§lfor §a§l02:43"),
        )
        assertEquals(
            Happening("§dBetter Together", "12:45"),
            Happenings.bar("§e§lPASSIVE EVENT §b§l§D§LBETTER TOGETHER §e§lRUNNING FOR §a§l12:45"),
        )
        assertEquals(
            Happening("§9Gone with the Wind", "9:05"),
            Happenings.bar("§e§lPASSIVE EVENT §9§LGONE WITH THE WIND §e§lRUNNING FOR §a§l09:05"),
        )
        assertEquals(Happening("§6Raffle", "now"), Happenings.bar("§6§lRAFFLE IS ROLLING!!!"))
        for (bar in listOf("§fObjective: §eTalk to Gulliver", "§c§lHOLIDAYS EVENT - NEW COSMETICS, MAPS, & MORE!")) {
            assertNull(Happenings.bar(bar), bar)
        }
    }

    @Test
    fun `the tab list tells of the mining event and of the calendar`() {
        val tab = TabList.read(
            listOf(
                "Info",
                "§e§lArea: §bDwarven Mines",
                "§e§lEvent: §9Year of the Seal",
                " Ends In: §e2d",
                "§9§lMining Event: §6Raffle",
                "§9§lEnds in: §e4m 10s",
            ),
        )
        assertEquals(Happening("§6Raffle", "4m 10s"), Happenings.mining(tab))
        assertEquals(Happening("§9Year of the Seal", "2d"), Happenings.season(tab))
        val quiet = TabList.read(listOf("Info", "§9§lMining Event: §7Not announced"))
        assertNull(Happenings.mining(quiet))
        assertNull(Happenings.season(quiet))
    }
}
