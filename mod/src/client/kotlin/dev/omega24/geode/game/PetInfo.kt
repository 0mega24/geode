package dev.omega24.geode.game

import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import dev.omega24.geode.core.JoinedSetting
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Settings
import dev.omega24.geode.core.log
import dev.omega24.geode.data.PetLevels
import net.minecraft.nbt.CompoundTag

/** What the hidden [data] of a pet says. The same number stands wherever its level does, so all read it here. */
class PetInfo(private val data: CompoundTag) {
    fun text(key: String) = try {
        val pet = JsonParser.parseString(data.getStringOr("petInfo", "{}")) as? JsonObject
        pet
            ?.get(key)
            ?.takeIf { it.isJsonPrimitive }
            ?.asString
            .orEmpty()
    } catch (e: JsonParseException) {
        log.warn("The pet does not say what it is: {}", e.message)
        ""
    }

    /**
     * What it can do is of the rarity that you see, which an item on the pet may have made higher: the last colour of
     * its [name]. A pet does not write its rarity in every menu.
     */
    fun rarity(
        name: String,
    ) = CODE.findAll(name).lastOrNull()?.let { last -> Rarity.entries.find { it.code == last.value } }
        ?: Rarity.entries.find { it.name == text("tier") }

    /** Null for a pet that is not past its highest level. */
    fun past(levels: PetLevels?, rarity: Rarity): PetLevels.Past? =
        levels?.past(text("type"), rarity, text("exp").toDoubleOrNull() ?: return null)

    companion object {
        private val CODE = Regex("§[0-9a-f]")
        const val TRUE = "134"
        const val REST = "100 +34"
        const val BOTH = "100 (134)"
        const val WRITTEN = "100"

        /** How a level past the highest one is shown: the choices are what a pet of level 134 has. It was a switch. */
        val LEVEL = Kind.Choice(
            listOf(TRUE, REST, BOTH, WRITTEN),
            old = mapOf("true" to TRUE, "on" to TRUE, "false" to WRITTEN, "off" to WRITTEN),
            names =
                mapOf(TRUE to "True level", REST to "100 + extra", BOTH to "100 (true)", WRITTEN to "SkyBlock level"),
        )

        private const val EVERYWHERE = "menu.petLevel"
        private const val TOOLTIPS = "tooltips.petLevel"

        /** The tooltips had a setting of their own. */
        val JOINED = JoinedSetting(EVERYWHERE, TOOLTIPS, LEVEL, TRUE)

        /** The way in menus and on the HUD, also while the menus of Geode are off. */
        fun menuWay(settings: Settings) = settings.chosen(EVERYWHERE, LEVEL) ?: TRUE

        /** Whether the player wants another way in tooltips than in menus. */
        fun hasOwn(settings: Settings) = settings.chosen(TOOLTIPS, LEVEL) != null

        /** The way in tooltips: that of the menus, also while those are off, if they have none of their own. */
        fun tooltipWay(settings: Settings) =
            settings.chosen(TOOLTIPS, LEVEL) ?: menuWay(settings)

        /** The level that the game has [written], with the [real] one beside it or in its place as [how] says. */
        fun level(written: String, real: Int?, how: String): String {
            val rest = (real ?: return written) - (written.toIntOrNull() ?: return written)
            return when {
                rest <= 0 -> written
                how == TRUE -> "$real"
                how == REST -> "$written +$rest"
                how == BOTH -> "$written ($real)"
                else -> written
            }
        }
    }
}
