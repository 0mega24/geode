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

    /** Each island has a list of its families, and some have parts with a list of their own. */
    fun bestiary(json: JsonObject): Set<String> = json
        .entrySet()
        .map { it.value }
        .filterIsInstance<JsonObject>()
        .flatMapTo(LinkedHashSet()) { part ->
            val own = part.getAsJsonArray("mobs")?.map { it.asJsonObject["name"].asString.plain }.orEmpty()
            own + bestiary(part)
        }
}
