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

    /** That a number is still the same is not written at once. */
    fun save() = file.save()
}
