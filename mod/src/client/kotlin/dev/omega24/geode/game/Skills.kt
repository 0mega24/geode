package dev.omega24.geode.game

import com.google.gson.JsonArray
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.readNumber
import dev.omega24.geode.data.HypixelValues

/** Skill levels past the cap: "what level would I be". The same count as other SkyBlock tools use. */
object Skills {
    /** [over] is true when Hypixel itself shows a lower level. */
    data class SkillLevel(val level: Int, val percent: Float, val over: Boolean)

    // XP from each level to the next, from 0 to 60.
    private val STEPS =
        intArrayOf(50, 125, 200, 300, 500, 750, 1000, 1500, 2000, 3500, 5000, 7500, 10_000, 15_000, 20_000) +
            intArrayOf(30_000, 50_000, 75_000) +
            IntArray(23) { 100_000 * (it + 1) } +
            intArrayOf(2_400_000, 2_500_000, 2_600_000, 2_750_000, 2_900_000, 3_100_000, 3_400_000, 3_700_000) +
            IntArray(11) { 4_000_000 + 300_000 * it }

    // These two have their own, much shorter tables.
    private val OTHER_TABLE = setOf("Runecrafting", "Social")

    private val NAMES by HypixelValues.rows("counts.skills", columns = 1) { it.single() }
    private val UP by HypixelValues.pattern("counts.skill_up")
    private val MOST by HypixelValues.pattern("items.skill_most")
    private val NEXT by HypixelValues.pattern("items.skill_next")
    private val HAS by HypixelValues.pattern("items.skill_has")

    val names get() = NAMES

    /** Keeps your levels from what the chat, the tab list and the action bar say, as long as [scope] lives. */
    fun follow(scope: Scope) = with(scope) {
        Chats.heard.listen { line -> up(line.plain)?.let { (name, level) -> saw(name, level) } }
        ScreenTextReader.tabRead.listen { tab -> tab.skills.forEach { (name, level) -> saw(name, level) } }
        ScreenTextReader.actionBarChanged.listen { bar ->
            val skill = bar.skill ?: return@listen
            read(skill, ScreenTextReader.tab.skillLevel(skill.name))?.let { saw(skill.name, it.level) }
        }
    }

    private fun saw(name: String, level: Int) {
        if (name in names) SeenCounts.seeAtLeast(name, level.toLong())
    }

    /** `SKILL LEVEL UP Combat XXXIII➜XXXIV` as Combat and 34. */
    fun up(line: String): Pair<String, Int>? {
        val (name, level) = UP.find(line)?.destructured ?: return null
        return name to (roman(level) ?: return null)
    }

    private val seen = HashMap<String, SkillLevel>()

    private val file = ProfileFile("skills.json")
    private var profile = ""

    /** The last level past the cap that the action bar gave away for this skill, today or before. */
    fun over(name: String): SkillLevel? {
        if (profile != StorageContents.profile) {
            profile = StorageContents.profile
            seen.clear()
        }
        return seen[name] ?: (file.json[name] as? JsonArray)
            ?.let { SkillLevel(it[0].asInt, it[1].asFloat, true) }
            ?.also { seen[name] = it }
    }

    /** Writes down what [read] found, when it is a whole percent more. */
    fun keep(name: String) {
        val level = seen[name]?.takeIf { it.over } ?: return
        val old = file.json[name] as? JsonArray
        if (old != null && old[0].asInt == level.level && old[1].asInt == level.percent.toInt()) return
        file.change {
            add(
                name,
                JsonArray().apply {
                    add(level.level)
                    add(level.percent)
                },
            )
        }
    }

    /** [shown] is the level that the tab list says, if it does. */
    fun read(skill: ActionBar.Skill, shown: Int?): SkillLevel? {
        if (skill.name in OTHER_TABLE) return shown?.let { SkillLevel(it, skill.percent ?: 0f, false) }
        val total =
            when {
                skill.total != null -> skill.total
                shown == null || skill.percent == null -> return null
                skill.percent <= 100 || shown >= STEPS.size -> return SkillLevel(shown, skill.percent, false)
                else -> STEPS.take(shown).sumOf { it.toDouble() } + STEPS[shown] * skill.percent / 100.0
            }
        return at(total).also { seen[skill.name] = it }
    }

    /**
     * What a skill of the menu would be with all that it has, when that is more than its [level]. Below its highest level
     * the menu counts from [level] on, and after it everything.
     */
    fun past(name: String, level: Int, lore: List<String>): SkillLevel? {
        val isMost = lore.any(MOST::matches)
        val at = lore.indexOfFirst { MOST.matches(it) || NEXT.matches(it) }
        if (name in OTHER_TABLE || at < 0 || level > STEPS.size) return null
        val has = lore
            .getOrNull(at + 1)
            ?.trim()
            ?.let(HAS::find)
            ?.let { readNumber(it.groupValues[1]) } ?: return null
        val before = if (isMost) 0.0 else STEPS.take(level).sumOf { it.toDouble() }
        return at(before + has).takeIf { it.level > level }
    }

    fun at(total: Double): SkillLevel {
        var left = total
        var level = 0
        var step = STEPS[0].toDouble()
        var slope = 600_000.0
        while (left >= step) {
            left -= step
            level++
            step = when {
                level < STEPS.size -> STEPS[level].toDouble()
                level == STEPS.size -> STEPS.last() + slope
                else -> step + slope
            }
            if (level > STEPS.size && level % 10 == 0) slope *= 2
        }
        return SkillLevel(level, (left / step * 100).toFloat(), true)
    }
}
