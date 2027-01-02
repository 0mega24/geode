package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.LevelSteps

/** The skills: their names, and what the chat, the tab list and the action bar say of them. */
object Skills {
    /** [amount] is all the experience, which is known only where Hypixel itself shows a lower level. */
    data class SkillLevel(val level: Int, val percent: Float, val amount: Double? = null)

    /**
     * The experience from each level to the next, from 0 to 60. After that each step is 600,000 larger than the one
     * before, and twice as much after each ten levels: the same count as other SkyBlock tools use.
     */
    private val STEPS = LevelSteps(
        listOf(50L, 125, 200, 300, 500, 750, 1000, 1500, 2000, 3500, 5000, 7500, 10_000, 15_000, 20_000) +
            listOf(30_000L, 50_000, 75_000) +
            List(23) { 100_000L * (it + 1) } +
            listOf(2_400_000L, 2_500_000, 2_600_000, 2_750_000, 2_900_000, 3_100_000, 3_400_000, 3_700_000) +
            List(11) { 4_000_000L + 300_000 * it },
    ) { level, step -> step + (600_000L shl (level - 61) / 10) }

    /** These two have steps of their own, which the item data has. */
    private val OTHER_STEPS = setOf("Runecrafting", "Social")

    private val NAMES by HypixelValues.rows("counts.skills", columns = 1) { it.single() }
    private val UP by HypixelValues.pattern("counts.skill_up")

    val names get() = NAMES

    /** Keeps your levels from what the chat, the tab list and the action bar say, as long as [scope] lives. */
    fun follow(scope: Scope) = with(scope) {
        Chats.heard.listen { line -> up(line.plain)?.let { (name, level) -> saw(name, level) } }
        ScreenTextReader.tabRead.listen { tab -> tab.skills.forEach { (name, level) -> saw(name, level) } }
        ScreenTextReader.actionBarChanged.listen { bar ->
            val skill = bar.skill ?: return@listen
            val now = read(skill, ScreenTextReader.tab.skillLevel(skill.name)) ?: return@listen
            saw(skill.name, now.level)
            now.amount?.let { TrueLevels.keep(skill.name, it) }
        }
    }

    private fun saw(name: String, level: Int) {
        if (name in names) SeenCounts.seeAtLeast(name, level.toLong())
    }

    /** `SKILL LEVEL UP Combat XX➜XXI` as Combat and 21. */
    fun up(line: String): Pair<String, Int>? {
        val (name, level) = UP.find(line)?.destructured ?: return null
        return name to (roman(level) ?: return null)
    }

    /** Null while the item data is not there for one that needs it. */
    fun steps(name: String) = if (name in OTHER_STEPS) null else STEPS

    /** [shown] is the level that the tab list says, if it does. */
    fun read(skill: ActionBar.Skill, shown: Int?): SkillLevel? {
        val steps = TrueLevels.steps(skill.name)
            ?: return shown?.let { SkillLevel(it, skill.percent ?: 0f) }
        val amount =
            when {
                skill.total != null -> skill.total
                shown == null || skill.percent == null -> return null
                skill.percent <= 100 -> return SkillLevel(shown, skill.percent)
                else -> steps.amount(shown, skill.percent / 100.0)
            }
        return steps.at(amount).let { SkillLevel(it.level, it.share * 100, amount) }
    }
}
