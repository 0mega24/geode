package dev.omega24.geode.core

import java.io.IOException
import java.nio.file.Path
import java.time.format.DateTimeFormatter
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.moveTo
import kotlin.io.path.name
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 * A file with what the player wrote or collected. It is written beside and moved, so it is whole at all times. One
 * that cannot be read is moved aside with its date and never written over; the player hears where it is, and of the
 * [loss], which is what does not work without it. It has no lock: one thread at a time.
 */
class SafeFile(private val path: Path, loss: String = "") {
    /** It cannot be read and still stands in its place. */
    var isBroken = false
        private set
    private var isKnown = false
    private val end = if (loss.isEmpty()) "" else "§7. §c$loss"

    /** What [parse] makes of the text. Null when there is no file, or none that can be read; the player hears of it. */
    fun <T : Any> read(parse: (String) -> T): T? {
        val isFirst = !isKnown
        isKnown = true
        isBroken = false
        if (!path.exists()) return null
        return try {
            parse(path.readText())
        } catch (e: RuntimeException) {
            log.error("{} cannot be read", path, e)
            isBroken = true
            // Later on it is you who writes in it right now, so it stays until something else is saved.
            if (isFirst) tryMoveAside() else news += "§c${path.name} cannot be read. §7What you had before still counts"
            null
        }
    }

    fun write(text: String) {
        if (isBroken && path.exists()) moveAside()
        path.parent.createDirectories()
        val part = path.resolveSibling("${path.name}.part")
        part.writeText(text)
        part.moveTo(path, overwrite = true)
        isBroken = false
        isKnown = true
    }

    /** When it cannot be moved now, [write] tries again before it writes. */
    private fun tryMoveAside() = try {
        moveAside()
    } catch (e: IOException) {
        log.error("{} could not be moved aside", path, e)
        news += "§c${path.name} cannot be read, and not be moved either. §7It is still there: §f$path$end"
    }

    private fun moveAside() {
        val name = "${path.nameWithoutExtension}-broken-${Dates.local().format(TIME)}"
        val to = generateSequence(1) { it + 1 }
            .map { path.resolveSibling(name + (if (it == 1) "" else "-$it") + ".${path.extension}") }
            .first { !it.exists() }
        path.moveTo(to)
        isBroken = false
        log.warn("{} is kept as {}", path, to)
        news += "§c${path.name} was broken. §7It is kept as §f${to.toList().takeLast(3).joinToString("/")}$end"
    }

    companion object {
        private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")
        private val news = ArrayList<String>()

        /** What the player should know about these files. Each line is given once. */
        fun news(): List<String> = news.toList().also { news.clear() }
    }
}
