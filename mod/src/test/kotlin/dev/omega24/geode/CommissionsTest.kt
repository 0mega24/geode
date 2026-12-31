package dev.omega24.geode

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.NamedSpot
import dev.omega24.geode.game.Commissions
import dev.omega24.geode.game.Happening
import dev.omega24.geode.game.Routes
import dev.omega24.geode.game.TabList
import dev.omega24.geode.module.chat.Phone
import dev.omega24.geode.module.paths.Places
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import dev.omega24.geode.module.highlights.Tasks as Wanted
import dev.omega24.geode.module.menu.Tasks as Help

/** What of the world belongs to a commission. The names are recorded, or from getComMax of SkyblockTweaks (LGPL-3.0). */
class CommissionsTest {
    private fun tab(vararg lines: String) =
        TabList.read(listOf("§b§lInfo", "Area: §bDwarven Mines", "", "§9§lCommissions:") + lines.map { " §f$it" })

    private val raid = Happening("§cGoblin Raid", "2:43", "Rampart's Quarry")
    private val raffle = Happening("§6Raffle", "2:43", "Divan's Gateway")

    /** The commission, the map and the event. */
    @TestFactory
    fun `signs stand where a commission is done`() = table(
        Triple("Royal Mines Titanium", MINES, null) gives "Royal Mines",
        Triple("Rampart's Quarry Mithril", MINES, null) gives "Rampart's Quarry",
        Triple("Mithril Miner", MINES, null) gives "Mithril",
        Triple("Goblin Slayer", MINES, null) gives "Goblin",
        Triple("Glacite Walker Slayer", MINES, null) gives "Glacite Walker",
        Triple("Treasure Hoarder Puncher", MINES, null) gives "Treasure Hoarder",
        // They come anywhere, and not where the usual goblins are.
        Triple("Golden Goblin Slayer", MINES, null) gives "",
        Triple("Elusive Goblin Slayer", MINES, null) gives "",
        Triple("2x Mithril Powder Collector", MINES, null) gives "",
        // An event is only where it is on.
        Triple("Lucky Raffle", MINES, null) gives "",
        Triple("Lucky Raffle", MINES, raffle) gives "Divan's Gateway",
        Triple("Goblin Raid Slayer", MINES, null) gives "",
        Triple("Goblin Raid Slayer", MINES, raid) gives "Rampart's Quarry",
        Triple("Royal Mines Mithril", MINES, raffle) gives "Royal Mines",
        Triple("Umber Collector", "glacite_tunnels", null) gives "§6Umber",
        Triple("Onyx Gemstone Collector", "glacite_tunnels", null) gives "§8Onyx Gemstone",
        Triple("Glacite Collector", "glacite_tunnels", null) gives "",
    ) { (task, map, event) ->
        Places
            .of(task, Routes.read(map).spots, event)
            .map { it.name }
            .distinct()
            .joinToString()
    }

    /** Whether it was so, the area that you are in, and how many blocks you are from it. */
    @TestFactory
    fun `no sign where you stand`() = table(
        Triple(false, "Royal Mines", 90.0) gives true,
        Triple(false, "Upper Mines", 90.0) gives false,
        Triple(false, "Upper Mines", 19.0) gives true,
        Triple(false, "Upper Mines", 22.0) gives false,
        Triple(true, "Upper Mines", 22.0) gives true,
        Triple(true, "Upper Mines", 25.0) gives false,
    ) { (was, area, away) ->
        Places.isClose(was, NamedSpot("Royal Mines", setOf("area"), BlockPos.ZERO), area, Vec3(.5 + away, .5, .5))
    }

    /** All mobs with a level that were recorded in the mines, as they are written over their heads. */
    @TestFactory
    fun `a commission lights only what counts`() = table(
        "Glacite Walker Slayer" gives "Glacite Walker",
        "Goblin Slayer" gives "Fireslinger, Goblin, Knifethrower",
        "Golden Goblin Slayer" gives "Golden Goblin",
        "Elusive Goblin Slayer" gives "Golden Goblin, Diamond Goblin",
        "Star Sentry Puncher" gives "Star Sentry",
        "Treasure Hoarder Puncher" gives "Treasure Hoarder",
        "Team Treasurite Member Slayer" gives "Executive Viper, Grunt",
        "Boss Corleone Slayer" gives "Boss Corleone",
        "Yog Slayer" gives "Yog",
        "Automaton Slayer" gives "Automaton",
        "Sludge Slayer" gives "Sludge",
        "Thyst Slayer" gives "Thyst",
        "Goblin Raid Slayer" gives "",
        "Mithril Miner" gives "",
        "Goblin Raid" gives "",
    ) { task ->
        val around by HypixelValues.pattern("mobs.around_name")
        MOBS.map { around.replace(it, "").trim() }.filter { Wanted.isFor(task, it) }.joinToString()
    }

