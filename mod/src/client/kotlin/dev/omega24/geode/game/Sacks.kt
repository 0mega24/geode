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

    /** What menus changed since the last line; a [change] of null is not known, because the item was new. */
    class Look(val at: Long, val change: Long?)

    private val looks = HashMap<String, Look>()

    /** Those whose number is only about right: a line had `other items` that it did not name. */
    private val about = ProfileFile("sacks-about.json")
    private var pulled = 0L
    private var file: SafeFile? = null

    val all: Map<String, Long> get() = counts

    /** By its SkyBlock id. Null when no open sack or line has told about it. */
    fun count(id: String): Long? = counts[id]

    /** Until you look into its sack again. */
    private fun isAbout(id: String) = about.json.has(id)

    /** What stands before its number. */
    fun sign(id: String) = if (isAbout(id)) "~" else ""

    internal fun start(scope: Scope) = with(scope) {
        Chats.heard.listen { message ->
            MOVED.matchEntire(message.plain)?.let {
                val (count, name) = it.destructured
                val id = SkyItems.catalog?.idOf(name) ?: return@listen
                val moved = readCount(count) ?: return@listen
                counts.computeIfPresent(id) { _, old -> (old - moved).coerceAtLeast(0) }
                return@listen changed()
            }
            if (InventoryChanges.isCut(message.text)) about.change { counts.keys.forEach { addProperty(it, true) } }
            val gains = InventoryChanges.sacks(message.text)
            if (gains.isEmpty()) return@listen
            val span = LAST
                .find(message.plain)
                ?.groupValues
                ?.get(1)
                ?.toLong() ?: LONGEST
            val since = Dates.now() - span * 1000
            for (gain in gains) {
                val id = SkyItems.catalog?.idOf(gain.plainName) ?: continue
                counts[id] = ((counts[id] ?: 0) + rest(gain.count.toLong(), looks[id], since)).coerceAtLeast(0)
            }
            looks.clear()
            changed()
        }
    }

    /**
     * What a line that sums up the time from [since] on has besides what a menu showed in that time, as in SacksAPI of
     * SkyblockAPI (MIT).
     */
    fun rest(gain: Long, look: Look?, since: Long): Long {
        if (look == null || look.at < since) return gain
        return if (look.change == null) 0 else gain - look.change
    }

    /** Hypixel refuses a second `/gfs` that comes too soon (SkyHanni, GetFromSackApi). */
    val isReady get() = Dates.now() - pulled >= PAUSE

    /** Asks Hypixel for [count] of it, as SkyHanni does (LGPL-2.1). Only while you press something. */
    fun pull(id: String, count: Long): Boolean {
        if (count <= 0 || !isReady) return false
        pulled = Dates.now()
        return Chats.send("/gfs ${id.replace('-', ':')} $count")
    }

    internal fun read(slots: List<ItemStack>) {
        val now = Dates.now()
        val new = slots.flatMap { amounts(SkyItems.id(it), it.lore) }.toMap()
        // Menus with recipes of sacks end with the same word.
        if (new.isEmpty()) return
        val isNew = new.any { (id, count) -> counts[id] != count || isAbout(id) }
        for ((id, count) in new) {
            val change = counts[id]?.let { count - it }
            val before = looks[id]?.takeIf { now - it.at < LONGEST * 1000 }
            looks[id] = Look(now, if (before == null) change else before.change?.plus(change ?: 0))
        }
        counts += new
        if (new.keys.any(::isAbout)) about.change { new.keys.forEach(::remove) }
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
        looks.clear()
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
    private const val PAUSE = 1_700L
    private val LAST by HypixelValues.pattern("sacks.last_seconds")
    private val STORED by HypixelValues.pattern("sacks.stored")
    private val GEM = Regex("""[A-Z]+_([A-Z]+)_GEM""")
    private val QUALITY by HypixelValues.pattern("sacks.gem_quality")
}
