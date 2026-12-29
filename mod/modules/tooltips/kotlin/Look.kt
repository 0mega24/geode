package dev.omega24.geode.module.tooltips

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.log

/** How a card looks. Each part of it is a setting too, and a design is a set of them that go together. */
class Look(
    val stats: String,
    val rarity: String,
    val scroll: String,
    /** In percent of the size of the menus, or [AUTO]. */
    val sizes: Map<Size, Int>,
) {
    companion object {
        /** A setting with this value takes what the design has. */
        const val DESIGN = "design"

        /** The size of the enchants follows from how many there are. */
        const val AUTO = 0
        const val SOFT_BAR = "soft bar"
        const val NAMED = "with names"
        const val NUMBERS = "numbers"
        const val RIGHT = "right"
        val BRACKETS = listOf(NAMED, When.ALT.title, When.NEVER.title)
        val STATS = listOf("columns", "icons", "large", "list")
        val RARITY = listOf("border", "gradient", "bar", "off")
        val LINE = listOf("dots", "tapered", "bar", "off")
        val SCROLL = listOf(SOFT_BAR, "bar", "fade", "pages", "off")

        private fun sizes(name: Int, stats: Int, enchants: Int, text: Int) =
            mapOf(Size.NAME to name, Size.STATS to stats, Size.ENCHANTS to enchants, Size.TEXT to text)

        val DESIGNS = linkedMapOf(
            "geode" to Look("icons", "border", SOFT_BAR, sizes(85, 70, AUTO, 50)),
            "table" to Look("columns", "border", "bar", sizes(70, 70, 50, 50)),
            "icons" to Look("icons", "gradient", "fade", sizes(85, 70, 70, 50)),
            "large" to Look("large", "bar", "pages", sizes(85, 50, 50, 50)),
        )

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
            if ("$size%" in PERCENTS) put("size", "$size%")
            if (text(new["tooltips.layout"]) == "game") put("layout", "list")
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
            // A switch became two.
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
            // They always had the names beside them.
            if ("brackets" !in words) put("layout", "list")
            return new
        }

        /** How large a text can be. */
        val PERCENTS = (100 downTo 50 step 5).map { "$it%" }

        private val SPLIT = mapOf(
            "items" to listOf("altItems", "partItems"),
            "missing" to listOf("missingEnchants", "missingBoosters"),
        )

        /** The words of that list that are settings today. */
        private val WAITED = listOf("tier", "help", "limit", "reforge", "soulbound", "date", "click")
    }
}
