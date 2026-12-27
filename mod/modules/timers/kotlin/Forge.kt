package dev.omega24.geode.module.timers

import dev.omega24.geode.game.Due
import dev.omega24.geode.game.Times

/**
 * The forges as the tab list shows them: ` 3) Refined Mithril: 3h`. Only the hours are told, so each look
 * makes the time closer: it is never before the text says so, and never later than an earlier look allowed.
 */
object Forge {
    const val KIND = "forge"
    private val SLOT = Regex("""^\s*(\d)\) (.+): (.+?)\s*$""")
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
        val least = now + (Times.read(left) ?: return@mapNotNull null)
        val most = least + Times.step(left)
        // The game is up to a second late with its text, so a little disagreement is no new item.
        val at = before?.at?.takeIf { it in least - SLACK..most + SLACK }?.coerceAtMost(most) ?: most
        if (before != null && before.at == at) before else Due(id, name, at, COMMAND)
    }

    private const val COMMAND = "/warp forge"
    private const val SLACK = 5000L
}
