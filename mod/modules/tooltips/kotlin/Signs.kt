package dev.omega24.geode.module.tooltips

import com.google.gson.JsonParser
import dev.omega24.geode.hud.Icon
import dev.omega24.geode.ui.components.Ink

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
private val WAND = Icon("....#.#", ".....#.", "....#.#", "...#...", "..#....", ".#.....", "#......")
private val BLOCK = Icon("#######", "#..#..#", "#.##..#", "#..##.#", "#.#...#", "#..#..#", "#######")
private val HOOKS = Icon("..#...#", "..#...#", "..#...#", "#.#.#.#", "#.#.#.#", "#.#.#.#", ".#...#.")
private val PAW = Icon("...#...", ".#.#.#.", ".#...#.", "...#...", ".#####.", ".#####.", ".#...#.")
private val SPREAD = Icon("##...##", "#.....#", "...#...", "..###..", "...#...", "#.....#", "##...##")
private val BUG = Icon("#..#..#", ".#####.", "..###..", "#######", "..###..", ".#####.", "#..#..#")
private val ARROW = Icon("...####", ".....##", "....#.#", "...#..#", "..#....", ".#.....", "#......")
private val SWING = Icon("..###..", ".#...#.", "#.....#", "......#", "..#..#.", ".#.##..", "####...")
private val CROSS = Icon("..###..", "..#+#..", "###+###", "#+++++#", "###+###", "..#+#..", "..###..")
private val COG = Icon("..#.#..", ".#++##.", "#++.###", ".+...#.", "###.##-", ".####-.", "..#.-..")
private val CUP = Icon("#######", "#.++#.#", "#.+##.#", ".#+##-.", "..##-..", "...#...", "..###..")
private val TULIP = Icon("#..+..#", "##.+.##", "#+#+#+#", "#+###+#", ".#####.", "...-...", "..--...")
private val GHOST = Icon("..###..", ".#...#.", "#.#.#.#", "#.....#", "#..#..#", "#.....#", "#.#.#.#")
private val DROP = Icon("...#...", "..+##..", "..+##..", ".+####.", ".+###-.", ".####-.", "..##-..")
private val AMULET = Icon("#.....#", "#.....#", ".#...#.", "..###..", "..#+#..", "..###..", "...#...")
private val HOURGLASS = Icon("#######", ".#...#.", "..#+#..", "...+...", "..#+#..", ".#+++#.", "#######")
private val MAGNET = Icon("++...++", "++...++", "##...##", "##...##", "##...##", ".#####.", "..###..")
private val ANY = Icon(".......", "...#...", "..#+#..", ".#+++#.", "..#+#..", "...#...", ".......")

/**
 * The sign of a stat. [letters] are those that Hypixel has for it, [gem] is the one whose slot shows it. Where
 * [isEnough] is off it says little without the name of the stat, which then always stands beside it.
 */
private class StatSign(
    val stat: String,
    val icon: Icon,
    val letters: String = "",
    val gem: String? = null,
    val isEnough: Boolean = true,
)

/**
 * A small picture for each stat, as Hypixel's font has a sign for it. That font is not there in every pack, and our
 * pictures have the size of a letter. A stat without one is written out.
 */
object Signs {
    private val SIGNS = listOf(
        StatSign("Damage", SWORD, "\uE050४"),
        StatSign("Strength", FLOWER, "\uE00D", gem = "JASPER"),
        StatSign("Crit Chance", TARGET, "\uE02C"),
        StatSign("Crit Damage", SKULL, "\uE007", gem = "ONYX"),
        StatSign("Defense", Icon.SHIELD, "\uE008", gem = "AMETHYST"),
        StatSign("True Defense", OPEN_SHIELD, "\uE027", gem = "OPAL"),
        StatSign("Health", Icon.HEART, "\uE010❤", gem = "RUBY"),
        StatSign("Health Regen", CROSS, "\uE011"),
        StatSign("Vitality", CROSS, "\uE028"),
        StatSign("Mending", CROSS, "\uE014"),
        StatSign("Ability Damage", WAND, "\uE002"),
        StatSign("Swing Range", SWING, "\uE024"),
        StatSign("Intelligence", Icon.STAR, "\uE003✎", gem = "SAPPHIRE"),
        StatSign("Magic Find", SPARK, "\uE01A"),
        StatSign("Speed", Icon.BOLT, "\uE022"),
        StatSign("Attack Speed", CHEVRONS, "\uE001"),
        StatSign("Ferocity", CLAW, "\uE00B"),
        StatSign("Mining Speed", PICK, "\uE015", gem = "AMBER"),
        StatSign("Mining Fortune", CLOVER, "\uE053", gem = "JADE"),
        StatSign("Mining Spread", SPREAD, "\uE016"),
        StatSign("Breaking Power", BLOCK, "\uE005"),
        StatSign("Hunting Fortune", ARROW, "\uE05B"),
        StatSign("Bonus Pest Chance", BUG, "\uE019"),
        StatSign("Pet Growth", PAW, "\uE013"),
        StatSign("Double Hook", HOOKS, "\uE009"),
        StatSign("Gemstone Fortune", Icon.GEM),
        StatSign("Pristine", DIAMOND, "\uE01C", gem = "TOPAZ"),
        StatSign("Farming Fortune", WHEAT, "\uE051", gem = "PERIDOT"),
        StatSign("Foraging Fortune", LEAF, "\uE054⎋", gem = "CITRINE"),
        StatSign("Sweep", AXE, "\uE023ꕮ"),
        StatSign("Sea Creature Chance", FISH, "\uE021"),
        StatSign("Fishing Speed", HOOK, "\uE00C", gem = "AQUAMARINE"),
        StatSign("Treasure Chance", CHEST, "\uE025"),
        StatSign("Respiration", Icon.BUBBLE, "\uE01D"),
        StatSign("Pressure Resistance", Icon.WAVES, "\uE01B"),
        StatSign("Heat Resistance", FLAME, "\uE012"),
        StatSign("Cold Resistance", FLAKE, "\uE006"),
        StatSign(WISDOM, YIN),
        StatSign("Gear Score", COG, isEnough = false),
        StatSign("Accessory Power", AMULET, isEnough = false),
        StatSign("Trophy Chance", CUP, "\uE02A", isEnough = false),
        StatSign("Overbloom", TULIP, "\uE02B", isEnough = false),
        StatSign("Fear", GHOST, "\uE00A", isEnough = false),
        StatSign("Mana Regen", DROP, "\uE004", isEnough = false),
        StatSign("Rift Time", HOURGLASS, "\uE020", isEnough = false),
        StatSign("Pull", MAGNET, "\uE02D", isEnough = false),
    ).associateBy { it.stat }

