package dev.omega24.geode

import dev.omega24.geode.game.ActionBar
import dev.omega24.geode.module.dungeons.Extras
import dev.omega24.geode.module.dungeons.Facts
import dev.omega24.geode.module.dungeons.Floor
import dev.omega24.geode.module.dungeons.NextStep
import dev.omega24.geode.module.dungeons.Run
import dev.omega24.geode.module.dungeons.Score
import dev.omega24.geode.module.dungeons.ScoreCard
import org.junit.jupiter.api.TestFactory
import kotlin.test.Test
import kotlin.test.assertEquals

/** The numbers of a whole run of the Entrance as they were recorded, which ended with 206 (B). */
class DungeonTest {
    /** What the tab list and the sidebar said at one moment. */
    private class Moment(
        val rooms: Int,
        val cleared: Int,
        val secrets: Int,
        val share: String,
        val crypts: Int = 0,
        val puzzles: String = "✦✦",
    ) {
        var time: String? = "01m 46s"
        var keys = "■ ✗ ■ 0x"
        var room = "30,-420"
        val tab get() = listOf(
            "Dungeon: Catacombs",
            " Opened Rooms: 15",
            " Completed Rooms: $rooms",
            " Secrets Found: $secrets",
            " Secrets Found: $share%",
            " Crypts: $crypts",
            " Team Deaths: 0",
            "Puzzles: (${puzzles.length})",
        ) + puzzles.mapIndexed { i, mark -> if (i == 0) " Water Board: [$mark]" else " ???: [$mark]" }

        val sidebar get() = listOfNotNull(
            "SKYBLOCK",
            "01/01/27 lobby-1 $room",
            " ⏣ The Catacombs (E)",
            "Keys: $keys",
            time?.let { "Time Elapsed: $it" },
            "Cleared: $cleared% (214)",
        )
    }

    private fun Run.at(moment: Moment) = apply { read(moment.tab, moment.sidebar) }

    private fun Run.bar(text: String, now: Long = 0) = apply { bar(ActionBar.read("§c1,900/1,900❤     $text"), now) }

    private val last = Moment(14, 93, 15, "71.4", 4, "✔✔").apply {
        time = "08m 50s"
        room = "138,66"
    }

    @TestFactory
    fun `the run says the score and what is missing`() = table(
        Case("the first rooms", Moment(3, 20, 0, "0"), listOf("Score 92 D", "For C 1 puzzle")),
        Case("secrets count", Moment(8, 53, 8, "38.1", 1), listOf("Score 150 C", "For B 1 puzzle")),
        Case(
            "no A on the Entrance",
            Moment(13, 87, 15, "71.4", 3, "✔✦"),
            listOf("Score 191 B", "For A not in this run"),
        ),
        Case("the end", last, listOf("Score 206 B", "For A not in this run")),
    ) { ScoreCard.rows(Run(Floor.E).at(it), hasSecrets = true, hasScore = true).map(::plain) }

    private fun plain(row: String) = row.replace(Regex("§."), "").replace('|', ' ')

    @Test
    fun `after the end nothing counts any more`() {
        val run = Run(Floor.E).at(last)
        run.hear("                 Team Score: 206 (B) (NEW RECORD!)")
        run.at(Moment(15, 100, 21, "100", 4, "✔✔"))
        assertEquals("206 B", run.score?.let { "${it.total} ${it.letter.word}" })
        assertEquals(null, NextStep.of(run))
    }

    @Test
    fun `the secrets are those of the room you stand in`() {
        val run = Run(Floor.E).at(Moment(3, 20, 0, "0"))

        fun secrets() = run.secrets?.let { "${it.now}/${it.max}" }
        assertEquals("3/7", run.bar("§73/7 Secrets", 1000).run { secrets() })
        assertEquals("3/7", run.bar("", 1500).run { secrets() }, "the server leaves them out now and then")
        assertEquals(null, run.bar("", 3000).run { secrets() }, "a room without any")
        run.bar("§71/2 Secrets", 4000).at(Moment(3, 20, 0, "0").apply { room = "30,-204" })
        assertEquals(null, secrets(), "another room")
    }

    private val open = Moment(3, 20, 0, "0")
    private val cleared = Moment(14, 93, 15, "71.4", 4, "✔✔")

    @TestFactory
    fun `what to do next`() = table(
        Case("before it starts", { at(Moment(0, 0, 0, "0").apply { time = null }) }, "Talk to Mort to get ready"),
        Case("no room yet", { at(Moment(0, 0, 0, "0")) }, "Clear the first room"),
        Case("rooms", { at(open) }, "11 rooms left to clear"),
        Case("secrets here", { at(open).bar("§74/7 Secrets") }, "3 secrets left in this room"),
        Case("one secret", { at(open).bar("§76/7 Secrets") }, "1 secret left in this room"),
        Case("all found", { at(open).bar("§77/7 Secrets") }, "11 rooms left to clear"),
        Case("only puzzles", { at(Moment(12, 80, 15, "71.4")) }, "2 puzzles left"),
        Case("a wither door", { at(open).apply { hear(LOCKED) } }, "Wither door: needs a key"),
        Case(
            "the key to it",
            { at(open).apply { hear(LOCKED) }.at(Moment(3, 20, 0, "0").apply { keys = "■ ✗ ■ 1x" }) },
            "Open the black Wither door",
        ),
        Case("the other key", { at(Moment(3, 20, 0, "0").apply { keys = "■ ✓ ■ 0x" }) }, "Open the red Blood door"),
        Case("all clear", { at(cleared) }, "Blood door: needs a key"),
        Case("the Watcher", { at(cleared).apply { hear(OPENED) } }, "Watcher: kill what it sends"),
        Case<Run.() -> Run, String?>("the Watcher is done", { at(cleared).apply { hear(DONE) } }, null),
    ) { NextStep.of(Run(Floor.E).it()) }

    /** All rooms in 10 minutes with 30 % of the secrets: enough for F1, not for F7, and too late for M3. */
    @TestFactory
    fun `each floor has its own score`() = table(
        Floor.F1 gives 305,
        Floor.F7 gives 277,
        Floor.M3 gives 266,
    ) {
        val facts = Facts(6, 30.0, 20, 5, 20, 20, seconds = 600)
        Score(it, facts, Extras(isBloodDone = true, isInBoss = true)).total
    }

    private val late = Facts(1, 5.0, 20, 0, 20, 20, seconds = 300)

    @TestFactory
    fun `only what you can still have is missing`() = table(
        Case("a secret", late, listOf("1 secret")),
        Case("crypts when the secrets are not enough", late.copy(deaths = 36), listOf("5 secrets", "2 crypts")),
        Case("too many deaths", late.copy(deaths = 30, secrets = 20, secretShare = 100.0, crypts = 5), emptyList()),
        Case("nobody knows how many rooms there are", late.copy(allRooms = null), null),
    ) { Score(Floor.F1, it, Extras(isBloodDone = true, isInBoss = true)).missing }

    @Test
    fun `the room of the boss is behind the last rooms`() {
        val run = Run(Floor.F1)
        run.stand(-80.0, -30.0)
        assertEquals(false, run.isInBoss)
        run.stand(-60.0, -30.0)
        assertEquals(true, run.isInBoss)
    }

    private companion object {
        const val LOCKED = "[SKULL] Wither Skull: You need a Wither Key to open this door!"
        const val OPENED = "The BLOOD DOOR has been opened!"
        const val DONE = "[BOSS] The Watcher: You have proven yourself. You may pass."
    }
}
