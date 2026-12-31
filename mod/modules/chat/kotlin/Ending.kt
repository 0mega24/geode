package dev.omega24.geode.module.chat

import dev.omega24.geode.core.Dates
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.hud.About
import dev.omega24.geode.hud.ChatLine
import dev.omega24.geode.hud.Thing

/**
 * The block at the end of an event as one line: a head `... ENDED!`, what kind of event it was, how it went, and below
 * `Rewards` a line with a `+` for each thing. Its lines are held back until all are there; a block with another form
 * is given back whole.
 */
class Ending(private val now: () -> Long = Dates::now) {
    private var name = ""
    private val lines = ArrayList<String>()
    private val rewards = ArrayList<Thing?>()
    private var hasRewards = false
    private var isOpen = false
    private var last = 0L

    /** Null when the line is not a part of such a block. */
    fun read(coded: String): Compact.Result? {
        val plain = coded.replace(CODE, "")
        if (now() - last > SOON) isOpen = false
        val head = HEAD.find(plain)?.groupValues?.get(1)
        if (head != null && lines.isEmpty()) {
            isOpen = true
            name = head.lowercase().replaceFirstChar(Char::uppercase)
        } else if (!isOpen) {
            return null
        } else if (DIVIDER in plain) {
            return end()
        } else if (plain.isNotBlank() && !plain.startsWith(CENTERED)) {
            isOpen = false
            return null
        }
        last = now()
        add(coded, plain.trim())
        return Compact.Hold
    }

    private fun add(coded: String, line: String) {
        lines += line
        if (line == REWARDS) {
            hasRewards = true
        } else if (line.startsWith("+") || (hasRewards && line.isNotEmpty())) {
            // A thing above the heading, or a line below it that is none, is a form that nobody knows.
            rewards += if (hasRewards && line.startsWith("+")) Thing.read(coded) else null
        }
    }

    /** The block that ended without a divider; null when there is none. */
    fun late(isOver: Boolean = false): Compact.End? {
        if (isOver || now() - last > SOON) isOpen = false
        return if (lines.isEmpty() || isOpen) null else end()
    }

    private fun end(): Compact.End {
        val isKnown = lines.getOrNull(1).orEmpty().endsWith(" Event") && null !in rewards
        val line = ChatLine(About.EVENT, "$name over", rewards.filterNotNull())
        lines.clear()
        rewards.clear()
        hasRewards = false
        isOpen = false
        return Compact.End(line.takeIf { isKnown })
    }

    private companion object {
        const val SOON = 1000L
        const val CENTERED = "   "
        const val REWARDS = "Rewards"
        val CODE = Regex("§.")
        val HEAD by HypixelValues.pattern("chat.ended")
        val DIVIDER = Regex("^▬{20,}$")
    }
}