    /** Letters of Hypixel for a stat that is a kind of another one. */
    private val KINDS = mapOf(
        '\uE00F' to "Gemstone Spread",
        '\uE017' to "Overflow",
        '\uE01E' to "Rift Damage",
        '\uE01F' to "Hearts",
        '\uE02E' to "Timber",
        '\uE02F' to "Bloodfrenzy",
        '⸙' to "Foraging Wisdom",
    )
    private val STATS = SIGNS.values.flatMap { sign -> sign.letters.map { it to sign.stat } }.toMap() + KINDS

    /** Slots for combat, for mining, for all, and those of attack and defense. */
    private val SLOTS = mapOf('⚔' to SWORDS, '✦' to SPARK, '❂' to RING, '☠' to SKULL, '☤' to Icon.SHIELD)

    /** A stat that is one kind of another one has its sign: every crop that of farming. */
    private val LIKE = Signs::class.java
        .getResourceAsStream("/signs.json")!!
        .reader()
        .use { JsonParser.parseReader(it).asJsonObject }
        .entrySet()
        .flatMap { (stat, kinds) -> kinds.asJsonArray.map { it.asString to stat } }
        .toMap()

    /** Those that can stand in a text, each with a letter from [FIRST] on; Hypixel's font has nothing there. */
    private val INLINE = SIGNS.values.map { it.icon }.distinct()
    private const val FIRST = '\uF700'
    private const val WISDOM = "Wisdom"
    private val STAT = Regex("^[A-Z][a-z]+(?: [A-Z][a-z]+)*$")
    private val KIND = Regex(" (?:Fortune|Wisdom)$")

    /** What is free between a sign and its word, so that it is as much as in the stats. No row ends here. */
    const val BESIDE = '\uF7FE'

    /** Null for what is no stat, such as `On axes`. */
    fun of(stat: String) = known(stat) ?: if (STAT.matches(stat)) ANY else null

    private fun known(stat: String) = (if (stat.endsWith(" $WISDOM")) SIGNS[WISDOM] else SIGNS[LIKE[stat] ?: stat])
        ?.icon

    /** One letter is for all kinds of wisdom, so it is no name of a stat. */
    private fun known(letter: Char) = if (letter == '☯') YIN else STATS[letter]?.let(::known)

    /** Whether the sign of [stat] says enough where no other one is the same; else its name stands beside it. */
    fun isKnown(stat: String) = SIGNS[stat]?.isEnough ?: stat.endsWith(" $WISDOM")

    /** The whole name of what a line calls [word]: a stat, or the sign of one; null when it is none. */
    fun stat(word: String) =
        STATS[word.singleOrNull()] ?: word.takeIf { known(it) != null || KIND.containsMatchIn(it) }

    /** The sign in a gem slot says which stat its gem gives, or which kinds of gems it takes. */
    fun slot(letter: Char) = SLOTS[letter] ?: known(letter)

    /** The gem whose slot has this sign; null for a slot that takes several. */
    fun gem(letter: Char) = SIGNS[STATS[letter]]?.gem

    /** Our own sign for one of Hypixel's in a text: a letter that is only room, over which [icon] is drawn. */
    fun inline(letter: Char) = letterOf(known(letter))

    /** The same for the name of a stat. */
    fun letter(stat: String) = letterOf(known(stat))

    private fun letterOf(icon: Icon?) = INLINE.indexOf(icon).takeIf { it >= 0 }?.let { FIRST + it }

    fun icon(letter: Char): Icon? = INLINE.getOrNull(letter - FIRST)

    /** A letter that is only room. */
    fun isOurs(letter: Char) = letter == Ink.BOUND || letter == BESIDE || icon(letter) != null
}
