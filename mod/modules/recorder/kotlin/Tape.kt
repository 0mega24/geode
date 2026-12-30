package dev.omega24.geode.module.recorder

import com.google.gson.JsonObject
import dev.omega24.geode.core.log
import net.minecraft.util.Util
import java.nio.file.Path
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.path.bufferedWriter
import kotlin.io.path.createDirectories

/**
 * One recording: a file with one JSON object on each line. Things that repeat are only counted after a
 * few examples, so an hour of play stays small. Writing happens on its own thread.
 */
class Tape(folder: Path, name: String) {
    val file: Path = folder.createDirectories().resolve("$name.jsonl")
    private val out = file.bufferedWriter()
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "Geode recorder").apply { isDaemon = true } }
    private val started = Util.getNanos()
    private val seen = HashMap<String, Int>()
    var lines = 0
        private set

    /** True while there are less than [limit] examples of this. Digits do not make a new kind. */
    fun wants(
        kind: String,
        key: String,
        limit: Int,
    ): Boolean = seen.merge("$kind $key".replace(DIGITS, "#"), 1, Int::plus)!! <= limit

    fun write(kind: String, fill: JsonObject.() -> Unit) {
        val at = (Util.getNanos() - started) / 1_000_000
        lines++
        writer.execute {
            try {
                val line = JsonObject()
                line.addProperty("t", at)
                line.addProperty("kind", kind)
                line.fill()
                out.write(line.toString())
                out.newLine()
            } catch (e: Exception) {
                log.error("Could not record a {}", kind, e)
            }
        }
    }

    fun close() {
        val counts = seen.toSortedMap()
        write("counts") { counts.forEach { (key, n) -> addProperty(key, n) } }
        writer.execute(out::close)
        writer.shutdown()
        if (!writer.awaitTermination(5, TimeUnit.SECONDS)) log.warn("The recording {} may miss its end", file)
    }

    private companion object {
        val DIGITS = Regex("""\d[\d,.]*""")
    }
}
