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
        )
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
