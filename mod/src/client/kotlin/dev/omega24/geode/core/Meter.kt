package dev.omega24.geode.core

import com.sun.management.ThreadMXBean
import net.minecraft.client.Minecraft
import java.lang.management.ManagementFactory
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import kotlin.io.path.appendText
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.moveTo
import kotlin.io.path.writeText

/** What one module used. [Perf] turns it into averages for each frame and tick. */
class Meter {
    private class TimeWindow {
        val nanos = LongArray(Cost.entries.size)
        var worst = 0L
        var bytes = 0L
    }

    private var current = TimeWindow()
    private var last = TimeWindow()
    internal var hasWarned = false

    fun add(cost: Cost, nanos: Long, bytes: Long = 0) {
        current.nanos[cost.ordinal] += nanos
        current.bytes += bytes
        if (nanos > current.worst) current.worst = nanos
    }

    /** Nanoseconds in the last full window. */
    fun last(cost: Cost) = last.nanos[cost.ordinal]

    /** The longest single call of the last full window. */
    val worst get() = last.worst

    /** New memory in the last full window; 0 while nobody asks. */
    val bytes get() = last.bytes

    fun roll() {
        last = current
        current = TimeWindow()
        hasWarned = false
    }
}

/** Counts times in steps of an eighth, so half an hour of frames needs no more room than one. */
class TimeHistogram {
    private val counts = IntArray(64 * STEPS)
    private var total = 0
    private var sum = 0L
    var most = 0L
        private set

    /** All of them together by their number, in milliseconds; not in steps. */
    val mean get() = sum / 1e6 / total.coerceAtLeast(1)

    fun add(nanos: Long) {
        counts[place(nanos)]++
        total++
        sum += nanos
        if (nanos > most) most = nanos
    }

    /** The time that [share] of all are not above, in milliseconds. */
    fun millis(share: Double): Double {
        var left = (total * share).toInt()
        for ((place, count) in counts.withIndex()) {
            left -= count
            if (left < 0) return minOf(top(place), most) / 1e6
        }
        return most / 1e6
    }

    fun clear() {
        counts.fill(0)
        total = 0
        sum = 0
        most = 0
    }

    private fun place(nanos: Long): Int {
        if (nanos < STEPS) return nanos.toInt().coerceAtLeast(0)
        val power = 63 - nanos.countLeadingZeroBits()
        return power * STEPS + ((nanos ushr (power - 3)) and (STEPS - 1L)).toInt()
    }

    private fun top(place: Int): Long {
        val power = place / STEPS
        return if (power < 3) place.toLong() else (STEPS + place % STEPS + 1L shl (power - 3)) - 1
    }

    private companion object {
        const val STEPS = 8
    }
}

/**
 * Where the time goes: each module and reader by itself, all of Geode for each frame, and the whole frame. A call
 * that holds the game for too long is logged at once, and one line a minute goes to `perf.csv`. Main thread only.
 */
object Perf {
    private const val WINDOW_NANOS = 5_000_000_000
    private const val MINUTE_NANOS = 60_000_000_000
    private const val MOST_FILE = 1_000_000L
    private const val HEAD = "time,fps,frame_p50_ms,frame_p99_ms,frame_max_ms," +
        "geode_p50_ms,geode_p99_ms,geode_max_ms,heap_mb,most_used\n"

    /** From here on you can feel it. */
    internal const val SLOW_NANOS = 5_000_000L

    private val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
    private val file get() = dataDir.resolve("perf.csv")
    private var windowStart = System.nanoTime()
    private var minuteStart = windowStart
    private var minuteFrames = 0
    private val counts = LongArray(Cost.entries.size)
    private val lastCounts = LongArray(Cost.entries.size)
    private val own = ArrayList<Scope>()
    private val works = ConcurrentHashMap<String, Long>()

    /** Whether new memory is counted too. That costs more than the clock, so it is off while you play. */
    var countsMemory = false

    /** Whole frames, and the part of Geode in them. */
    val frames = TimeHistogram()
    val geode = TimeHistogram()

    // A flight recording gets every frame. Not every Java can make one, so nothing of it loads while you play.
    private val isRecorded = System.getProperty("geode.jfr") != null

    // What calls inside the running call used; it is theirs and not the caller's.
    @PublishedApi internal var inner = 0L

    @PublishedApi internal var innerBytes = 0L
    private var sinceFrame = 0L

    @PublishedApi internal fun bytes() = if (countsMemory) threads.currentThreadAllocatedBytes else 0L

    /** Runs [run] for [scope] and counts what it used. An error goes to the scope. */
    inline fun run(scope: Scope, cost: Cost, run: () -> Unit) {
        val outer = inner
        val outerBytes = innerBytes
        inner = 0
        innerBytes = 0
        val bytes = bytes()
        val start = System.nanoTime()
        try {
            run()
        } catch (e: Throwable) {
            scope.fail(e)
        }
        val all = System.nanoTime() - start
        val allBytes = bytes() - bytes
        add(scope, cost, all - inner, allBytes - innerBytes)
        inner = outer + all
        innerBytes = outerBytes + allBytes
    }

