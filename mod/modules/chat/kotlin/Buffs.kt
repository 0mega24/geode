package dev.omega24.geode.module.chat

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.hud.About
import dev.omega24.geode.hud.ChatLine
import dev.omega24.geode.hud.Thing

/**
 * The buffs of the day, which a perk of a skill tree gives: Sky Mall and Lottery. They only count on islands of that
 * skill. The idea is from SkyMallFilter of Skyblocker (LGPL-3.0).
 */
class Buffs {
    private enum class Skill(perk: String, island: String) {
        MINING("chat.mining_buff", "islands.mining"),
        FORAGING("chat.foraging_buff", "islands.foraging"),
        ;

        val perk by HypixelValues.pattern(perk)
        val island by HypixelValues.pattern(island)
    }

    /** What waits for you to come to an island where it counts, by its perk. */
    private val waiting = LinkedHashMap<String, String>()
    private var perk = "Buff"

    /** The name of the perk comes first, and the buff itself in the next message. */
    fun changed(perk: String) {
        this.perk = perk
        waiting -= perk
    }

    /** Whether the buff of the perk that was named last counts on [island]. One that nobody knows counts everywhere. */
    fun counts(island: String) = counts(perk, island)

    fun line(buff: String) = line(perk, buff)

    fun wait(buff: String) {
        waiting[perk] = buff
    }

    /** What you should know now that you are here. */
    fun arrived(island: String): List<ChatLine> {
        val here = waiting.filterKeys { counts(it, island) }
        waiting -= here.keys
        return here.map { (perk, buff) -> line(perk, buff) }
    }

    private fun counts(perk: String, island: String) =
        Skill.entries
            .firstOrNull { it.perk.matches(perk) }
            ?.island
            ?.matches(island) ?: true

    private fun line(perk: String, buff: String) = ChatLine(About.TODAY, perk, listOf(Thing(buff)))
}
