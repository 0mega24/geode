package dev.omega24.geode.module.rates

import com.google.gson.JsonObject
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.Session
import dev.omega24.geode.game.Tally
import dev.omega24.geode.game.short
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What you got in one go. [totals] has the busy time of its kind beside it, as the rates need it. */
class Run(val start: Long, val name: String, val totals: Map<String, Total>) {
    class Total(val amount: Double, val busy: Long) {
        val hour get() = if (busy < Tally.SHORTEST) null else amount / busy * Tally.HOUR
    }

    val busy get() = totals.values.maxOfOrNull { it.busy } ?: 0
    val title get() = name.ifEmpty { Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault()).format(DAY) }

    fun json() = JsonObject().apply {
        addProperty("name", name)
        for ((what, total) in totals) {
            add(
                "=$what",
                JsonObject().apply {
                    addProperty("amount", total.amount)
                    addProperty("busy", total.busy)
                },
            )
        }
    }

    companion object {
        private val DAY = DateTimeFormatter.ofPattern("d MMM HH:mm")

        fun read(start: String, json: JsonObject) = Run(
            start.toLong(),
            json["name"]?.asString.orEmpty(),
            json
                .entrySet()
                .filter { it.key.startsWith("=") }
                .associate { (what, total) ->
                    val one = total.asJsonObject
                    what.drop(1) to Total(one["amount"].asDouble, one["busy"].asLong)
                },
        )

        /** What both have first, then by how much it is in either. */
        fun compare(old: Run, new: Run): List<String> = (old.totals.keys + new.totals.keys)
            .distinct()
            .sortedWith(
                compareByDescending<String> { it in old.totals && it in new.totals }
                    .thenByDescending { maxOf(old.totals[it]?.hour ?: 0.0, new.totals[it]?.hour ?: 0.0) },
            ).take(ROWS)
            .map { what ->
                val before = old.totals[what]?.hour
                val after = new.totals[what]?.hour
                val change = if (before == null || after == null || before == 0.0) {
                    ""
                } else {
                    val percent = Math.round((after / before - 1) * 100)
                    if (percent < 0) " §c$percent%" else " §a+$percent%"
                }
                "§f$what §7${before?.let(::short) ?: "-"} §8> §7${after?.let(::short) ?: "-"} §8an hour$change"
            }

        private const val ROWS = 12
    }
}

/** The runs of this profile, the running one too, so a crash loses a minute at most. */
class Sessions {
    private val file = ProfileFile("sessions.json")
    private var start = System.currentTimeMillis()
    private var name = ""

    fun now() = Run(
        start,
        name,
        listOf(Session.items, Session.coins, Session.points)
            .flatMap { tally -> tally.names().map { it to Run.Total(tally.total(it), tally.busy) } }
            .toMap(),
    )

    /** The newest first; the first is the one that runs. */
    fun all(): List<Run> = listOf(now()) + file.json
        .entrySet()
        .filter { it.key != "$start" }
        .map { (at, json) -> Run.read(at, json.asJsonObject) }
        .sortedByDescending { it.start }

    fun save() {
        val run = now()
        if (run.busy < SHORTEST) return
        file.change {
            add("${run.start}", run.json())
            // Those with a name stay.
            val unnamed = entrySet()
                .filter {
                    it.value.asJsonObject["name"]
                        .asString
                        .isEmpty()
                }.map { it.key }
            unnamed.sortedBy { it.toLong() }.dropLast(MOST).forEach(::remove)
        }
    }

    fun call(new: String) {
        name = new
        save()
    }

    fun renew() {
        save()
        Session.clear()
        start = System.currentTimeMillis()
        name = ""
    }

    fun remove(run: Run) = file.change { remove("${run.start}") }

    private companion object {
        const val SHORTEST = 60_000L
        const val MOST = 40
    }
}
