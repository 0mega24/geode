package dev.omega24.geode.module.wheel

import net.minecraft.world.item.Item
import net.minecraft.world.item.Items

/** The places that `/warp` knows. The names behind it are those of SkyHanni-REPO (MIT) and of the Fast Travel menu. */
enum class Warps(
    val word: String,
    val title: String,
    val group: String,
    /** Asked for when it is drawn: tests have no items. */
    val icon: () -> Item = { Items.PAPER },
) {
    HOME("home", "Private Island", YOURS, { Items.GRASS_BLOCK }),
    GARDEN("garden", "The Garden", YOURS, { Items.SUNFLOWER }),
    HUB("hub", "Hub", YOURS, { Items.NETHER_STAR }),
    MUSEUM("museum", "Museum", YOURS, { Items.PAINTING }),
    JERRY("jerry", "Jerry's Workshop", YOURS, { Items.SNOW_BLOCK }),
    RIFT("rift", "The Rift", YOURS, { Items.MYCELIUM }),
    MINES("dwarves", "Dwarven Mines", MINING, { Items.PRISMARINE }),
    FORGE("forge", "The Forge", MINING, { Items.LAVA_BUCKET }),
    BASE("base", "Base Camp", MINING, { Items.PACKED_ICE }),
    CRYSTALS("crystals", "Crystal Hollows", MINING, { Items.AMETHYST_CLUSTER }),
    NUCLEUS("nucleus", "Nucleus", MINING, { Items.BEACON }),
    DEEP("deep", "Deep Caverns", MINING, { Items.DIAMOND_ORE }),
    SPIDER("spider", "Spider's Den", COMBAT, { Items.COBWEB }),
    END("end", "The End", COMBAT, { Items.END_STONE }),
    VOID("void", "Void Sepulture", COMBAT, { Items.OBSIDIAN }),
    NETHER("nether", "Crimson Isle", COMBAT, { Items.NETHERRACK }),
    SKULL("skull", "Forgotten Skull", COMBAT, { Items.WITHER_SKELETON_SKULL }),
    DUNGEONS("dungeon_hub", "Dungeon Hub", COMBAT, { Items.MOSSY_COBBLESTONE }),
    BARN("barn", "The Barn", GATHERING, { Items.WHEAT }),
    DESERT("desert", "Mushroom Desert", GATHERING, { Items.RED_MUSHROOM }),
    PARK("park", "The Park", GATHERING, { Items.JUNGLE_SAPLING }),
    MOONGLADE("moonglade", "Moonglade", GATHERING, { Items.SEA_LANTERN }),
    TORRHUS("torrhus", "Torrhus Canyon", GATHERING, { Items.TERRACOTTA }),
    BAYOU("bayou", "Bayou", GATHERING, { Items.FISHING_ROD }),

    // Found when you type them; the list has no room for all.
    CASTLE("castle", "Castle", ""),
    CRYPTS("crypts", "Crypts", ""),
    AUCTIONS("da", "Dark Auction", ""),
    WIZARD("wizard", "Wizard Tower", ""),
    TAYLOR("taylor", "Taylor's Shop", ""),
    STONKS("stonks", "Stonks Auction", ""),
    TOP("top", "Top of the Spider's Nest", ""),
    ARACHNE("arachne", "Arachne's Sanctuary", ""),
    DRAGONS("drag", "Dragon's Nest", ""),
    GLACITE("tunnels", "Glacite Tunnels", ""),
    JUNGLE("jungle", "Jungle Island", ""),
    HOWL("howl", "Howling Cave", ""),
    TRAPPER("trapper", "Trapper's Den", ""),
    KUUDRA("kuudra", "Kuudra", ""),
    TOMB("smoldering", "Smoldering Tomb", ""),
    MURKWATER("murkwater", "Murkwater Loch", ""),
    ;

    companion object {
        val GROUPS = listOf(YOURS, MINING, COMBAT, GATHERING)

        /** The wheel before you have used any. */
        val FIRST = setOf(HOME, HUB, GARDEN, MINES, FORGE, CRYSTALS, DUNGEONS)

        /** Other words that the menu uses for the same place. */
        private val SAME = mapOf("golem" to "forge", "basecamp" to "base")

        fun isMenu(title: String) = title == "Fast Travel" || title.endsWith(" Warps")

        /** From an item of the menu: the warp, and what you need for it or nothing. */
        fun read(lore: List<String>): Pair<String, String>? {
            val word = lore.firstOrNull()?.takeIf { it.startsWith("/warp ") }?.removePrefix("/warp ") ?: return null
            if (lore.none { it == "Warp not unlocked!" }) return (SAME[word] ?: word) to ""
            // What unlocks it stands in the last part above that line.
            val why = lore.takeWhile { it != "Warp not unlocked!" }.dropLastWhile { it.isBlank() }
            return (SAME[word] ?: word) to why.takeLastWhile { it.isNotBlank() }.joinToString(" ")
        }

        /** Those that fit what you typed, the best first. */
        fun find(typed: String): List<Warps> {
            val text = typed.trim().lowercase().removePrefix("/warp ")
            if (text.isEmpty()) return emptyList()
            return entries.filter { text in it.word || text in it.title.lowercase() }.sortedBy { warp ->
                val words = warp.title.lowercase().split(' ')
                when {
                    warp.word == text -> 0
                    warp.word.startsWith(text) -> 1
                    words.any { it.startsWith(text) } -> 2
                    else -> 3
                }
            }
        }
    }
}

private const val YOURS = "Yours"
private const val MINING = "Mining"
private const val COMBAT = "Combat"
private const val GATHERING = "Gathering"
