package dev.omega24.geode.data

import com.google.gson.JsonObject

/** What each star of an item takes: essence, and for the higher ones coins and other items too. */
class StarCosts private constructor(private val each: List<List<Amount>>) {
    fun recipes(id: String) = each.mapIndexed { i, cost ->
        val star = "Star ${i + 1}"
        val note = listOf("$star of ${each.size}", Catalog.coins(cost)).filter(String::isNotEmpty)
        Recipe(
            Recipe.RecipeKind.STARS,
            listOf(Amount(id)) + cost,
            listOf(Amount(id, note = "§7$star")),
            note = note.joinToString("  "),
        )
    }

    companion object {
        /** `{"type": "Wither", "1": 150, "2": 300, "items": {"2": ["SKYBLOCK_COIN:10000"]}}` */
        fun read(json: JsonObject): StarCosts {
            val essence = "ESSENCE_${json["type"].asString.uppercase()}"
            val more = json.getAsJsonObject("items")
            return StarCosts(
                generateSequence(1) { it + 1 }
                    .takeWhile { json.has("$it") }
                    .map { star ->
                        val others = more?.getAsJsonArray("$star")?.mapNotNull { Catalog.amount(it.asString) }
                        listOf(Amount(essence, json["$star"].asLong)) + others.orEmpty()
                    }.toList(),
            )
        }
    }
}
