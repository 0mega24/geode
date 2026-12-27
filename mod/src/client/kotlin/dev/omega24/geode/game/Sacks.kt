package dev.omega24.geode.game

import com.google.gson.JsonParser
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.log
import dev.omega24.geode.data.SkyItems
import net.minecraft.world.item.ItemStack
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 * How much of each item is in your sacks. A sack that you open tells it exactly, and the `[Sacks]` lines in the chat
 * tell what changed since. The way to join the two is that of SkyblockAPI's SacksAPI (MIT).
 */
object Sacks {
    private val counts = LinkedHashMap<String, Long>()

    /** When a menu showed the item, so that a later line does not count it twice. */
    private val seen = HashMap<String, Long>()
    private var file: Path? = null

    val all: Map<String, Long> get() = counts

    /** By its SkyBlock id. Null when no open sack or line has told about it. */
    fun count(id: String): Long? = counts[id]

    internal fun start(scope: Scope) = with(scope) {
        Chats.heard.listen { message ->
            MOVED.matchEntire(message.plain)?.let {
                val (count, name) = it.destructured
                val id = SkyItems.catalog?.idOf(name) ?: return@listen
                counts.computeIfPresent(id) { _, old -> (old - count.replace(",", "").toLong()).coerceAtLeast(0) }
                return@listen changed()
            }
            val gains = Gains.sacks(message.text)
            if (gains.isEmpty()) return@listen
            // The line sums up some seconds. What a menu showed in that time has most of it already.
            val span = LAST
                .find(message.plain)
                ?.groupValues
                ?.get(1)
                ?.toLong() ?: LONGEST
            val since = System.currentTimeMillis() - span * 1000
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
        val now = System.currentTimeMillis()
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
            val gems = lore.mapNotNull { QUALITY.find(it) }.map {
                "${it.groupValues[1].uppercase()}_${gem}_GEM" to it.groupValues[2].replace(",", "").toLong()
            }
            if (gems.isNotEmpty()) return gems
        }
        val stored = lore.firstNotNullOfOrNull { STORED.find(it) } ?: return emptyList()
        return listOf(id to stored.groupValues[1].replace(",", "").toLong())
    }

    internal fun load(folder: Path) {
        val file = folder.resolve("sacks.json")
        if (this.file != null) counts.clear()
        this.file = file
        try {
            if (file.exists()) {
                JsonParser
                    .parseString(file.readText())
                    .asJsonObject
                    .entrySet()
                    .forEach { counts.putIfAbsent(it.key, it.value.asLong) }
            }
        } catch (e: RuntimeException) {
            log.error("{} could not be read", file, e)
        }
    }

    private fun changed() {
        file?.let {
            it.parent.createDirectories()
            it.writeText(counts.entries.joinToString(",\n", "{\n", "\n}\n") { (id, count) -> "  \"$id\": $count" })
        }
        Stock.changed.send(Unit)
    }

    private val MOVED = Regex("""^Moved ([\d,]+) (.+) from your Sacks to your inventory\.$""")
    private const val LONGEST = 60L
    private val LAST = Regex("""\(Last (\d+)s\.\)""")
    private val STORED = Regex("""^Stored: ([\d,]+)/""")
    private val GEM = Regex("""[A-Z]+_([A-Z]+)_GEM""")
    private val QUALITY = Regex("""^\s*(Rough|Flawed|Fine): ([\d,]+)""")
}
