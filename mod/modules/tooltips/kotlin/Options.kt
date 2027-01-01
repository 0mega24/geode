package dev.omega24.geode.module.tooltips

import dev.omega24.geode.core.Kind
import dev.omega24.geode.game.PetInfo
import dev.omega24.geode.game.Rarity
import kotlin.reflect.KProperty

/** Something that you can change. It has its [value] from the start until the module gives it that of a setting. */
class Option<T : Any>(val id: String, val title: String, var value: T, val kind: Kind<T>) {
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
    old = mapOf("true" to "mythic", "on" to "mythic", "false" to "off"),
)

/** All that you can change, as it stands on the page of the module: one line for each. */
class Options {
    /** Under their headings. */
    val groups = LinkedHashMap<String, MutableList<Option<*>>>()
    val whens = LinkedHashMap<Area, Option<String>>()

    fun shines(rarity: Rarity) = shinesFrom != "off" && rarity >= Rarity.valueOf(shinesFrom.uppercase())

    private fun group(title: String, vararg areas: Area) {
        groups[title] = mutableListOf()
        shows(*areas)
    }

    private fun <T : Any> option(id: String, title: String, start: T, kind: Kind<T>) =
        Option(id, title, start, kind).also { groups.values.last() += it }

    private fun switch(id: String, title: String, start: Boolean = true) = option(id, title, start, Kind.Switch)

    private fun number(id: String, title: String, start: Int, range: IntRange, step: Int = 1, unit: String = "") =
        option(id, title, start, Kind.Number(range, step, unit))

    /** The first one counts at the start. */
    private fun choice(id: String, title: String, all: List<String>, start: String = all[0]) =
        option(id, title, start, Kind.Choice(all))

    private fun design(id: String, title: String, all: List<String>) = choice(id, title, listOf(Design.OWN) + all)

    private fun order(id: String, title: String) =
        Kind.Order(Area.ORDER.associate { it.id to it.title }).let { option(id, title, it.items.keys.toList(), it) }

    private fun shows(vararg areas: Area) =
        areas.forEach { whens[it] = choice(it.id, it.title, When.TITLES, it.start.title) }

    init {
        group("Card")
    }

    var design by choice("design", "Design", Design.ALL.keys.toList())
    var rarity by design("rarity", "Rarity shown as", RARITY)
    var shinesFrom by option("shines", "Shine from this rarity up", "mythic", SHINES)
    var nameSize by design("nameSize", "Size of the name", PERCENTS)
    var size by design("size", "Size of stats and titles", PERCENTS)
    var textSize by design("textSize", "Size of descriptions", PERCENTS)
    var narrowest by number("narrowest", "Smallest width", 100, 80..200, 10, " px")
    var widest by number("widest", "Largest width", 200, 100..300, 10, " px")
    var height by number("height", "Highest height", 75, 40..100, 5, "%")
    var scroll by design("scroll", "Tall tooltips", SCROLL)
    var hasButtons by switch("buttons", "Buttons in our style")

    init {
        group("Keys")
    }

    var wholeKey by option("wholeKey", "Key for the whole item", "key.keyboard.left.alt", Kind.Key.MENU)
    var adviceKey by option("adviceKey", "Key for what you can do", "key.keyboard.left.shift", Kind.Key.MENU)
    var hasHint by switch("hint", "Name the keys", false)
    var needsKeyForSet by switch("wornSet", "Full set with Shift")
    var hasPlace by switch("where", "Where you have it")

    init {
        group("Order")
    }

    var order by order("order", "Without Alt")
    var altOrder by order("altOrder", "With Alt")

    init {
        group("Head")
    }

    var hasPicture by switch("picture", "Picture of the item")
    var pictureSize by number("pictureSize", "Size of the picture", 100, 50..200, 25, "%")
    var hasStars by switch("stars", "Stars")
    var hasDyeColors by switch("dyeColors", "Dye in its colours")

    /** As the setting of the menus has it, so it is none of these. */
    var petLevel = PetInfo.TRUE

    init {
        shows(Area.LOOK, Area.NOTE)
    }

    var line by choice("line", "Line under the head", LINE)

    init {
        shows(Area.TIER)
    }

    init {
        group("Stats", Area.STATS)
    }

    var stats by design("layout", "Style without Alt", STATS)
    var altStats by choice("altLayout", "Style with Alt", STATS, start = LIST)
    var brackets by choice("brackets", "Values in brackets", listOf("with names", When.ALT.title, When.NEVER.title))
    var hasDots by switch("dots", "Dots in gaps")
    var columns by number("columns", "Most beside each other", 4, 1..6)
    var sources by choice("sources", "Where stats come from", listOf("shift", "always", "off"), start = "off")

    init {
        group("Gems and boosters", Area.BOOSTERS, Area.GEMS)
    }

    var boosters by choice("boosterStyle", "Boosters without Alt", listOf(NUMBERS, "slots"))
    var hasItems by switch("shortItems", "Items without Alt", false)
    var hasAltItems by switch("altItems", "Items with Alt")
    var hasLocked by switch("locked", "Locked slots")
    var hasOpen by switch("open", "Mark empty slots")
    var hasGemStats by switch("gemStats", "What a gem gives")

    init {
        group("Enchants", Area.ENCHANTS)
    }

    var hasEnchantTexts by switch("enchantTexts", "Texts without Alt", false)
    var hasAltEnchantTexts by switch("altEnchantTexts", "Texts with Alt")
    var enchantSize by design("enchantSize", "Size of enchants", listOf(AUTO) + PERCENTS)
    var hasColors by switch("colors", "Colour by level")
    var hasChroma by switch("chroma", "Rainbow at the top")

    init {
        group("Texts", Area.TEXT, Area.NEEDS, Area.CLICKS, Area.LIMIT, Area.COST)
    }

    var hasSigns by switch("signs", "Signs of stats")
    var isTold by switch("told", "Year and source")

    init {
        group("Installed parts", Area.PARTS)
    }

    var hasPartTexts by switch("partTexts", "In full without Alt", false)
    var hasPartItems by switch("partItems", "Boxes with pictures")

    init {
        shows(Area.HELP)
    }

    init {
        group("Counters and levels", Area.COUNTERS)
    }

    var hasBars by switch("bars", "Bars")
    var hasGives by switch("gives", "What it gives")
    var hasQuality by switch("quality", "Dungeon quality")
    var hasColor by switch("color", "Dye colour with Alt")
    var hasId by switch("id", "SkyBlock id", false)

    init {
        group("Abilities and bonuses", Area.ABILITIES)
    }

    var hasAbilityTexts by switch("abilityTexts", "Ability texts always")
    var costs by choice("costs", "Cost and cooldown", listOf(RIGHT, "below"))
    var click by choice("click", "How you use it", When.TITLES, When.ALT.title)

    init {
        shows(Area.BONUSES)
    }

    var hasBonusTexts by switch("bonusTexts", "Bonus texts always")

    init {
        group("What you can do, with Shift")
    }

    var hasMissing by switch("missingEnchants", "Missing enchants")
    var hasGrowing by switch("growing", "Enchant progress")
    var hasMissingBoosters by switch("missingBoosters", "Missing boosters")
    var hasMuseum by switch("museum", "Not in the museum", false)

    init {
        group("Foot", Area.REFORGE, Area.SOULBOUND, Area.FOOT)
    }

    var isCalm by switch("calm", "Small without Alt")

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
