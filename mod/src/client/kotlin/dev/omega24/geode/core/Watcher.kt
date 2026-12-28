package dev.omega24.geode.core

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.isDirectory
import kotlin.io.path.name

/**
 * Tells when a file, or one in a folder, changed. It looks twice a second on its own thread and reports
 * a change once it has been still for one look, so a half-written file is never read.
 * File system events are not used: they get lost behind links, and the config folder is one.
 */
class Watcher(private val mainThread: Executor) {
    private class Watch(val path: Path, val changed: () -> Unit) {
        var reported = stamp(path)
        var seen = reported
    }

    private val watches = CopyOnWriteArrayList<Watch>()

    private val thread =
        Executors.newSingleThreadScheduledExecutor { Thread(it, "Geode files").apply { isDaemon = true } }

    init {
        thread.scheduleWithFixedDelay(::look, 500, 500, TimeUnit.MILLISECONDS)
    }

    fun stop() = thread.shutdownNow()

    fun watch(path: Path, changed: () -> Unit) {
        watches += Watch(path, changed)
    }

    private fun look() {
        for (watch in watches) {
            val now = runCatching { stamp(watch.path) }.getOrNull() ?: continue
            if (now == watch.seen && now != watch.reported) {
                watch.reported = now
                mainThread.execute(watch.changed)
            }
            watch.seen = now
        }
    }

    private companion object {
        fun stamp(path: Path): List<Any> =
            when {
                !path.exists() -> emptyList()
                path.isDirectory() -> files(path).flatMap { listOf(it.name, it.getLastModifiedTime(), it.fileSize()) }
                else -> listOf(path.getLastModifiedTime(), path.fileSize())
            }
    }
}

private fun files(folder: Path): List<Path> =
    if (folder.isDirectory()) Files.list(folder).use { it.sorted().toList() } else emptyList()

fun jars(folder: Path) = files(folder).filter { it.name.endsWith(".jar") }
