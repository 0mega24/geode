package dev.omega24.geode.module.tooltips

import dev.omega24.geode.core.Kind
import dev.omega24.geode.game.LevelWay
import dev.omega24.geode.game.Rarity
import kotlin.reflect.KProperty

/** Something that you can change. It has its [value] from the start until the module gives it that of a setting. */
class Option<T : Any>(val id: String, var value: T, val kind: Kind<T>) {
    operator fun getValue(self: Any?, property: KProperty<*>) = value

    operator fun setValue(self: Any?, property: KProperty<*>, new: T) {
        value = new
    }
}

/** A set of looks that go together. [sizes] are in percent of the size of the menus. */
class Design(val stats: String, val rarity: String, val scroll: String, val sizes: Map<Size, Int>) {
    constructor(stats: String, rarity: String, scroll: String, name: Int, size: Int, enchants: Int, text: Int) :
        this(stats, rarity, scroll, Size.entries.zip(listOf(name, size, enchants, text)).toMap())

    companion object {
        /** An option with this value takes what the design has. */
        const val OWN = "design"

        /** The size of the enchants follows from how many there are. */
        const val AUTO = 0
        const val SOFT_BAR = "soft bar"
        val ALL = linkedMapOf(
            "geode" to Design("icons", "border", SOFT_BAR, name = 85, size = 70, enchants = AUTO, text = 50),
            "table" to Design("columns", "border", "bar", name = 70, size = 70, enchants = 50, text = 50),
            "icons" to Design("icons", "gradient", "fade", name = 85, size = 70, enchants = 70, text = 50),
            "large" to Design("large", "border", "pages", name = 85, size = 50, enchants = 50, text = 50),
        )
    }
}

/** From which rarity up a card shines. It was a switch for Mythic and up. */
val SHINES = Kind.Choice(
    listOf("off") + (Rarity.entries - Rarity.ULTIMATE).map { it.name.lowercase() },
)

/** All that you can change, as it stands on the page of the module: one line for each. */
class Options {
    val all = mutableListOf<Option<*>>()
    val whens = LinkedHashMap<Area, Option<String>>()

    fun shines(rarity: Rarity) = shinesFrom != "off" && rarity >= Rarity.valueOf(shinesFrom.uppercase())

    private fun <T : Any> option(id: String, start: T, kind: Kind<T>) =
        Option(id, start, kind).also { all += it }

    private fun switch(id: String, start: Boolean = true) = option(id, start, Kind.Switch)

    private fun number(id: String, start: Int, range: IntRange, step: Int = 1, unit: String = "") =
        option(id, start, Kind.Number(range, step, unit))

    /** The first one counts at the start. */
    private fun choice(id: String, all: List<String>, start: String = all[0]) =
        option(id, start, Kind.Choice(all))

    private fun design(id: String, all: List<String>) = choice(id, listOf(Design.OWN) + all)

    private fun order(id: String) =
        Kind.Order(Area.ORDER.associate { it.id to it.title }).let { option(id, it.items.keys.toList(), it) }

    private fun shows(vararg areas: Area) =
        areas.forEach { whens[it] = choice(it.id, When.TITLES, it.start.title) }

    var design by choice("design", Design.ALL.keys.toList())
    var rarity by design("rarity", RARITY)
    var shinesFrom by option("shines", "mythic", SHINES)
    var nameSize by design("nameSize", PERCENTS)
    var size by design("size", PERCENTS)
    var textSize by design("textSize", PERCENTS)
    var narrowest by number("narrowest", 100, 80..200, 10, " px")
    var widest by number("widest", 200, 100..300, 10, " px")
    var height by number("height", 75, 40..100, 5, "%")
    var scroll by design("scroll", SCROLL)
    var hasButtons by switch("buttons")

    var wholeKey by option("wholeKey", "key.keyboard.left.alt", Kind.Key.MENU)
    var adviceKey by option("adviceKey", "key.keyboard.left.shift", Kind.Key.MENU)
    var hasHint by switch("hint", false)
    var needsKeyForSet by switch("wornSet")
    var hasPlace by switch("where")

    var order by order("order")
    var altOrder by order("altOrder")

