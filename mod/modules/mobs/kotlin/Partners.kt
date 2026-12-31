package dev.omega24.geode.module.mobs

import com.google.gson.JsonArray
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.ProfileFile
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent

/** The others of your co-op. Hypixel names them each time that you join SkyBlock; the file is for the time before. */
class Partners(private val file: ProfileFile = ProfileFile("coop.json")) {
    private var readFrom: Any? = null

    var names = emptySet<String>()
        private set
        get() {
            // Another profile has another file, and so another object.
            if (readFrom !== file.json) {
                readFrom = file.json
                field = file.json
                    .getAsJsonArray("names")
                    ?.map { it.asString }
                    .orEmpty()
                    .toSet()
            }
            return field
        }

    fun read(message: Component) {
        val new = listed(message) ?: return
        if (new == names) return
        file.change { add("names", JsonArray().apply { new.forEach(::add) }) }
        names = new
    }

    companion object {
        private val PLAYING by HypixelValues.pattern("profile.playing_on")
        private val PARTNER by HypixelValues.pattern("profile.partner")

        /** They stand in the text that shows when you point at the line. Null for any other line. */
        fun listed(message: Component): Set<String>? {
            if (!PLAYING.containsMatchIn(message.string.replace(CODES, ""))) return null
            return message
                .toFlatList()
                .mapNotNull { (it.style.hoverEvent as? HoverEvent.ShowText)?.value()?.string }
                .distinct()
                .flatMap { it.lines() }
                .mapNotNull { PARTNER.find(it)?.groupValues?.get(1) }
                .toSet()
        }

        private val CODES = Regex("§.")
    }
}
