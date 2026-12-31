package dev.omega24.geode.core

import com.google.gson.JsonObject

/** Switches that are rows of the setting [list] now: one that was off takes its [rows] out of the [usual] ones. */
class RowsOfSwitches(
    private val list: String,
    private val usual: List<String>,
    private val rows: Map<String, List<String>>,
) {
    /** Changes [settings]; false when they have none of the switches. */
    fun move(settings: JsonObject): Boolean {
        val old = rows.keys.filter(settings::has)
        val off = old.filter { key ->
            val value = settings.remove(key)
            value.isJsonPrimitive && Kind.Switch.parse(value.asString) == false
        }
        if (off.isNotEmpty()) {
            val now = settings[list]?.asString?.split(", ") ?: usual
            settings.addProperty(list, (now - off.flatMap(rows::getValue).toSet()).joinToString())
        }
        return old.isNotEmpty()
    }

    companion object {
        /** The lines of the scoreboard, as they were when its switches became rows. */
        val BOARD = RowsOfSwitches(
            "scoreboard.order",
            "island, area, date, purse, bits, island info, powder, commissions, quests, island sections".split(", "),
            mapOf(
                "scoreboard.info" to listOf("island info"),
                "scoreboard.powder" to listOf("powder"),
                "scoreboard.commissions" to listOf("commissions"),
                "scoreboard.quests" to listOf("purse", "bits", "quests"),
                "scoreboard.blocks" to listOf("island sections"),
            ),
        )
    }
}