    var hasPicture by switch("picture")
    var pictureSize by number("pictureSize", 100, 50..200, 25, "%")
    var hasStars by switch("stars")
    var hasDyeColors by switch("dyeColors")

    /** As the setting of the menus has it, so it is none of these. */
    var petLevel = LevelWay.TRUE

    init {
        shows(Area.LOOK, Area.NOTE)
    }

    var line by choice("line", LINE)

    init {
        shows(Area.TIER)
    }

    init {
        shows(Area.STATS)
    }

    var stats by design("layout", STATS)
    var altStats by choice("altLayout", STATS, start = LIST)
    var brackets by choice("brackets", listOf("with names", When.ALT.title, When.NEVER.title))
    var hasDots by switch("dots")
    var columns by number("columns", 4, 1..6)
    var sources by choice("sources", listOf("with Shift", "always", "off"), start = "off")

    init {
        shows(Area.BOOSTERS, Area.GEMS)
    }

    var boosters by choice("boosterStyle", listOf(NUMBERS, "slots"))
    var hasItems by switch("shortItems", false)
    var hasAltItems by switch("altItems")
    var hasLocked by switch("locked")
    var hasOpen by switch("open")
    var hasGemStats by switch("gemStats")

    init {
        shows(Area.ENCHANTS)
    }

    var hasEnchantTexts by switch("enchantTexts", false)
    var hasAltEnchantTexts by switch("altEnchantTexts")
    var enchantSize by design("enchantSize", listOf(AUTO) + PERCENTS)
    var hasColors by switch("colors")
    var hasChroma by switch("chroma")

    init {
        shows(Area.TEXT, Area.NEEDS, Area.CLICKS, Area.LIMIT, Area.COST)
    }

    var hasSigns by switch("signs")
    var isTold by switch("told")

    init {
        shows(Area.PARTS)
    }

    var hasPartTexts by switch("partTexts", false)
    var hasPartItems by switch("partItems")

    init {
        shows(Area.HELP)
    }

    init {
        shows(Area.COUNTERS)
    }

    var hasBars by switch("bars")
    var hasGives by switch("gives")
    var hasQuality by switch("quality")
    var hasColor by switch("color")
    var hasId by switch("id", false)

    init {
        shows(Area.ABILITIES)
    }

    var hasAbilityTexts by switch("abilityTexts")
    var costs by choice("costs", listOf(RIGHT, "below"))
    var click by choice("click", When.TITLES, When.ALT.title)

    init {
        shows(Area.BONUSES)
    }

    var hasBonusTexts by switch("bonusTexts")

    var hasMissing by switch("missingEnchants")
    var hasGrowing by switch("growing")
    var hasMissingBoosters by switch("missingBoosters")
    var hasMuseum by switch("museum", false)

    init {
        shows(Area.REFORGE, Area.SOULBOUND, Area.FOOT)
    }

    var isCalm by switch("calm")

    init {
        shows(Area.DATE)
    }

    private val look get() = Design.ALL.getValue(design)
    val rarityStyle get() = if (rarity == Design.OWN) look.rarity else rarity
    val scrollStyle get() = if (scroll == Design.OWN) look.scroll else scroll
    val statStyle get() = if (stats == Design.OWN) look.stats else stats

    /** In percent of the size of the menus, or [Design.AUTO]. */
    fun percent(size: Size): Int {
        val chosen = when (size) {
            Size.NAME -> nameSize
            Size.STATS -> this.size
            Size.ENCHANTS -> enchantSize
            Size.TEXT -> textSize
        }
        return when (chosen) {
            Design.OWN -> look.sizes.getValue(size)
            AUTO -> Design.AUTO
            else -> chosen.removeSuffix("%").toInt()
        }
    }

    companion object {
        const val NUMBERS = "numbers"
        const val RIGHT = "right"
        const val LIST = "list"
        private const val AUTO = "auto"
        val STATS = listOf("columns", "icons", "large", LIST)
        val RARITY = listOf("border", "gradient", "off")
        val LINE = listOf("dots", "tapered", "bar", "off")
        val SCROLL = listOf(Design.SOFT_BAR, "bar", "fade", "pages", "off")

        /** How large a text can be. */
        val PERCENTS = (100 downTo 50 step 5).map { "$it%" }
    }
}
