package dev.omega24.geode.module.souls

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import dev.omega24.geode.game.Location
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.Routes

/**
 * Which souls you have, for each profile: the places of those that you clicked, by the map of their island, and how many
 * the guide of Hypixel says. The guide also counts those from before Geode, but not where they are.
 */
class SoulCounts(private val file: ProfileFile = ProfileFile("souls.json")) {
    /** How many of [all] you have on [island], and how many of those have no known place. */
    data class Count(val island: String, val have: Int, val all: Int, val unknown: Int)

    private val told get() = file.part(GUIDE)

    /** Without the guide souls from before Geode are missing here, and nothing could say so. */
    val isGuideSeen get() = told.size() > 0 || file.json.keySet().any { isComplete(it) }

    /** On all islands; null until the guide said it. */
    val sum: Long? get() = told.entrySet().ifEmpty { null }?.sumOf { it.value.asLong }

    fun of(map: String): Set<String> = (file.json[map] as? JsonArray)?.map { it.asString }?.toSet().orEmpty()

    fun isComplete(map: String) = ALL in of(map)

    fun save(map: String, keys: Set<String>) {
        if (keys == of(map)) return
        file.change { add(map, JsonArray().apply { keys.forEach(::add) }) }
    }

    /** One that you click for the first time is not in the count of the guide yet. */
    fun take(map: String, key: String, isNew: Boolean) {
        save(map, of(map) + key)
        val island = if (map in TUNNELS) MINES else map
        val count = told[island]?.asInt ?: return
        if (isNew) tell(island, count + 1)
    }

    /** What the guide says of an [island]: [count] of [most]. */
    fun read(island: String, count: Int, most: Int) {
        val map = Routes.fileOf(Location(island)) ?: return
        if (count == most) maps(map).forEach { save(it, of(it) + ALL) }
        if (told[map]?.asInt != count) tell(map, count)
    }

    private fun tell(map: String, count: Int) = file.change { add(GUIDE, told.apply { addProperty(map, count) }) }

    /** How many of [all] you have on the [map] that you are on; null until the guide said what you had before. */
    fun here(
        map: String,
        all: Int,
    ): String? = told[map]?.takeIf { map != MINES }?.let { "${minOf(it.asInt, all)}/$all" }

    fun forget(map: String) = file.change {
        remove(map)
        (get(GUIDE) as? JsonObject)?.remove(map)
    }

    /** [all] has how many souls each map has. The guide counts the tunnels with the Dwarven Mines. */
    fun counts(all: Map<String, Int>) = Routes.MAPS.entries.distinctBy { it.value }.mapNotNull { (name, map) ->
        val maps = maps(map)
        val most = maps.sumOf { all[it] ?: 0 }
        if (most == 0) return@mapNotNull null
        val known = maps.sumOf { if (isComplete(it)) all[it] ?: 0 else of(it).size }
        val have = maxOf(known, told[map]?.asInt ?: 0).coerceAtMost(most)
        Count(name, have, most, have - known)
    }

    companion object {
        /** Stands among the places of a map on which none is missing. */
        const val ALL = "all"
        private const val GUIDE = "guide"
        private const val MINES = "dwarven_mines"
        private val TUNNELS = listOf("glacite_tunnels")

        private fun maps(map: String) = if (map == MINES) listOf(map) + TUNNELS else listOf(map)
    }
}
