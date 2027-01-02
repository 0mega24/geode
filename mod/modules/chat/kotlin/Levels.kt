package dev.omega24.geode.module.chat

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.RomanLevels
import dev.omega24.geode.hud.About
import dev.omega24.geode.hud.ChatLine
import dev.omega24.geode.hud.Thing

/**
 * What went up a level, as one line: a title such as `SKILL LEVEL UP`, what it is about behind it or below it, and below
 * `REWARDS` one line for each thing. All of these blocks have that form, so there is one reader for them. It ends at a
 * divider, at the next title, or when no more comes for a moment. A block with another form is given back whole.
 */
class Levels(private val now: () -> Long = Dates::now) {
    private var title = ""
    private val subjects = ArrayList<String>()
    private val rewards = ArrayList<Thing>()
    private var hasRewards = false
    private var isCentered = false
    private var isOpen = false
    private var last = 0L

    /** Null when the line is not a part of such a block. One that is not indented may come between its lines. */
    fun read(coded: String): Compact.Result? {
        val plain = coded.plain.trimEnd().replace(SLAYER, "  SLAYER LEVEL UP $1 $2")
        val head = TITLE.find(plain)
        if (head != null) {
            val before = if (title.isEmpty()) null else end()
            start(plain, head)
            return before?.copy(isNext = true) ?: Compact.Hold
        }
        if (now() - last > SOON) isOpen = false
        if (!isOpen) return null
        if (DIVIDER.matches(plain)) return end()
        if (plain.isNotEmpty() && !plain.startsWith(INDENT)) return null
        if (!add(coded, plain)) {
            isOpen = false
            return null
        }
        last = now()
        return Compact.Hold
    }

    private fun start(plain: String, head: MatchResult) {
        title = head.groupValues[1]
        head.groupValues[2].takeIf(String::isNotEmpty)?.let { subjects += RomanLevels.inNumbers(it) }
        isCentered = plain.startsWith(CENTERED)
        isOpen = true
        last = now()
    }

    /** False when the line is the title of something else. */
    private fun add(coded: String, plain: String): Boolean {
        val line = RomanLevels.inNumbers(plain.replace(ICON, " ").trim())
        val isSubject = STEP.matches(line)
        when {
            line.isEmpty() -> Unit
            line == REWARDS -> hasRewards = true
            !isSubject && line.all { it.isUpperCase() || it == ' ' } -> return false
            !hasRewards -> if (isSubject) subjects += line
            line.startsWith("+") || (!isSubject && isReward(plain)) -> rewards += reward(coded)
        }
        return true
    }

    /** In the colour of its stat, and without the name of the family, which has a colour of its own before that. */
    private fun reward(coded: String): Thing {
        val family = subjects
            .singleOrNull()
            ?.let(STEP::find)
            ?.groupValues
            ?.get(1)
            .orEmpty()
        val own = if (family.isEmpty()) coded else coded.replace(Regex("(?:§.)*${Regex.escape(family)} ?(?=§)"), "")
        val color = own.windowed(2).lastOrNull { it[0] == '§' && it[1] in COLORS }?.get(1) ?: 'f'
        val line = RomanLevels.inNumbers(own.plain.replace(ICON, " ").trim())
        return Thing(line.replace("Experience", "XP").replace(CHANCE, " "), color)
    }

    /** One without a number: what it does stands further to the right, below its name. */
    private fun isReward(plain: String) = !isCentered && !plain.startsWith("$INDENT$INDENT ")

    /** The block that ended without a divider; null when there is none. */
    fun late(isOver: Boolean = false): Compact.End? {
        if (isOver || now() - last > SOON) isOpen = false
        return if (title.isEmpty() || isOpen) null else end()
    }

    private fun end(): Compact.End {
        val line = if (subjects.isEmpty()) null else line()
        title = ""
        subjects.clear()
        rewards.clear()
        hasRewards = false
        isOpen = false
        return Compact.End(line)
    }

    private fun line(): ChatLine {
        val kind = title.removeSuffix(" LEVEL UP").lowercase()
        val one = subjects.singleOrNull()?.let(STEP::find)
        val about = if (one == null) subjects.map { Thing(steps(it), '6') } else emptyList()
        val head = if (one == null) kind else named(one.groupValues[1], kind) + " " + steps(one.groupValues[2])
        val start = head.replaceFirstChar(Char::uppercase).replace("Skyblock", "SkyBlock")
        return ChatLine(About.LEVEL, "§l$start", about + rewards)
    }

    /** `Farming`, `Sunflower milestone`, `Bestiary milestone` or `SkyBlock level`. */
    private fun named(name: String, kind: String) = when {
        name.isEmpty() -> kind
        name == "Level" -> "$kind level"
        kind == "skill" -> name
        else -> "$name ${kind.substringAfterLast(' ')}"
    }

    private fun steps(text: String) = text.replace(ARROW, " > ").replace(BRACKETS, "")

    companion object {
        private const val SOON = 1000L
        private const val INDENT = "  "
        private const val CENTERED = "      "
        private const val REWARDS = "REWARDS"
        private val TITLE by HypixelValues.pattern("chat.level_title")
        private val STEP by HypixelValues.pattern("chat.level_step")
        private val SLAYER by HypixelValues.pattern("chat.level_slayer")
        private val CHANCE by HypixelValues.pattern("chat.level_chance")
        private val DIVIDER = Regex("^▬{20,}$")
        private val ICON = Regex(" ?[\\uE000-\\uF8FF] ?")
        private val ARROW = Regex(" ?[➜➡] ?")

        /** Gray and white say nothing about a stat. */
        private const val COLORS = "1234569abcde"
        private val BRACKETS = Regex("[\\[\\]]")
    }
}
