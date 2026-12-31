package dev.omega24.geode.module.tooltips

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.log

object OldSettings {
    /**
     * What you had set before, in the settings of today; null when nothing of it is there. First came one switch
     * for the short card, then one list of words for all that waits for Alt; now each section has a setting.
     */
    fun carry(all: JsonObject): JsonObject? {
        val new = all.deepCopy()

        fun put(name: String, value: String) = new.add("tooltips.$name", JsonPrimitive(value))

        fun text(value: JsonElement?) = value?.takeIf { it.isJsonPrimitive }?.asString

        fun take(name: String) = text(new.remove("tooltips.$name"))
        val size = text(new["tooltips.size"])
        if ("$size%" in Options.PERCENTS) put("size", "$size%")
        if (text(new["tooltips.layout"]) == "game") put("layout", "list")
        if (text(new["tooltips.rarity"]) == "bar") put("rarity", "border")
        when (text(new["tooltips.scroll"])) {
            "true" -> new.remove("tooltips.scroll")
            "false" -> put("scroll", "off")
        }
        for ((old, name) in listOf("menu.shift" to "tooltips.wornSet", "menu.where" to "tooltips.where")) {
            val value = new.remove(old) ?: continue
            if (Kind.Switch.parse(text(value).orEmpty()) != null) {
                new.add(name, value)
            } else {
                log.warn("{} has a value that does not fit and is not carried over: {}", old, value)
            }
        }
        for ((old, names) in SPLIT) {
            if (take(old) == "false") names.forEach { new.add("tooltips.$it", JsonPrimitive(false)) }
        }
        when (text(new["tooltips.date"])) {
            "true" -> new.remove("tooltips.date")
            "false" -> put("date", When.NEVER.title)
        }
        val isLong = take("compact") == "false"
        if (isLong && !new.has("tooltips.partTexts")) new.add("tooltips.partTexts", JsonPrimitive(true))
        val hidden = take("hidden") ?: "".takeIf { isLong } ?: return new.takeIf { it != all }
        val words = hidden.split(',').map(String::trim)
        for (word in WAITED.filter { it !in words && !new.has("tooltips.$it") }) put(word, When.ALWAYS.title)
        if ("rarity" !in words) new.add("tooltips.calm", JsonPrimitive(false))
        if ("enchants" !in words) new.add("tooltips.enchantTexts", JsonPrimitive(true))
        if ("brackets" !in words) put("layout", "list") // They always had the names beside them.
        return new
    }

    /** A switch became two. */
    private val SPLIT = mapOf(
        "items" to listOf("altItems", "partItems"),
        "missing" to listOf("missingEnchants", "missingBoosters"),
    )

    /** The words of that list that are settings today. */
    private val WAITED = listOf("tier", "help", "limit", "reforge", "soulbound", "date", "click")
}
