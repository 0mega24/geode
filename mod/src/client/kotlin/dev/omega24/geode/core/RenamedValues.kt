package dev.omega24.geode.core

import com.google.gson.JsonObject

/**
 * For each setting, what its values were called before and what they are called now. A key without a dot is a look,
 * which each part of the HUD has: `scoreboard.values`, and `theme.listValues` for all lists.
 */
class RenamedValues(val names: Map<String, Map<String, String>>) : MovedSettings {
    override fun move(settings: JsonObject): Boolean {
        val new = settings.entrySet().mapNotNull { (key, value) ->
            val name = of(key.substringBefore('@'))?.get(value.takeIf { it.isJsonPrimitive }?.asString)
            name?.let { key to it }
        }
        for ((key, name) in new) settings.addProperty(key, name)
        return new.isNotEmpty()
    }

    private fun of(key: String) = names[key]
        ?: names.entries
            .firstOrNull { (look) ->
                '.' !in look && (key.endsWith(".$look") || key.endsWith(look.replaceFirstChar(Char::uppercase)))
            }?.value

    companion object {
        private val LEVEL = mapOf("true" to "134", "false" to "100", "100 +34" to "100+34")

        val ALL = RenamedValues(
            mapOf(
                "alerts.titles" to mapOf("normal" to VANILLA),
                "barlook.fill" to
                    mapOf(
                        "from the left" to "from left",
                        "from the right" to "from right",
                        "from the middle" to "from middle",
                    ),
                "bars.style" to mapOf("game" to VANILLA),
                "bars.together" to mapOf("bar and number" to "each bar"),
                "chat.look" to mapOf("small picture" to "small icon"),
                "chat.ranks" to mapOf("colour" to "color"),
                "chat.split" to mapOf("lines" to "top", "tabs" to "top"),
                "chat.together" to mapOf("as it fits" to "auto", "a line each" to "separate"),
                "gamehud.cross" to mapOf("as in the game" to VANILLA),
                "gamehud.crossColor" to mapOf("as in the game" to VANILLA),
                "gamehud.level" to mapOf("as in the game" to VANILLA),
                "gamehud.pulse" to mapOf("color and shake" to "color, shake"),
                "hand.hit" to mapOf("game" to VANILLA),
                "highlights.blocks" to mapOf("color, others gray" to "others gray"),
                "highlights.body" to mapOf("own" to VANILLA),
                "light.time" to mapOf("real" to VANILLA),
                "menu.beside" to mapOf("jumps" to "shortcuts"),
                "menu.edit" to mapOf("chest" to VANILLA),
                "menu.inventory" to mapOf("game" to VANILLA),
                "menu.perks" to mapOf("mouse" to "hover"),
                "menu.petLevel" to LEVEL,
                "menu.pets" to mapOf("chest" to VANILLA),
                "menu.size" to mapOf("game" to VANILLA),
                "menu.skyLook" to mapOf("chest" to VANILLA),
                "paths.style" to mapOf("line with edge" to "outlined line"),
                "powder.view" to mapOf("hour" to "per hour"),
                "rates.view" to mapOf("hour" to "per hour", "minute" to "per minute"),
                "replay.style" to mapOf("dot and time" to "dot, time", "only when paused" to "when paused"),
                "scoreboard.amount" to mapOf("available / total" to "both"),
                "tooltips.petLevel" to LEVEL,
                "tooltips.shines" to mapOf("true" to "mythic", "false" to "off"),
                "tooltips.sources" to mapOf("shift" to "with Shift"),
                "values" to
                    mapOf(
                        "at the edge" to "at edge",
                        "behind the name" to "after name",
                        "before the name" to "before name",
                    ),
            ),
        )
    }
}
