package dev.omega24.geode.module.dungeons

/** What the run needs now, in one line, for somebody who does not know it. Only from what the game has told. */
object NextStep {
    /**
     * Null when there is nothing to say: in the boss fight and after it. The first that fits counts. [secret] is the row
     * to the next secret of the room, where its places are known.
     */
    fun of(run: Run, secret: String? = null): String? = when {
        run.isOver || run.isInBoss || run.isStarting -> null
        run.facts.seconds == null -> "Talk to Mort to get ready"
        run.facts.keys.hasBlood -> "Open the red Blood door"
        run.facts.keys.wither > 0 -> "Open the black Wither door"
        else -> secret ?: room(run) ?: run.door() ?: dungeon(run)
    }

    private fun room(run: Run): String? {
        val secrets = run.secrets ?: return null
        return (secrets.max - secrets.now).takeIf { it > 0 }?.let { "${many(it, "secret")} left in this room" }
    }

    private fun Run.door() = if (isWitherLocked) "Wither door: needs a key" else null

    private fun dungeon(run: Run): String? {
        val rooms = run.score?.roomsLeft
        val puzzles = run.facts.puzzles.open
        return when {
            puzzles > 0 && rooms != null && rooms <= puzzles -> "${many(puzzles, "puzzle")} left"
            rooms != null && rooms > 0 -> "${many(rooms, "room")} left to clear"
            run.watcher == Run.Watcher.FIGHTS -> "Watcher: kill what it sends"
            run.watcher == Run.Watcher.DONE -> if (run.floor == Floor.E) null else "Watcher is done: go to the boss"
            rooms == null -> "Clear the first room"
            else -> "Blood door: needs a key"
        }
    }

    private fun many(count: Int, what: String) = if (count == 1) "1 $what" else "$count ${what}s"
}
