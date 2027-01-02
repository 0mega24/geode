package dev.omega24.geode.data

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import dev.omega24.geode.core.plain

/** The parts of the item data that only name things. */
object NameLists {
    fun museum(json: JsonObject): Set<String> {
        val sets = json.getAsJsonObject("sets_to_items") ?: return emptySet()
        val all = json
            .getAsJsonObject("items")
            .entrySet()
            .flatMap { it.value.asJsonArray }
            .map { it.asString }
        return all.flatMapTo(HashSet()) { sets.getAsJsonArray(it)?.map(JsonElement::getAsString) ?: listOf(it) }
    }

    /** See [Catalog.bestiary]. Some families of two islands have one name, and the chat does not say which it means. */
    fun bestiary(json: JsonObject): Map<String, Int?> = families(json)
        .groupBy({ it["name"].asString.plain }) { most(it, json) }
        .mapValues { (_, most) -> most.distinct().singleOrNull() }

    /** Each island has a list of its families, and some have parts with a list of their own. */
    private fun families(json: JsonObject): List<JsonObject> = json
        .entrySet()
        .map { it.value }
        .filterIsInstance<JsonObject>()
        .flatMap { part -> part.getAsJsonArray("mobs")?.map { it.asJsonObject }.orEmpty() + families(part) }

    /** It goes up at each step of its bracket until the one that is its cap. */
    private fun most(family: JsonObject, all: JsonObject): Int? {
        val sets = family["bracketType"]?.let { all.getAsJsonObject("bracketSets")?.getAsJsonObject(it.asString) }
        val steps = (sets ?: all.getAsJsonObject("brackets"))?.longs(family["bracket"]?.asString ?: return null)
        val at = steps.orEmpty().indexOf(family["cap"]?.asLong ?: return null)
        return if (at < 0) null else at + 1
    }
}
