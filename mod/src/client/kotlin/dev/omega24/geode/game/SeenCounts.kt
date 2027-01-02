package dev.omega24.geode.game

import com.google.gson.JsonObject
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Signal

/**
 * The numbers of yours that Hypixel shows only now and then, such as `Wolf Slayer`, for each profile. All that knows
 * such a number brings it here with the time at which it was so; the newest counts.
 */
object SeenCounts {
    class SeenCount(val count: Long, val at: Long)

    val changed = Signal<Unit>()
    val names: Set<String> get() = file.json.keySet()
    private val file = ProfileFile("counts.json")

    /** Null while nothing said it. */
    fun of(
        name: String,
    ): SeenCount? = (file.json[name] as? JsonObject)?.let { SeenCount(it["count"].asLong, it["at"].asLong) }

    fun see(name: String, count: Long, at: Long = Dates.now()) {
        val old = of(name)
        if (old != null && old.at > at) return
        file.keep {
            add(
                name,
                JsonObject().apply {
                    addProperty("count", count)
                    addProperty("at", at)
                },
            )
        }
        if (old?.count == count) return
        file.save()
        changed.send(Unit)
    }

    /** For a line that can be behind: what goes past the cap is not in it. */
    fun seeAtLeast(name: String, count: Long) {
        if (count > (of(name)?.count ?: -1)) see(name, count)
    }

    /** What came since it was seen. The next look wins. */
    fun raise(name: String, by: Long) {
        val old = of(name)
        if (old == null || by == 0L) return
        file.keep { getAsJsonObject(name).addProperty("count", old.count + by) }
        changed.send(Unit)
    }

    /** That a number is still the same is not written at once. */
    fun save() = file.save()
}
