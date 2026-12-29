package dev.omega24.geode.module.tooltips

import dev.omega24.geode.hud.Icon

/**
 * A small picture for each stat, as Hypixel's font has a sign for it. That font is not there in every pack, and our
 * pictures have the size of a letter. A stat without one is written out.
 */
object Signs {
    private val SWORD = Icon("......#", ".....##", "....##.", "#..##..", ".###...", ".##....", "#..#...")
    private val FLOWER = Icon(".##.##.", "###.###", ".#+++#.", "..+++..", ".#+++#.", "###.###", ".##.##.")
    private val TARGET = Icon("..###..", ".#.#.#.", "#..#..#", "###+###", "#..#..#", ".#.#.#.", "..###..")
    private val SKULL = Icon(".#####.", "#######", "#..#..#", "#######", ".##.##.", ".#####.", ".#.#.#.")
    private val OPEN_SHIELD = Icon("#######", "#.....#", "#..+..#", "#.+++.#", ".#.+.#.", "..#.#..", "...#...")
    private val SPARK = Icon("...#...", "...#...", "..###..", "###+###", "..###..", "...#...", "...#...")
    private val CHEVRONS = Icon("#..#...", "##.##..", ".##.##.", "..##.##", ".##.##.", "##.##..", "#..#...")
    private val PICK = Icon(".####..", "...###.", "...#.##", "..#..##", "..#...#", ".#....#", "#......")
    private val CLOVER = Icon("..###..", "..###..", "##.#.##", "###+###", "##.#.##", "...#...", "..##...")
    private val DIAMOND = Icon("...#...", "..#.#..", ".#...#.", "#..+..#", ".#...#.", "..#.#..", "...#...")
    private val YIN = Icon("..###..", ".##+++.", "###+#++", "####+++", "##-#+++", ".###++.", "..###..")
    private val WHEAT = Icon("...#...", "..#+#..", "#.#+#.#", "##.#.##", ".#####.", "...#...", "...#...")
    private val LEAF = Icon("....###", "..####+", ".###+#.", ".##+##.", "##+##..", "#+#....", "#......")
    private val AXE = Icon("..##...", ".####..", "####+..", ".##.+..", "....+..", "....+..", "....+..")
    private val FISH = Icon(".......", ".###..#", "#.###.#", "#######", "#####.#", ".###..#", ".......")
    private val HOOK = Icon("....#", "....#", "....#", "#...#", "##..#", "#...#", ".###.")
    private val SWORDS = Icon("#.....#", "##...##", ".##.##.", "..###..", "#.###.#", ".##.##.", "#.#.#.#")
    private val RING = Icon("..###..", ".#...#.", "#..#..#", "#.###.#", "#..#..#", ".#...#.", "..###..")
    private val CHEST = Icon(".#####.", "#######", "#######", "---+---", "..#...#", ".#....#", "#......")
    private val FLAME = Icon("...#...", "..##...", "..###..", ".##+##.", "..#...#", ".#....#", "#......")
    private val FLAKE = Icon("...#...", ".#.#.#.", "..###..", "#######", "..###..", ".#.#.#.", "...#...")
    private val CLAW = Icon("#..#..#", "#..#..#", ".#..#.#", ".#..#..", "..#..#.", "..#..#.", "...#..#")
    private val CROSS = Icon("..###..", "..#+#..", "###+###", "#+++++#", "###+###", "..#+#..", "..###..")

    private val ICONS = mapOf(
        "Damage" to SWORD,
        "Strength" to FLOWER,
        "Crit Chance" to TARGET,
        "Crit Damage" to SKULL,
        "Defense" to Icon.SHIELD,
        "True Defense" to OPEN_SHIELD,
        "Health" to Icon.HEART,
        "Health Regen" to CROSS,
        "Vitality" to CROSS,
        "Intelligence" to Icon.STAR,
        "Magic Find" to SPARK,
        "Speed" to Icon.BOLT,
        "Attack Speed" to CHEVRONS,
        "Ferocity" to CLAW,
        "Mining Speed" to PICK,
        "Mining Fortune" to CLOVER,
        "Gemstone Fortune" to Icon.GEM,
        "Pristine" to DIAMOND,
        "Farming Fortune" to WHEAT,
        "Foraging Fortune" to LEAF,
        "Sweep" to AXE,
        "Sea Creature Chance" to FISH,
        "Fishing Speed" to HOOK,
        "Treasure Chance" to CHEST,
        "Respiration" to Icon.BUBBLE,
        "Pressure Resistance" to Icon.WAVES,
        "Heat Resistance" to FLAME,
        "Cold Resistance" to FLAKE,
    )

    /** Null for a stat that would look like another one. */
    fun of(stat: String) = ICONS[stat] ?: if (stat.endsWith(" Wisdom")) YIN else null

    /** The whole name of what a line calls [word]: a stat, or the sign of one; null when it is none. */
    fun stat(word: String) =
        GLYPHS[word.singleOrNull()] ?: word.takeIf { it in ICONS || it in GLYPHS.values || KIND.containsMatchIn(it) }

    /** The sign in a gem slot says which stat its gem gives, or which kinds of gems it takes. */
    fun slot(sign: Char) = SLOTS[sign] ?: GLYPHS[sign]?.let(ICONS::get)

    /** The gem whose slot has this sign; null for a slot that takes several. */
    fun gem(sign: Char) = GEMS[GLYPHS[sign]]

    private val KIND = Regex(" (?:Fortune|Wisdom)$")

    /** Slots for combat, for mining, for all, and those of attack and defense. */
    private val SLOTS = mapOf('⚔' to SWORDS, '✦' to SPARK, '❂' to RING, '☠' to SKULL, '☤' to Icon.SHIELD)
    val slots get() = SLOTS.keys + GEMS.keys.flatMap { stat -> GLYPHS.filterValues { it == stat }.keys }

    private val GLYPHS = mapOf(
        '\uE001' to "Attack Speed",
        '\uE003' to "Intelligence",
        '\uE006' to "Cold Resistance",
        '\uE007' to "Crit Damage",
        '\uE008' to "Defense",
        '\uE00B' to "Ferocity",
        '\uE00C' to "Fishing Speed",
        '\uE00D' to "Strength",
        '\uE010' to "Health",
        '\uE011' to "Health Regen",
        '\uE012' to "Heat Resistance",
        '\uE015' to "Mining Speed",
        '\uE01A' to "Magic Find",
        '\uE01B' to "Pressure Resistance",
        '\uE01C' to "Pristine",
        '\uE01D' to "Respiration",
        '\uE021' to "Sea Creature Chance",
        '\uE022' to "Speed",
        '\uE023' to "Sweep",
        '\uE025' to "Treasure Chance",
        '\uE027' to "True Defense",
        '\uE028' to "Vitality",
        '\uE02C' to "Crit Chance",
        '\uE050' to "Damage",
        '\uE051' to "Farming Fortune",
        '\uE053' to "Mining Fortune",
        '\uE054' to "Foraging Fortune",
    )
    private val GEMS = mapOf(
        "Intelligence" to "SAPPHIRE",
        "Crit Damage" to "ONYX",
        "Defense" to "AMETHYST",
        "Fishing Speed" to "AQUAMARINE",
        "Strength" to "JASPER",
        "Health" to "RUBY",
        "Mining Speed" to "AMBER",
        "Pristine" to "TOPAZ",
        "True Defense" to "OPAL",
        "Farming Fortune" to "PERIDOT",
        "Mining Fortune" to "JADE",
        "Foraging Fortune" to "CITRINE",
    )
}
