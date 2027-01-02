package dev.omega24.geode.module.chat

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.RomanLevels
import dev.omega24.geode.game.Stat
import dev.omega24.geode.game.TrueLevels
import dev.omega24.geode.game.roman
import dev.omega24.geode.hud.About
import dev.omega24.geode.hud.ChatLine
import dev.omega24.geode.hud.Thing
import java.math.BigDecimal

/**
 * What went up a level: a title such as `SKILL LEVEL UP`, what it is about behind it or below it, and below `REWARDS`
 * one line for each thing. All of these blocks have that form, so there is one reader for them. It ends at a divider, at
 * the next title, or when no more comes for a moment. A block with another form is given back whole. A small step is one
 * quiet line, unless it is the last one of its ladder, which [most] knows.
 */
class Levels(private val now: () -> Long = Dates::now, private val most: (String, String) -> Int? = ::known) {
    private var title = ""
    private val subjects = ArrayList<String>()
    private val rewards = ArrayList<String>()
    private var titleColor = WHITE
    private var subjectColor = WHITE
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
            start(coded, plain, head)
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

    private fun start(coded: String, plain: String, head: MatchResult) {
        title = head.groupValues[1]
        titleColor = colors(coded).firstOrNull() ?: WHITE
        val subject = head.groupValues[2].removePrefix("TIER ")
        if (subject.isNotEmpty()) addSubject(coded, subject)
        isCentered = plain.startsWith(CENTERED)
        isOpen = true
        last = now()
    }

    private fun addSubject(coded: String, plain: String) {
        subjects += RomanLevels.inNumbers(plain)
        subjectColor = colors(coded).lastOrNull() ?: WHITE
    }

    /** False when the line is the title of something else. */
    private fun add(coded: String, plain: String): Boolean {
        val line = plain.replace(ICON, " ").trim()
        val isSubject = STEP.matches(line)
        when {
            line.isEmpty() -> Unit
            line == REWARDS -> hasRewards = true
            !isSubject && line.all { it.isUpperCase() || it == ' ' } -> return false
            !hasRewards -> if (isSubject) addSubject(coded, line)
            goesOn(line, plain) -> rewards[rewards.lastIndex] += " " + coded.trim()
            else -> rewards += coded
        }
        return true
    }

    /** A sentence takes more than one line; the next one begins with a small letter, or as far to the right. */
    private fun goesOn(line: String, plain: String): Boolean {
        val before = rewards.lastOrNull() ?: return false
        return line[0].isLowerCase() || (isSentence(plain) && isSentence(before.plain))
    }

    /** What a perk does stands further to the right, below its name. */
    private fun isSentence(plain: String) = !isCentered && plain.startsWith("$INDENT$INDENT ")

    /**
     * In the colour of its stat, and without the name of the family, which has a colour of its own before that. Null for
     * what is no gain, such as the name of a perk; it still shows with the whole block.
     */
    private fun reward(coded: String, family: String): Thing? {
        val own = if (family.isEmpty()) coded else coded.replace(Regex("(?:§.)*${Regex.escape(family)} ?(?=§)"), "")
        val plain = own.plain
        val line = plain.replace(ICON, " ").trim()
        val isName = !isCentered && plain.startsWith("$INDENT ") && !isSentence(plain) && !STEP.matches(line)
        val text = gain(line)
            ?: RomanLevels.inNumbers(line).replace(CHANCE, " ").takeIf { line.startsWith("+") || isName }
            ?: return null
        return Thing(text.replace("Experience", "XP"), colors(own).lastOrNull() ?: WHITE)
    }

    /** `Grants +132➜136 Farming Fortune, which ...` as `+4 Farming Fortune`; null for a line of another form. */
    private fun gain(line: String): String? {
        val (before, now, percent, what) = GAIN.find(line)?.destructured ?: return null
        val more = Stat.number(now) - (if (before.isEmpty()) BigDecimal.ZERO else Stat.number(before))
        val sign = if (more.signum() < 0) "" else "+"
        return "$sign${more.stripTrailingZeros().toPlainString()}$percent $what"
    }

    private fun colors(coded: String) = coded.windowed(2).filter { it[0] == '§' && it[1] in COLORS }.map { it[1] }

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
        val name = one?.groupValues?.get(1).orEmpty()
        val steps = one
            ?.groupValues
            ?.get(2)
            ?.let(::steps)
            .orEmpty()
        val last = subjects.filter(::isLast)
        val about = subjects.map { Thing(steps(it) + if (it in last) LAST else "", '6') }.takeIf { one == null }
        val head = if (one == null) kind else named(name, kind) + " " + steps
        val start = head.replaceFirstChar(Char::uppercase).replace("Skyblock", "SkyBlock")
        return ChatLine(
            if (last.isNotEmpty() || !SMALL.matches(title)) About.LEVEL else About.STEP,
            start,
            about.orEmpty() + rewards.mapNotNull { reward(it, name) },
            title = "§$titleColor§l$title" +
                (if (one == null) "" else " " + subject(name, steps) + if (last.isEmpty()) "" else "§f$LAST"),
        )
    }

    private fun isLast(subject: String): Boolean {
        val (name, steps) = STEP.find(subject)?.destructured ?: return false
        return most(title, name) == roman(steps(steps).substringAfterLast(' '))
    }

    /** `Farming 33 > 34`, where the new level has the colour. */
    private fun subject(name: String, steps: String): String {
        val own = if (name.isEmpty() || name == LEVEL) "" else "§$subjectColor$name "
        val now = steps.substringAfterLast(' ')
        return own + (if (now == steps) "" else "§8${steps.removeSuffix(now)}") + "§$subjectColor$now"
    }

    /** `Farming`, `Sunflower milestone`, `Bestiary milestone` or `SkyBlock level`. */
    private fun named(name: String, kind: String) = when {
        name.isEmpty() -> kind
        name == LEVEL -> "$kind level"
        kind == "skill" -> name
        else -> "$name ${kind.substringAfterLast(' ')}"
    }

    private fun steps(text: String) = text.replace(ARROW, " > ").replace(BRACKETS, "")

    companion object {
        private const val SOON = 1000L
        private const val INDENT = "  "
        private const val CENTERED = "      "
        private const val REWARDS = "REWARDS"
        private const val LEVEL = "Level"
        private const val WHITE = 'f'
        private const val LAST = ", the last one"
        private val TITLE by HypixelValues.pattern("chat.level_title")
        private val SMALL by HypixelValues.pattern("chat.level_small")
        private val STEP by HypixelValues.pattern("chat.level_step")
        private val SLAYER by HypixelValues.pattern("chat.level_slayer")
        private val GAIN by HypixelValues.pattern("chat.level_gain")
        private val CHANCE by HypixelValues.pattern("chat.level_chance")
        private val DIVIDER = Regex("^▬{20,}$")
        private val ICON = Regex(" ?[\\uE000-\\uF8FF] ?")
        private val ARROW = Regex(" ?[➜➡] ?")

        /** Gray and white say nothing about a stat. */
        private const val COLORS = "1234569abcde"
        private val BRACKETS = Regex("[\\[\\]]")

        /** The last level of the ladder [name] below this [title]; null when nothing tells it. */
        private fun known(title: String, name: String) = when (title) {
            "GARDEN MILESTONE" -> TrueLevels.steps(name)?.most
            "ATTRIBUTE LEVEL UP" -> TrueLevels.steps("Attribute")?.most
            "BESTIARY" -> SkyItems.catalog?.bestiary?.get(name)
            else -> null
        }
    }
}
