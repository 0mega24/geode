package dev.omega24.geode.module.recorder

import com.google.gson.JsonObject
import dev.omega24.geode.core.log
import net.minecraft.util.Util
import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.path.createDirectories
import kotlin.io.path.outputStream

/**
 * One recording: a file with one JSON object on each line. Things that repeat are only counted after a
 * few examples, so an hour of play stays small. Writing happens on its own thread, every few seconds and whole
 * lines at a time, so a game that is killed leaves a file that can be read.
 */
class Tape(folder: Path, name: String) {
    val file: Path = folder.createDirectories().resolve("$name.jsonl")
    private val out = file.outputStream()
    private val waiting = StringBuilder()
    private val writer =
        Executors.newSingleThreadScheduledExecutor { Thread(it, "Geode recorder").apply { isDaemon = true } }
    private val started = Util.getNanos()
    private val seen = HashMap<String, Int>()
    private val news = HashSet<String>()
    private var liftedUntil = started
    var lines = 0
        private set

    init {
        writer.scheduleWithFixedDelay(::save, SAVE_SECONDS, SAVE_SECONDS, TimeUnit.SECONDS)
    }

    /**
     * True while there are less than [limit] examples of this. Digits do not make a new kind. With a limit of 1 it is
     * the same thing again, so [liftLimits] does not count for it.
     */
    fun wants(
        kind: String,
        key: String,
        limit: Int,
    ): Boolean {
        val name = "$kind $key".replace(DIGITS, "#")
        news += name
        val count = seen.merge(name, 1, Int::plus)!!
        return count <= limit || (limit > 1 && Util.getNanos() < liftedUntil)
    }

    /** For a minute, all that comes is saved. */
    fun liftLimits() {
        liftedUntil = Util.getNanos() + TimeUnit.MINUTES.toNanos(1)
    }

    fun write(kind: String, fill: JsonObject.() -> Unit) {
        val at = (Util.getNanos() - started) / 1_000_000
        lines++
        writer.execute {
            try {
                val line = JsonObject()
                line.addProperty("t", at)
                line.addProperty("kind", kind)
                line.fill()
                waiting.append(line).append('\n')
            } catch (e: Exception) {
                log.error("Could not record a {}", kind, e)
            }
        }
    }

    /** How many there were until now, of what came since the last time. The last number of a name counts. */
    fun counts() {
        if (news.isNotEmpty()) counts(seen.filterKeys(news::contains))
    }

    private fun counts(of: Map<String, Int>) {
        val counts = of.toSortedMap()
        news.clear()
        write("counts") { counts.forEach { (key, n) -> addProperty(key, n) } }
    }

    private fun save() {
        if (waiting.isEmpty()) return
        try {
            out.write(waiting.toString().toByteArray())
        } catch (e: IOException) {
            log.error("Could not write the recording {}", file, e)
        }
        waiting.clear()
    }

    fun close() {
        counts(seen)
        writer.execute {
            save()
            out.close()
        }
        writer.shutdown()
        if (!writer.awaitTermination(5, TimeUnit.SECONDS)) log.warn("The recording {} may miss its end", file)
    }

    private companion object {
        val DIGITS = Regex("""\d[\d,.]*""")
        const val SAVE_SECONDS = 3L
    }
}
