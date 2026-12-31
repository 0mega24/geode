package dev.omega24.geode.game

import com.google.gson.JsonParser
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.SafeFile
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.readCount
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.SkyItems
import net.minecraft.world.item.ItemStack
import java.nio.file.Path

/**
 * How much of each item is in your sacks. A sack that you open tells it exactly, and the `[Sacks]` lines in the chat
 * tell what changed since. The way to join the two is that of SkyblockAPI's SacksAPI (MIT).
 */
object Sacks {
    private val counts = LinkedHashMap<String, Long>()

    /** When a menu showed the item, so that a later line does not count it twice. */
    private val seen = HashMap<String, Long>()
    private var file: SafeFile? = null

    val all: Map<String, Long> get() = counts

    /** By its SkyBlock id. Null when no open sack or line has told about it. */
    fun count(id: String): Long? = counts[id]

    internal fun start(scope: Scope) = with(scope) {
        Chats.heard.listen { message ->
            MOVED.matchEntire(message.plain)?.let {
                val (count, name) = it.destructured
                val id = SkyItems.catalog?.idOf(name) ?: return@listen
                val moved = readCount(count) ?: return@listen
                counts.computeIfPresent(id) { _, old -> (old - moved).coerceAtLeast(0) }
                return@listen changed()
            }
            val gains = InventoryChanges.sacks(message.text)
            if (gains.isEmpty()) return@listen
            // The line sums up some seconds. What a menu showed in that time has most of it already.
            val span = LAST
                .find(message.plain)
                ?.groupValues
                ?.get(1)
                ?.toLong() ?: LONGEST
            val since = Dates.now() - span * 1000
            for (gain in gains) {
                val id = SkyItems.catalog?.idOf(gain.plainName) ?: continue
                if ((seen[id] ?: 0) < since) counts[id] = ((counts[id] ?: 0) + gain.count).coerceAtLeast(0)
            }
            changed()
        }
    }

    /** Asks Hypixel for [count] of it, as SkyHanni does (LGPL-2.1). Only while you press something. */
    fun pull(id: String, count: Long) = count > 0 && Chats.send("/gfs ${id.replace('-', ':')} $count")

    internal fun read(slots: List<ItemStack>) {
        val now = Dates.now()
        val new = slots.flatMap { amounts(SkyItems.id(it), it.lore) }.toMap()
        // Menus with recipes of sacks end with the same word.
        if (new.isEmpty()) return
        val isNew = new.any { (id, count) -> counts[id] != count }
        counts += new
        new.keys.forEach { seen[it] = now }
        if (isNew) changed()
    }

    /** `Stored: 5,362/20.2k`, and for gems one line for each quality, such as ` Rough: 12,480`. */
    fun amounts(id: String, lore: List<String>): List<Pair<String, Long>> {
        if (id.isEmpty()) return emptyList()
        val gem = GEM.matchEntire(id)?.groupValues?.get(1)
        if (gem != null) {
            val gems = lore.mapNotNull { QUALITY.find(it) }.mapNotNull {
                "${it.groupValues[1].uppercase()}_${gem}_GEM" to
                    (readCount(it.groupValues[2]) ?: return@mapNotNull null)
            }
            if (gems.isNotEmpty()) return gems
        }
        val stored = lore.firstNotNullOfOrNull { STORED.find(it) } ?: return emptyList()
        return listOfNotNull(readCount(stored.groupValues[1])?.let { id to it })
    }

    fun load(folder: Path) {
        if (file != null) counts.clear()
        val new = SafeFile(folder.resolve("sacks.json"))
        file = new
        val saved = new.read { text ->
            JsonParser
                .parseString(text)
                .asJsonObject
                .entrySet()
                .associate { it.key to it.value.asLong }
        }
        saved?.forEach(counts::putIfAbsent)
    }

    private fun changed() {
        save()
        StorageContents.changed.send(Unit)
    }

    fun save() {
        file?.write(counts.entries.joinToString(",\n", "{\n", "\n}\n") { (id, count) -> "  \"$id\": $count" })
    }

    private val MOVED by HypixelValues.pattern("sacks.moved")
    private const val LONGEST = 60L
    private val LAST by HypixelValues.pattern("sacks.last_seconds")
    private val STORED by HypixelValues.pattern("sacks.stored")
    private val GEM = Regex("""[A-Z]+_([A-Z]+)_GEM""")
    private val QUALITY by HypixelValues.pattern("sacks.gem_quality")
}