    @PublishedApi internal fun add(scope: Scope, cost: Cost, nanos: Long, bytes: Long) {
        scope.meter.add(cost, nanos, bytes)
        sinceFrame += nanos
        if (nanos < SLOW_NANOS || scope.meter.hasWarned) return
        scope.meter.hasWarned = true
        log.warn("{} held the game for {} ms in one {}", scope.name, nanos / 1_000_000, cost.name.lowercase())
    }

    /** Work that holds the game on purpose, such as while a world loads. It counts for nobody. */
    fun meant(run: () -> Unit) {
        val start = System.nanoTime()
        run()
        inner += System.nanoTime() - start
    }

    /** Work beside the game, such as reading files: how long you wait for it. */
    fun <T> work(name: String, run: () -> T): T {
        val start = System.nanoTime()
        return run().also {
            val millis = (System.nanoTime() - start) / 1_000_000
            works[name] = millis
            log.info("{} took {} ms beside the game", name, millis)
        }
    }

    /** Parts of the core, which stand beside the modules. */
    internal fun watch(scope: Scope) {
        own += scope
    }

    private fun scopes() = own + Modules.scopes()

    internal fun tick() = count(Cost.TICK)

    internal fun frame(game: Minecraft) {
        frames.add(game.frameTimeNs)
        geode.add(sinceFrame)
        if (isRecorded) FrameEvent.send(game.frameTimeNs, sinceFrame)
        sinceFrame = 0
        minuteFrames++
        // A mistake in a frame before must not count for ever.
        inner = 0
        innerBytes = 0
        count(Cost.FRAME)
    }

    private fun count(cost: Cost) {
        counts[cost.ordinal]++
        val now = System.nanoTime()
        if (now - windowStart < WINDOW_NANOS) return
        windowStart = now
        counts.copyInto(lastCounts)
        counts.fill(0)
        scopes().forEach { it.meter.roll() }
        if (now - minuteStart >= MINUTE_NANOS) minute(now)
    }

    private fun minute(now: Long) {
        val most = busiest().take(3).joinToString(" ") { "${it.name}=%.4f".format(Locale.ROOT, millis(it, Cost.FRAME)) }
        val numbers = listOf(frames, geode).flatMap { listOf(it.millis(0.5), it.millis(0.99), it.most / 1e6) }
        val fps = minuteFrames * 1_000_000_000L / (now - minuteStart)
        val line = "${LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS)},$fps," +
            numbers.joinToString(",") { "%.3f".format(Locale.ROOT, it) } + ",${heap()},$most\n"
        restart()
        CompletableFuture.runAsync { write(line) }.exceptionally {
            log.warn("perf.csv was not written", it)
            null
        }
    }

    /** Forgets the frames so far. */
    fun restart() {
        minuteStart = System.nanoTime()
        minuteFrames = 0
        frames.clear()
        geode.clear()
    }

    @Synchronized
    private fun write(line: String) {
        file.parent.createDirectories()
        if (file.exists() && file.fileSize() > MOST_FILE) file.moveTo(file.resolveSibling("perf-old.csv"), true)
        if (!file.exists()) file.writeText(HEAD)
        file.appendText(line)
    }

    private fun heap() = Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) / 1_048_576 }

    fun millis(scope: Scope, cost: Cost) = scope.meter.last(cost) / 1e6 / lastCounts[cost.ordinal].coerceAtLeast(1)

    /** New memory of all of Geode in the last window. */
    fun bytesPerFrame() = scopes().sumOf { it.meter.bytes }.toDouble() / lastCounts[Cost.FRAME.ordinal].coerceAtLeast(1)

    private fun nanos(scope: Scope) = scope.meter.last(Cost.FRAME) + scope.meter.last(Cost.TICK)

    private fun busiest() = scopes().sortedByDescending(::nanos)

    private const val ROW = "%-12s §f%4.1f %% §7frame §f%.4f §7tick §f%.4f §7worst §f%.2f ms"

    private fun memory(scope: Scope, frames: Long) =
        " §7new memory §f%.1f KB".format(Locale.ROOT, scope.meter.bytes / 1024.0 / frames)

    fun report(): String {
        val head = "§eGeode §f%.3f ms§7 a frame, 1 of 100 is over §f%.3f§7, most §f%.2f".format(
            Locale.ROOT,
            geode.millis(0.5),
            geode.millis(0.99),
            geode.most / 1e6,
        ) + "\n§eGame §f%.2f ms§7 a frame, 1 of 100 is over §f%.2f§7, most §f%.1f§7, memory §f%d MB".format(
            Locale.ROOT,
            frames.millis(0.5),
            frames.millis(0.99),
            frames.most / 1e6,
            heap(),
        )
        val frame = lastCounts[Cost.FRAME.ordinal].coerceAtLeast(1)
        val all = scopes().sumOf(::nanos).coerceAtLeast(1)
        return (
            listOf(head) + busiest().map {
                ROW.format(
                    Locale.ROOT,
                    it.name,
                    100.0 * nanos(it) / all,
                    millis(it, Cost.FRAME),
                    millis(it, Cost.TICK),
                    it.meter.worst / 1e6,
                ) +
                    if (countsMemory) memory(it, frame) else ""
            } + works.map { (name, millis) -> "§7$name: §f$millis ms §7beside the game" }
        ).joinToString("\n")
    }
}
