package dev.omega24.geode.game

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.core.log
import java.nio.file.Path
import java.time.LocalDate
import java.util.concurrent.CompletableFuture
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 * Lines that no reader knows. Hypixel changes its text often; a line that turns up here is the first sign,
 * and it holds all that a new pattern and its test need. Numbers and people are taken out first.
 */
class Unknown(private val file: Path, private val version: String, private val privacy: Privacy) {
    private val lines = JsonObject()
    private var changed = false

    init {
        if (file.exists()) {
            try {
                JsonParser
                    .parseString(file.readText())
                    .asJsonObject
                    .entrySet()
                    .forEach { lines.add(it.key, it.value) }
            } catch (e: RuntimeException) {
                log.warn("{} could not be read and starts again", file, e)
            }
        }
    }

    fun add(source: String, line: String, area: String) {
        val text = line.trim()
        if (text.isEmpty()) return
        val key = "$source: ${privacy.hide(text).replace(NUMBER, "#")}"
        val known = lines.getAsJsonObject(key)
        if (known != null) {
            known.addProperty("count", known.get("count").asInt + 1)
        } else {
            if (lines.size() >= MOST) return
            lines.add(
                key,
                JsonObject().apply {
                    addProperty("count", 1)
                    addProperty("area", area)
                    addProperty("since", LocalDate.now().toString())
                    addProperty("version", version)
                },
            )
        }
        changed = true
    }

    fun report(): String {
        val top = lines.entrySet().sortedByDescending {
            it.value.asJsonObject
                .get("count")
                .asInt
        }
        if (top.isEmpty()) return "Every line so far was known"
        return "${top.size} unknown lines, in $file\n" +
            top.take(10).joinToString("\n") { "${it.value.asJsonObject.get("count")}x ${it.key}" }
    }

    /** Writes on another thread, and only when there is something new. */
    fun save() {
        if (!changed) return
        changed = false
        val text = GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create()
            .toJson(lines)
        CompletableFuture.runAsync {
            try {
                file.parent.createDirectories()
                file.writeText(text + "\n")
            } catch (e: java.io.IOException) {
                log.error("Could not save {}", file, e)
            }
        }
    }

    private companion object {
        const val MOST = 2000
        val NUMBER = Regex("""\d[\d,.:]*""")
    }
}
