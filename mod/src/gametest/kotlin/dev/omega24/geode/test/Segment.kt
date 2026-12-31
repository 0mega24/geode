package dev.omega24.geode.test

import java.nio.file.Path

/**
 * Seconds [from] to [to] of the recording [of]. [menus] and [said] are the truth, counted from the packets: how many
 * menus open, and how many messages have these words. [sums] is how often Geode has to say that each kind came,
 * and the words of [stays] are in the chat as often as they were said. [fault] is the bead of a repair that is still missing.
 */
class Segment(
    val name: String,
    val of: String,
    val from: Int,
    val to: Int,
    val menus: Int,
    val said: Map<String, Int> = emptyMap(),
    val sums: Map<String, Int> = emptyMap(),
    val stays: Set<String> = emptySet(),
    val fault: String? = null,
) {
    val file: Path get() = FOLDER.resolve("$name.mcpr")

    companion object {
        private val RAW = Path.of(System.getProperty("user.home"), ".cache/geode/raw")

        /** They hold names of others, so they stay in this folder of this PC. */
        val FOLDER: Path = RAW.resolve("segments")

        /** The largest of that name: ReplayMod also leaves one that is cut at the start. */
        fun recording(name: String): Path = checkNotNull(
            RAW
                .toFile()
                .walk()
                .filter { it.name == "$name.mcpr" }
                .maxByOrNull { it.length() },
        ) { "$name is not in $RAW" }.toPath()

        private const val NIGHT = "2026_12_30_01_37_19"
        private const val MORNING = "2026_12_30_10_28_06"
        private const val NOON = "2026_12_30_11_24_49"
        private const val CHEST = "CHEST LOCKPICKED"
        private const val PRISTINE = "PRISTINE!"
        private const val COMPACT = "COMPACT!"
        private const val DROP = "RARE DROP!"
        private const val DONE = "Commission Complete"
        private const val PICKOBULUS = "You used your Pickobulus"
        private const val GIFT = "TREE GIFT"
        private const val BONUS = "BONUS GIFT"
        private const val QUEST = "SLAYER QUEST STARTED!"
        private const val SLAIN = "SLAYER BOSS SLAIN!"

        val ALL = listOf(
            Segment(
                "level-up",
                NIGHT,
                140,
                160,
                5,
                mapOf("SKILL LEVEL UP" to 1, "BESTIARY MILESTONE" to 1, CHEST to 0, "REWARDS" to 2),
                stays = setOf("REWARDS"),
            ),
            Segment(
                "chests",
                NIGHT,
                247,
                436,
                6,
                mapOf(CHEST to 22, PRISTINE to 24, COMPACT to 16, "already been looted" to 10, DROP to 1),
                sums = mapOf("Chest" to 22, "Pristine" to 24, "Compact" to 16),
            ),
            Segment(
                "chests-short",
                NIGHT,
                262,
                300,
                2,
                mapOf(CHEST to 4, PRISTINE to 7, COMPACT to 3),
                sums = mapOf("Chest" to 4, "Pristine" to 7, "Compact" to 3),
            ),
            Segment("gift-creature", NIGHT, 436, 480, 2, mapOf(GIFT to 1, BONUS to 1), mapOf("Tree gift" to 1)),
            Segment("end-fight", NIGHT, 493, 553, 4),
            Segment("shops", NIGHT, 667, 749, 53),
            Segment("home-menus", NIGHT, 749, 905, 81),
            Segment("boss-jerry", NIGHT, 909, 1040, 10, fault = "geode-play.6"),
            Segment("minions", MORNING, 6, 30, 4),
            Segment("forge", MORNING, 67, 82, 9),
            Segment("anvil", MORNING, 82, 104, 1),
            Segment("ice", MORNING, 114, 174, 0, mapOf("FROZEN TREASURE!" to 21), mapOf("Frozen treasure" to 21)),
            Segment("wardrobe", MORNING, 440, 500, 11),
            Segment("sacks", MORNING, 880, 900, 2),
            Segment("walkers", MORNING, 930, 1006, 0, mapOf(DROP to 2, DONE to 1, "2X POWDER ENDED!" to 1)),
            Segment("titanium", MORNING, 1015, 1060, 2, mapOf(PICKOBULUS to 1, DONE to 1)),
            Segment("gourmand-start", MORNING, 1265, 1290, 28),
            Segment("goblins", MORNING, 1360, 1420, 0, mapOf(PICKOBULUS to 2, COMPACT to 4, DROP to 1)),
            Segment(
                "gourmand-end",
                MORNING,
                1715,
                1730,
                0,
                mapOf("MITHRIL GOURMAND ENDED!" to 1),
                mapOf("Mithril gourmand over" to 1),
            ),
            Segment("mithril", MORNING, 1790, 1812, 2, mapOf(PICKOBULUS to 1, DONE to 1)),
            Segment("park", MORNING, 1990, 2060, 0, mapOf(GIFT to 0)),
            Segment(
                "galatea",
                MORNING,
                2160,
                2206,
                0,
                mapOf(GIFT to 6, BONUS to 4),
                mapOf("Tree gift" to 6),
                fault = "geode-play.6",
            ),
            Segment("slayer-wolf", MORNING, 2222, 2312, 9, mapOf(QUEST to 1, SLAIN to 1)),
            Segment("slayer-zombie", MORNING, 2312, 2390, 1, mapOf(QUEST to 1, SLAIN to 1)),
            Segment("friends", NOON, 5, 15, 0, mapOf("Friends (Page" to 4)),
            Segment("stats", NOON, 18, 36, 4),
            Segment("hollows-claim", NOON, 40, 80, 4, mapOf(PICKOBULUS to 1, DONE to 1)),
        )
    }
}
