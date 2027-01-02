package dev.omega24.geode.game

/** An island: how the tab list calls it, how Hypixel calls it inside, and how Odin does (Island of Odin, BSD-3). */
enum class Island(val title: String, val id: String, val odin: String?) {
    PRIVATE("Private Island", "dynamic", "PrivateIsland"),
    GARDEN("Garden", "garden", "Garden"),
    HUB("Hub", "hub", "Hub"),
    FARMING("The Farming Islands", "farming_1", "FarmingIsland"),
    PARK("The Park", "foraging_1", "ThePark"),
    GALATEA("Moonglade Marsh", "foraging_2", "MoongladeMarsh"),
    TORRHUS("Torrhus Canyon", "foraging_3", "TorrhusCanyon"),
    SPIDER("Spider's Den", "combat_1", "SpiderDen"),
    END("The End", "combat_3", "TheEnd"),
    CRIMSON("Crimson Isle", "crimson_isle", "CrimsonIsle"),
    GOLD("Golemforge", "mining_1", "GoldMine"),
    CAVERNS("Deep Caverns", "mining_2", "DeepCaverns"),
    DWARVEN("Dwarven Mines", "mining_3", "DwarvenMines"),
    HOLLOWS("Crystal Hollows", "crystal_hollows", "CrystalHollows"),
    MINESHAFT("Mineshaft", "mineshaft", "Mineshaft"),
    BAYOU("Backwater Bayou", "fishing_1", "BackwaterBayou"),
    ATOLL("Lotus Atoll", "lotus_atoll", "LotusAtoll"),
    SAFARI("Critter Safari", "safari", "Safari"),
    DUNGEON_HUB("Dungeon Hub", "dungeon_hub", "DungeonHub"),
    WINTER("Jerry's Workshop", "winter", "JerryWorkshop"),
    RIFT("The Rift", "rift", "Rift"),
    DUNGEON("Catacombs", "dungeon", "Dungeon"),
    KUUDRA("Kuudra", "kuudra", "Kuudra"),
    AUCTION("Dark Auction", "dark_auction", "DarkAuction"),
    ;

    companion object {
        fun of(title: String) = entries.firstOrNull { it.title == title }

        fun ofId(id: String) = entries.firstOrNull { it.id == id }

        /** By any of its names, such as `The Farming Islands`, `farming_1`, `the_farming_islands` or `FarmingIsland`. */
        fun find(name: String): Island? {
            val short = short(name)
            return entries.firstOrNull { short in listOfNotNull(it.title, it.id, it.odin).map(::short) }
                ?: OTHERS[short]
        }

        private fun short(name: String) = name.lowercase().filter(Char::isLetterOrDigit)

        /** What only Skysoft and older texts say. */
        private val OTHERS = mapOf(
            "galatea" to GALATEA,
            "glacitemineshafts" to MINESHAFT,
            "privateislands" to PRIVATE,
        )
    }
}
