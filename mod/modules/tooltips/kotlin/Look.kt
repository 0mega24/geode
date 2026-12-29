package dev.omega24.geode.module.tooltips

import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive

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
         * What you had set before the designs, in the settings of today; null when nothing of it is there. The parts of
         * `compact` are now a list.
         */
        fun carry(all: JsonObject): JsonObject? {
            val new = all.deepCopy()
            val size = new["tooltips.size"]?.asString
            if (size != null && !size.endsWith("%") && size != DESIGN) new.add("tooltips.size", JsonPrimitive("$size%"))
            if (new["tooltips.layout"]?.asString == "game") new.add("tooltips.layout", JsonPrimitive("list"))
            if (new.remove("tooltips.compact")?.asString == "false") new.add("tooltips.hidden", JsonPrimitive(""))
            when (new["tooltips.scroll"]?.asString) {
                "true" -> new.remove("tooltips.scroll")
                "false" -> new.add("tooltips.scroll", JsonPrimitive("off"))
            }
            for ((old, name) in listOf("menu.shift" to "tooltips.wornSet", "menu.where" to "tooltips.where")) {
                new.remove(old)?.let { new.add(name, it) }
            }
            return new.takeIf { it != all }
        }
    }
}
