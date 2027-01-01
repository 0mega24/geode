package dev.omega24.geode.core

import com.google.gson.JsonObject

/** For each setting, what its values were called before and what they are called now. */
class RenamedValues(val names: Map<String, Map<String, String>>) : MovedSettings {
    override fun move(settings: JsonObject): Boolean {
        val new = settings.entrySet().mapNotNull { (key, value) ->
            val name = names[key.substringBefore('@')]?.get(value.takeIf { it.isJsonPrimitive }?.asString)
            name?.let { key to it }
        }
        for ((key, name) in new) settings.addProperty(key, name)
        return new.isNotEmpty()
    }

    companion object {
        private val LEVEL = mapOf("true" to "134", "false" to "100")

        val ALL = RenamedValues(
            mapOf(
                "alerts.titles" to mapOf("normal" to VANILLA),
                "bars.style" to mapOf("game" to VANILLA),
                "chat.split" to mapOf("lines" to "tabs"),
                "gamehud.cross" to mapOf("as in the game" to VANILLA),
                "gamehud.crossColor" to mapOf("as in the game" to VANILLA),
                "gamehud.level" to mapOf("as in the game" to VANILLA),
                "hand.hit" to mapOf("game" to VANILLA),
                "highlights.body" to mapOf("own" to VANILLA),
                "light.time" to mapOf("real" to VANILLA),
                "menu.edit" to mapOf("chest" to VANILLA),
                "menu.inventory" to mapOf("game" to VANILLA),
                "menu.petLevel" to LEVEL,
                "menu.pets" to mapOf("chest" to VANILLA),
                "menu.size" to mapOf("game" to VANILLA),
                "menu.skyLook" to mapOf("chest" to VANILLA),
                "tooltips.petLevel" to LEVEL,
                "tooltips.shines" to mapOf("true" to "mythic", "false" to "off"),
            ),
        )
    }
}
