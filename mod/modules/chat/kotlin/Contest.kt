package dev.omega24.geode.module.chat

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.hud.About
import dev.omega24.geode.hud.ChatLine
import dev.omega24.geode.hud.Thing

/**
 * What you get for the contests of Jacob that you claim at once, as one line: a head, a line for each contest, and below
 * `REWARDS` one for each thing. Its form is from CompactJacobClaim of SkyHanni (LGPL-2.1). It has no line at its end, so
 * it is over when no more comes. A block with another form is given back whole.
 */
class Contest(private val now: () -> Long = Dates::now) {
    private val rewards = ArrayList<Thing?>()
    private var contests = 0
    private var isOpen = false
    private var last = 0L

    /** Null when the line is not a part of such a block. */
    fun read(coded: String): Compact.Result? {
        val plain = coded.plain
        when {
            HEAD.matches(plain) -> isOpen = true
            !isOpen || now() - last > SOON -> return null
            ONE.matches(plain) -> contests++
            REWARDS.matches(plain) -> Unit
            plain.startsWith(THING) -> rewards += Thing.read(coded)
            else -> return null
        }
        last = now()
        return Compact.Hold
    }

    /** All of it, when nothing more came for a moment; null when there is none. */
    fun late(isOver: Boolean = false): Compact.End? {
        if (!isOpen || (!isOver && now() - last <= SOON)) return null
        val isKnown = rewards.isNotEmpty() && null !in rewards
        val line = ChatLine(About.EVENT, "Contest rewards", rewards.filterNotNull(), times = maxOf(1, contests))
        rewards.clear()
        contests = 0
        isOpen = false
        return Compact.End(line.takeIf { isKnown })
    }

    private companion object {
        const val SOON = 300L
        const val THING = "    "
        val HEAD by HypixelValues.pattern("chat.contest_claimed")
        val ONE by HypixelValues.pattern("chat.contest_day")
        val REWARDS by HypixelValues.pattern("chat.chest_rewards")
    }
}

/** A catch in the Critter Safari, of yours or shared, by the shards that it gave. After CompactSafariFeature of Noba (zlib). */
object Safari {
    private val CAPTURE by HypixelValues.pattern("chat.capture")
    private val SHARE by HypixelValues.pattern("chat.capture_share")
    private const val FEATHER = "Rainbow Feather"

    fun read(plain: String, coded: String): ChatLine? {
        val own = CAPTURE.find(plain)
        val (count, shard, from) = (own ?: SHARE.find(plain) ?: return null).destructured
        val color = coded.substringBefore(shard).last().takeIf { it in "0123456789abcdef" } ?: 'f'
        val things = listOfNotNull(
            Thing(shard, color, count.toLongOrNull() ?: 1),
            Thing(FEATHER, '5').takeIf { FEATHER in plain },
        )
        val notes = if (from.isEmpty()) emptyList() else listOf("§7from $from")
        return ChatLine(About.REWARD, if (own != null) "Captured" else "Loot share", things, notes = notes)
    }
}
