package dev.omega24.geode

import dev.omega24.geode.game.Happening
import dev.omega24.geode.game.IslandEvents
import dev.omega24.geode.game.TabList
import org.junit.jupiter.api.TestFactory

/** Boss bars and tab lists from recordings. */
class HappeningsTest {
    @TestFactory
    fun `a boss bar tells of an event`() = table(
        "§e§lEVENT §6§LRAFFLE §e§lACTIVE IN §b§lDIVAN'S GATEWAY §e§lfor §a§l02:43" gives
            Happening("§6Raffle", "2:43", "Divan's Gateway"),
        "§e§lPASSIVE EVENT §b§l§D§LBETTER TOGETHER §e§lRUNNING FOR §a§l12:45" gives
            Happening("§dBetter Together", "12:45"),
        "§e§lPASSIVE EVENT §9§LGONE WITH THE WIND §e§lRUNNING FOR §a§l09:05" gives
            Happening("§9Gone with the Wind", "9:05"),
        "§6§lRAFFLE IS ROLLING!!!" gives Happening("§6Raffle", "now"),
        "§fObjective: §eTalk to Gulliver" gives null,
        "§c§lHOLIDAYS EVENT - NEW COSMETICS, MAPS, & MORE!" gives null,
        rule = IslandEvents::bar,
    )

    @TestFactory
    fun `the tab list tells of the mining event and of the calendar`() = table(
        listOf("§9§lMining Event: §6Raffle", "§9§lEnds in: §e4m 10s") gives (Happening("§6Raffle", "4m 10s") to null),
        listOf("§9§lMining Event: §7Not announced") gives (null to null),
        listOf("§e§lEvent: §9Year of the Seal", " Ends In: §e2d") gives (null to Happening("§9Year of the Seal", "2d")),
    ) { lines -> TabList.read(listOf("Info") + lines).let { IslandEvents.mining(it) to IslandEvents.season(it) } }
}