    /** The chat comes first, then up to three seconds nothing, then the tab list. */
    @Test
    fun `a commission is over when the chat says so`() {
        val before = tab("Mithril Miner: §c86.9%", "Thyst Slayer: §c0%")

        fun open(tab: TabList) = Commissions.open(tab).map { it.name }
        assertEquals(listOf("Mithril Miner", "Thyst Slayer"), open(before))
        Commissions.heard("MITHRIL MINER Commission Complete! Visit the King to claim your rewards!", before)
        assertEquals(listOf("Thyst Slayer"), open(before))
        Commissions.read(before)
        assertEquals(listOf("Thyst Slayer"), open(before), "the tab list is late")
        val done = tab("Mithril Miner: §aDONE", "Thyst Slayer: §c0%")
        Commissions.read(done)
        assertEquals(listOf("Thyst Slayer"), open(done))
        val again = tab("Mithril Miner: §c0%", "Thyst Slayer: §c0%")
        Commissions.read(again)
        assertEquals(listOf("Mithril Miner", "Thyst Slayer"), open(again), "the same one again")
    }

    @TestFactory
    fun `the number of a commission is the one that Hypixel gave it`() = table(
        "Commission #1" gives 1,
        "Commission #3 NEW" gives 3,
        "Commission Milestones" gives null,
        "Close" gives null,
        rule = Help::number,
    )

    @Test
    fun `every commission has a tip`() = assertEquals(emptyList(), ALL.filter { Help.tip(it) == null })

    /** Who is in the list, how many contacts it says you have, and what the setting says. */
    @TestFactory
    fun `a click on claim calls only who can be called`() = table(
        Triple(listOf("Jax", "Queen Mismyla"), 3, "call") gives "/call mismyla",
        Triple(listOf("Jax", "Maddox"), 2, "call") gives "/geode emissary",
        // The rest of the list is not there yet.
        Triple(listOf("Jax"), 2, "call") gives "/call mismyla",
        Triple(emptyList<String>(), null, "call") gives "/call mismyla",
        Triple(listOf("Queen Mismyla"), 1, "path") gives "/geode emissary",
        Triple(listOf("Queen Mismyla"), 1, "nothing") gives null,
    ) { (people, all, how) -> Phone.claim(how, Phone.has(people, all)) }

    private companion object {
        const val MINES = "dwarven_mines"
        val MOBS = listOf(
            "[Lv24] \ue07a\ue07b Glacite Walker 888/888❤",
            "[Lv23] \ue07b\ue083 Fireslinger 800/800❤",
            "[Lv23] \ue07b\ue083 Goblin 800/800❤",
            "[Lv23] \ue07b\ue083 Knifethrower 800/800❤",
            "[Lv99] \ue080\ue088\ue077 Golden Goblin 3/3❤",
            "[Lv109] \ue080\ue088\ue077 Diamond Goblin 5/5❤",
            "[Lv135] \ue073\ue075\ue080 Star Sentry 10/10❤",
            "[Lv61] \ue07b\ue083 Treasure Hoarder 15,000/15,000❤",
            "[Lv62] \ue07b Executive Viper 18,000/18,000❤",
            "[Lv54] \ue07b Grunt 15,000/15,000❤",
            // This one is not recorded; its name is from the item data.
            "[Lv200] \ue07b\ue083 Boss Corleone 1M/1M❤",
            "[Lv93] \ue076\ue07c\ue083 Yog 35,000/35,000❤",
            "[Lv67] \ue083\ue075\ue073 Automaton 15,000/15,000❤",
            "[Lv47] \ue076\ue083 Sludge 5,000/5,000❤",
            "[Lv39] \ue074\ue083 Thyst 5,000/5,000❤",
            "[Lv48] \ue071 Belle 6,500/6,500❤",
            "[Lv29] \ue072\ue074 Small Mithril Grubber 6,000/6,000❤",
        )
        val AREAS = listOf("Lava Springs", "Royal Mines", "Cliffside Veins", "Rampart's Quarry", "Upper Mines")
        val GEMS = listOf("Jade", "Amber", "Topaz", "Sapphire", "Amethyst")
        val ALL = AREAS.flatMap { listOf("$it Mithril", "$it Titanium") } +
            GEMS.flatMap { listOf("$it Crystal Hunter", "$it Gemstone Collector") } +
            listOf("Ruby", "Citrine", "Peridot", "Onyx", "Aquamarine").map { "$it Gemstone Collector" } +
            listOf(
                "Mithril Miner",
                "Titanium Miner",
                "Treasure Hoarder Puncher",
                "Star Sentry Puncher",
                "Maniac Slayer",
                "Goblin Slayer",
                "Glacite Walker Slayer",
                "Mines Slayer",
                "Goblin Raid Slayer",
                "Lucky Raffle",
                "Golden Goblin Slayer",
                "Elusive Goblin Slayer",
                "Boss Corleone Slayer",
                "Mineshaft Explorer",
                "Scrap Collector",
                "Goblin Raid",
                "Raffle",
                "First Event",
                "2x Mithril Powder Collector",
                "Hard Stone Miner",
                "Chest Looter",
                "Corpse Looter",
                "Team Treasurite Member Slayer",
                "Yog Slayer",
                "Automaton Slayer",
                "Sludge Slayer",
                "Thyst Slayer",
                "Glacite Collector",
                "Umber Collector",
                "Tungsten Collector",
            )
    }
}
