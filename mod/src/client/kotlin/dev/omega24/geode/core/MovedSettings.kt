package dev.omega24.geode.core

import com.google.gson.JsonObject

/** A step that carries what the player set in an older version over to the settings of today. */
fun interface MovedSettings {
    /** Changes [settings]; false when nothing old is there. */
    fun move(settings: JsonObject): Boolean

    companion object {
        val ALL = listOf(
            RowsOfSwitches.BOARD,
            SplitSetting("outline.tools", listOf("outline.pickobulus", "outline.logs", "outline.wands")),
            KeptOn("recorder"),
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
