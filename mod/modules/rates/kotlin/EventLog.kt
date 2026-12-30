package dev.omega24.geode.module.rates

import com.google.gson.Gson
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Gained
import java.nio.file.StandardOpenOption
import kotlin.io.path.createDirectories
import kotlin.io.path.writeLines

/** All that you get, one line of JSON each, in a file for each day. For your own statistics later. */
class EventLog {
    private class Line(val t: Long, val area: String, val kind: String, val name: String, val count: Double)

    private val lines = ArrayList<String>()

    fun add(gained: Gained) {
        val name = gained.name.replace(CODE, "")
        lines += GSON.toJson(
            Line(Dates.now(), Boards.place.area, gained.kind, name, gained.amount),
        )
    }

    fun save() {
        if (lines.isEmpty()) return
        dataDir
            .resolve("events")
            .createDirectories()
            .resolve("${Dates.local().toLocalDate()}.jsonl")
            .writeLines(lines, options = arrayOf(StandardOpenOption.CREATE, StandardOpenOption.APPEND))
        lines.clear()
    }

    private companion object {
        val GSON = Gson()
        val CODE = Regex("§.")
    }
}
