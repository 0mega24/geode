package dev.omega24.geode.game

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Settings
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.readNumber
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.LevelSteps
import dev.omega24.geode.data.SkyItems
import net.minecraft.world.item.ItemStack

/** What goes on after the highest level of the game. Each has a [setting] for how that is written. */
enum class Capped(val setting: String) {
    SKILL("menu.skillLevel"),
    DUNGEON("menu.dungeonLevel"),
    GARDEN("menu.gardenLevel"),
}

/**
 * The levels past the highest one that the game has, of all but the pets. The menus tell all the experience, and it is
 * kept with its time for each profile, so a level that was seen once stays. What is left out and why is in the docs, in
 * `design/true-levels.md`.
 */
object TrueLevels {
    /** What the game says of [name]: a level as it is [written], if it has no higher one, and all the experience. */
    class CappedLevel(
        val kind: Capped,
        val name: String,
        val written: String,
        val isMost: Boolean,
        val amount: Double,
    ) {
        val reached get() = steps(name)?.at(amount)

        /** Null when the level of the game is the true one. */
        val past get() = reached?.takeIf { it.level > (roman(written) ?: return@takeIf false) }
    }

    private val MOST by HypixelValues.pattern("items.skill_most")
    private val NEXT by HypixelValues.pattern("items.skill_next")
    private val HAS by HypixelValues.pattern("items.skill_has")
    private val TOTAL by HypixelValues.pattern("counts.crop_total")
    private val SKILLS by HypixelValues.pattern("counts.skills_menu")
    private val DUNGEONS by HypixelValues.pattern("counts.dungeons_menu")
    private val CROPS by HypixelValues.pattern("counts.crops_menu")
    private val NAME_LEVEL by HypixelValues.pattern("counts.name_level")
    private val GARDEN_XP by HypixelValues.pattern("counts.garden_xp")
    private val TAB by HypixelValues.pattern("counts.capped_tab")
    private const val GARDEN = "Garden Level"

    /** Only the action bar wrote here once: a level and the percent of the next one for each skill. */
    private val old = ProfileFile("skills.json")
    private val file = ProfileFile("levels.json")
    private var settings: Settings? = null

    /** A level is another one now, or is written in another way, though the tab list is the same. */
    val changed = Signal<Unit>()

    /** The steps of all but the plain skills, from the item data. Nothing is there before the start, as in a test. */
    var levels: () -> Map<String, LevelSteps> = ::emptyMap

    internal fun start(scope: Scope, settings: Settings) {
        this.settings = settings
        levels = { SkyItems.catalog?.levels.orEmpty() }
        with(scope) {
            Menus.filled.listen { menu ->
                menu.slots.forEach { stack -> read(menu.title, stack)?.let { keep(it.name, it.amount) } }
            }
            Chats.heard.listen { line ->
                GARDEN_XP.find(line.plain)?.let { readNumber(it.groupValues[1]) }?.let { more ->
                    amount(GARDEN)?.let { keep(GARDEN, it + more) }
                }
            }
        }
    }

    /** The way that the player chose for [kind], or that of all levels. */
    fun way(kind: Capped): String {
        val settings = settings ?: return LevelWay.TRUE
        return settings.chosen(kind.setting, LevelWay.KIND) ?: PetInfo.menuWay(settings)
    }

    /** What an entry with this [name] in the menu [title] says; null for all that the game does not cap or count. */
    fun read(title: String, name: String, lore: List<String>): CappedLevel? {
        val (thing, written) = NAME_LEVEL.find(name)?.destructured ?: return null
        val kind = when {
            thing == GARDEN || CROPS.matches(title) -> Capped.GARDEN
            SKILLS.matches(title) && thing in Skills.names -> Capped.SKILL
            DUNGEONS.matches(title) && thing in MenuCounts.dungeonLevels -> Capped.DUNGEON
            else -> return null
        }
        val amount = amount(steps(thing) ?: return null, roman(written) ?: 0, lore.map(String::trim)) ?: return null
        return CappedLevel(kind, thing, written, lore.any(MOST::matches), amount)
    }

    fun read(title: String, stack: ItemStack) = read(title, stack.plainName, stack.lore)

    /** At the highest level a menu has all the experience, and before it what came since the last one. */
    private fun amount(steps: LevelSteps, level: Int, lore: List<String>): Double? {
        lore.firstNotNullOfOrNull(TOTAL::find)?.let { return readNumber(it.groupValues[1]) }
        val at = lore.indexOfFirst { MOST.matches(it) || NEXT.matches(it) }
        if (at < 0) return null
        val has = lore.getOrNull(at + 1)?.let(HAS::find)?.let { readNumber(it.groupValues[1]) } ?: return null
        return if (MOST.matches(lore[at])) has else steps.amount(level) + has
    }

    /** Where you are with [name]: today, or when that was last seen. */
    fun of(name: String): LevelSteps.Reached? = steps(name)?.at(amount(name) ?: return null)

    private fun amount(name: String): Double? = (file.json[name] as? JsonObject)?.get("xp")?.asDouble
        ?: (old.json[name] as? JsonArray)?.let { steps(name)?.amount(it[0].asInt, it[1].asDouble / 100) }

    /** It changes all the time, so it goes into the file when it is a whole percent more. */
    fun keep(name: String, amount: Double) {
        val before = of(name)
        file.keep {
            add(
                name,
                JsonObject().apply {
                    addProperty("xp", amount)
                    addProperty("at", Dates.now())
                },
            )
        }
        val now = of(name) ?: return
        if (before?.level == now.level && (before.share * 100).toInt() == (now.share * 100).toInt()) return
        file.save()
        changed.send(Unit)
    }

    /** A line of the tab list about something that the game caps, such as ` Mining 60: MAX`. */
    class TabLine(val written: String, val shown: String, val share: Float)

    /**
     * What a [line] below [title] in the tab list would be past the highest level; null when it says all that there is.
     */
    fun tab(title: String, line: String): TabLine? {
        val (name, level, other) = TAB.find(line)?.destructured ?: return null
        val kind = kind(title, name) ?: return null
        val written = level + other
        val number = roman(written) ?: return null
        val real = of(name)?.takeIf { it.level > number } ?: return null
        val how = way(kind)
        if (how == LevelWay.WRITTEN) return null
        return TabLine(written, LevelWay.write("$number", real.level, how), real.share)
    }

    private fun kind(title: String, name: String) = when {
        name == GARDEN || CROPS.matches(title) -> Capped.GARDEN
        name in Skills.names -> Capped.SKILL
        name in MenuCounts.dungeonLevels -> Capped.DUNGEON
        else -> null
    }

    /** A class takes as much as the Catacombs do, and a crop has an id in the data: `NETHER_WART`. */
    fun steps(name: String): LevelSteps? {
        val levels = levels()
        return levels[name] ?: when (name) {
            in MenuCounts.dungeonLevels -> levels["Catacombs"]
            in Skills.names -> Skills.steps(name)
            else -> levels[name.uppercase().replace(' ', '_')]
        }
    }
}
