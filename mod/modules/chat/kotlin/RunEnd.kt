package dev.omega24.geode.module.chat

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.roman
import dev.omega24.geode.hud.About
import dev.omega24.geode.hud.ChatLine
import dev.omega24.geode.hud.Thing

/** The block at the end of a dungeon as one line: floor, score, time and the XP. All of it shows when you point at it. */
class RunEnd(private val now: () -> Long = Dates::now) {
    private var name = ""
    private var score: MatchResult? = null
    private var time = ""
    private val rewards = ArrayList<Thing>()
    private var isOpen = false
    private var last = 0L

    /** A click on the line brings the same head again with more below it, and that one you want to see. */
    private var isTold = false

    /** Null when the line is not a part of it. */
    fun read(coded: String): Compact.Result? {
        val plain = coded.plain
        val head = HEAD.find(plain)
        if (!isOpen) {
            if (head == null || isTold) return null
            isOpen = true
            name = name(head)
        } else if (DIVIDER in plain) {
            return end()
        }
        last = now()
        SCORE.find(plain)?.let { score = it }
        TIME.find(plain)?.let { time = it.groupValues[1] }
        if (plain.trim().startsWith("+")) Thing.read(coded.trim().replace(BONUS, ""))?.let { rewards += it }
        return Compact.Hold
    }

    private fun name(head: MatchResult): String {
        val (master, floor) = head.destructured
        return (if (master.isEmpty()) "" else "Master ") + (if (roman(floor) == null) "Entrance" else "Floor $floor")
    }

    /** The block that ended without a divider; null when there is none. With [isOver] the next run may tell its end. */
    fun late(isOver: Boolean): Compact.End? {
        val end = if (isOpen && (isOver || now() - last > SOON)) end() else null
        if (isOver) isTold = false
        return end
    }

    private fun end(): Compact.End {
        val line = score?.destructured?.let { (points, letter, record) ->
            val isBest = record.isNotEmpty()
            ChatLine(
                if (isBest) About.RECORD else About.RUN,
                "$name §f$points $letter" + (if (time.isEmpty()) "" else " in $time") + if (isBest) BEST else "",
                rewards.toList(),
                notes = listOf("§bstats"),
            )
        }
        isTold = true
        isOpen = false
        score = null
        time = ""
        rewards.clear()
        return Compact.End(line)
    }

    private companion object {
        const val SOON = 1000L
        const val BEST = "§8, §dnew record"
        val HEAD by HypixelValues.pattern("counts.dungeon_end")
        val SCORE by HypixelValues.pattern("dungeon.over")
        val TIME by HypixelValues.pattern("dungeon.over_time")
        val BONUS by HypixelValues.pattern("dungeon.team_bonus")
        val DIVIDER = Regex("^▬{20,}$")
    }
}
