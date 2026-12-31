package dev.omega24.geode.module.timers

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Countdowns
import dev.omega24.geode.game.Due
import dev.omega24.geode.game.ScreenTextReader

/**
 * The effects besides the God Potion, from the tab list, the text below it and chat, as SkyHanni reads them
 * (LGPL-2.1, EffectApi and NonGodPotEffect). They stand still while you are away, so those of the last game do not count.
 */
object Effects {
    const val KIND = "effect"

    /** What chat says when you get one. It then has [minutes], or that much more if it [adds]. */
    private enum class Gain(val effect: String, val minutes: Int, val adds: Boolean = false) {
        POLAR_BEAR("Smoldering Polarization", 60, adds = true),
        GLOWY_TONIC("Mushed Glowy Tonic", 60),
        WISP_WATER("Wisp's Ice-Flavored Water", 5),
        KINGS_SCENT("King's Scent", 20),
        GREAT_SPOOK("Great Spook", 24 * 60),
        STINKY_CHEESE("Douce Pluie de Stinky Cheese", 60),
        HARBINGER("Harvest Harbinger", 25),
        REPELLENT("Pest Repellent", 60),
        ;

        val line by HypixelValues.pattern("timers.${name.lowercase()}")
    }

    private val LINE by HypixelValues.pattern("timers.effect")
    private val SCENT_GONE by HypixelValues.pattern("timers.scent_gone")
    private val CLEARED by HypixelValues.pattern("timers.effects_cleared")
    private val SECTIONS = setOf("Active Effects", "Salts")
    private const val MINUTE = 60_000L

    fun start(scope: Scope) = with(scope) {
        ScreenTextReader.tabRead.listen { tab ->
            put(tab.sections.filter { it.title in SECTIONS }.flatMap { it.lines })
        }
        Chats.heard.listen { message ->
            val line = message.plain
            gained(line, Dates.now(), Countdowns::find)?.let(Countdowns::put)
            if (SCENT_GONE in line) Countdowns.remove(id(Gain.KINGS_SCENT.effect))
            if (CLEARED in line) clear { true }
        }
    }

    fun put(lines: List<String>) = read(lines, Dates.now(), Countdowns::find).forEach(Countdowns::put)

    fun clear(which: (Due) -> Boolean) =
        Countdowns.all.filter { it.kind == KIND && which(it) }.forEach { Countdowns.remove(it.id) }

    /** The same one a little more exact is no news, but one that you took again is. */
    fun read(lines: List<String>, now: Long, old: (String) -> Due?): List<Due> = lines.mapNotNull { line ->
        val (name, left) = LINE.find(line.plain)?.destructured ?: return@mapNotNull null
        val before = old(id(name))
        val at = closer(before?.at, now, left) ?: return@mapNotNull null
        before?.takeIf { at < it.at + MINUTE }?.copy(at = at) ?: Due(id(name), name, at)
    }

    fun gained(line: String, now: Long, old: (String) -> Due?): Due? {
        val gain = Gain.entries.firstOrNull { it.line in line } ?: return null
        val from = old(id(gain.effect))?.at?.takeIf { gain.adds && it > now } ?: now
        return Due(id(gain.effect), gain.effect, from + gain.minutes * MINUTE)
    }

    private fun id(name: String) = "$KIND.${name.lowercase()}"
}
