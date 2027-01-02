package dev.omega24.geode.core

import com.google.gson.JsonObject

/** A step that carries what the player set in an older version over to the settings of today. */
fun interface MovedSettings {
    /** Changes [settings]; false when nothing old is there. */
    fun move(settings: JsonObject): Boolean

    companion object {
        val ALL = listOf(
            RenamedValues.ALL,
            RowsOfSwitches.BOARD,
            SplitSetting("outline.tools", listOf("outline.pickobulus", "outline.logs", "outline.wands")),
            SplitSetting("menu.numbers", listOf("theme.roman")),
            KeptOn("recorder"),
            FrontView,
            SwitchesOfRows(
                "scoreboard.behind",
                mapOf("chat" to "scoreboard.behindChat", "F3" to "scoreboard.behindF3"),
            ),
        )
    }
}

/**
 * [switch] is off at the start now. Whoever has settings from before keeps it on, or off when they turned it off. A
 * file with nothing but marks, as in a new pack, is of a new player: nothing is written for them until they set
 * something, and then the mark goes along.
 */
class KeptOn(private val switch: String) : MovedSettings {
    private val mark = "$MARK$switch"

    override fun move(settings: JsonObject): Boolean {
        if (settings.has(mark)) return false
        val isNew = settings.keySet().all { it.startsWith(MARK) }
        if (!isNew && !settings.has(switch)) settings.addProperty(switch, true)
        settings.addProperty(mark, true)
        return !isNew
    }

    private companion object {
        const val MARK = "defaults."
    }
}

/**
 * With the module `light` on, F5 left the front view out unless `light.front` was on. Whoever had it that way keeps it
 * with the switch of today, which brings the front view back with Shift.
 */
object FrontView : MovedSettings {
    private const val MARK = "defaults.zoom.front"
    private const val OLD = "light.front"

    private fun JsonObject.isOn(key: String) = get(key)?.takeIf { it.isJsonPrimitive }?.asBoolean == true

    override fun move(settings: JsonObject): Boolean {
        if (settings.has(MARK)) return false
        val isLeftOut = settings.isOn("light") && !settings.isOn(OLD)
        val isOld = settings.remove(OLD) != null || isLeftOut
        if (isLeftOut) settings.addProperty("zoom.front", true)
        settings.addProperty(MARK, true)
        return isOld
    }
}

/**
 * [main] says what [extra] said for one place, both of [kind]. Whoever wanted another way there keeps [extra]: it has
 * a value in the file only then. [usual] is what [main] is without one.
 */
class JoinedSetting<T : Any>(
    private val main: String,
    private val extra: String,
    private val kind: Kind<T>,
    private val usual: T,
) : MovedSettings {
    override fun move(settings: JsonObject): Boolean {
        fun value(key: String) = settings[key]?.takeIf { it.isJsonPrimitive }?.let { kind.parse(it.asString) }
        val own = value(extra)
        if (!settings.has(extra) || (own != null && own != (value(main) ?: usual))) return false
        settings.remove(extra)
        return true
    }
}

/** Each row of the list [old] is a switch of its own now; [switches] has the key of it. */
class SwitchesOfRows(private val old: String, private val switches: Map<String, String>) : MovedSettings {
    override fun move(settings: JsonObject): Boolean {
        val rows = settings.remove(old) ?: return false
        val on = rows
            .takeIf { it.isJsonPrimitive }
            ?.asString
            .orEmpty()
            .split(',')
            .map(String::trim)
        for ((row, key) in switches) {
            if (!settings.has(key) && on.any { it.equals(row, ignoreCase = true) }) settings.addProperty(key, true)
        }
        return true
    }
}

/** What was the one setting [old] is all of [new] now: each starts with what [old] had, also for one island. */
class SplitSetting(private val old: String, private val new: List<String>) : MovedSettings {
    override fun move(settings: JsonObject): Boolean {
        val found = settings.keySet().filter { it.substringBefore('@') == old }
        for (key in found) {
            val value = settings.remove(key)
            val names = new.map { it + key.removePrefix(old) }
            names.filterNot(settings::has).forEach { settings.add(it, value) }
        }
        return found.isNotEmpty()
    }
}
