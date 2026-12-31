package dev.omega24.geode.module.glacite

import com.google.gson.JsonObject
import dev.omega24.geode.core.grouped
import dev.omega24.geode.core.plain
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.Times
import dev.omega24.geode.hud.Thing

/**
 * Your mineshafts and corpses on this profile: how many of each kind and what they gave. After MineshaftDetection,
 * CorpseLoot and CorpseTracker of SkyHanni (LGPL-2.1), without coins.
 */
class Book {
    private val file = ProfileFile("mineshafts.json")
    private var corpse: Corpse? = null

    /** How long since the last mineshaft; null before the first one. */
    fun since(now: Long) = file.json["at"]?.asLong?.let { now - it }

    /** Tells how many you entered since the last one of this kind. */
    fun enter(shaft: String, now: Long): String {
        val name = shaft.plain
        val all = (file.json["entered"]?.asInt ?: 0) + 1
        val last = part("shafts")[name]?.asJsonObject
        file.change {
            addProperty("entered", all)
            addProperty("at", now)
            val new = JsonObject()
            new.addProperty("count", (last?.get("count")?.asInt ?: 0) + 1)
            new.addProperty("last", all)
            new.addProperty("at", now)
            add("shafts", part("shafts").apply { add(name, new) })
        }
        if (last == null) return "§7your first one"
        return "§7the last one was ${all - last["last"].asInt} ago, ${Times.write(now - last["at"].asLong)}"
    }

    /** Returns the corpse that [plain] says you opened; [coded] is the same line with its colours. */
    fun read(plain: String, coded: String): Corpse? {
        val opened = LOOT.find(plain)?.let { Corpse.of(it.groupValues[1]) }
        if (opened != null) {
            corpse = opened
            raise("corpses", opened.title, 1)
            return opened
        }
        if (KEY_SAVED in plain) raise("keys", "saved", 1)
        if (corpse == null) return null
        if (DIVIDER in plain) corpse = null
        coded.takeIf { THING in plain }?.let(Thing::read)?.let { raise("loot", it.key, it.count) }
        return null
    }

    /** A block that a world change cut in two. */
    fun close() {
        corpse = null
    }

    fun list(): String {
        val shafts = part("shafts").entrySet().map { it.key to it.value.asJsonObject["count"].asLong }
        val keys = part("keys")["saved"]?.asLong
        return listOfNotNull(
            line("Mineshafts", shafts),
            line("Corpses", numbers("corpses")),
            keys?.let { "§eKeys saved by Resourceful: §7$it" },
            line("Loot", numbers("loot")),
        ).joinToString("\n").ifEmpty { "§7No mineshaft and no corpse yet" }
    }

    private fun line(title: String, all: List<Pair<String, Long>>) = all
        .takeIf { it.isNotEmpty() }
        ?.sortedByDescending { it.second }
        ?.joinToString("§8, ", "§e$title: ") { (name, count) -> "§f$name §7${grouped(count)}" }

    private fun numbers(part: String) = part(part).entrySet().map { it.key to it.value.asLong }

    private fun part(name: String) = file.json[name]?.asJsonObject ?: JsonObject()

    private fun raise(part: String, name: String, by: Long) = file.change {
        add(part, part(part).apply { addProperty(name, (get(name)?.asLong ?: 0) + by) })
    }

    private companion object {
        val LOOT by HypixelValues.pattern("mining.corpse_loot")
        val KEY_SAVED by HypixelValues.pattern("mining.key_saved")
        val THING by HypixelValues.pattern("chat.chest_thing")
        val DIVIDER = Regex("^▬{20,}$")
    }
}
