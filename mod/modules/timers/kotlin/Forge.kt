package dev.omega24.geode.module.timers

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Due
import dev.omega24.geode.game.Times

/**
 * The forges as the tab list shows them: ` 3) Refined Mithril: 3h`. Only the hours are told, so each look
 * makes the time closer: it is never before the text says so, and never later than an earlier look allowed.
 */
object Forge {
    const val KIND = "forge"
    private val SLOT by HypixelValues.pattern("tab_list.forge")
    private val CODE = Regex("§.")

    /** What the list should hold after this look; slots that are not here are empty. */
    fun read(lines: List<String>, now: Long, old: (String) -> Due?): List<Due> = lines.mapNotNull { line ->
        val (slot, name, left) = SLOT.matchEntire(line.replace(CODE, ""))?.destructured ?: return@mapNotNull null
        val id = "$KIND.$slot"
        val before = old(id)?.takeIf { it.name == name }
        if (left == "Ready!") {
            // One that was ready before we ever saw it is no news.
            return@mapNotNull when {
                before == null -> Due(id, name, now, COMMAND, isTold = true)
                before.isTold || before.at <= now -> before
                else -> before.copy(at = now)
            }
        }
        val at = closer(before?.at, now, left) ?: return@mapNotNull null
        if (before != null && before.at == at) before else Due(id, name, at, COMMAND)
    }

    private const val COMMAND = "/warp forge"
}

/** The end of what has [left], such as `3h`, as near as the looks so far can tell. [before] is the last answer. */
fun closer(before: Long?, now: Long, left: String): Long? {
    val least = now + (Times.read(left) ?: return null)
    val most = least + Times.step(left)
    // The game is up to a second late with its text, so a little disagreement is nothing new.
    return before?.takeIf { it in least - SLACK..most + SLACK }?.coerceAtMost(most) ?: most
}

private const val SLACK = 5000L
