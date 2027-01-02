package dev.omega24.geode.module.dungeons

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.ActionBar

/** All that the game has told about the run that you are in. It gets each thing with the time. */
class Run(val floor: Floor) {
    var facts = Facts()
        private set
    var score: Score? = null
        private set

    /** Found and all of the room that you stand in; null where there are none. */
    var secrets: ActionBar.NowAndMax? = null
        private set
    val isRoomDone get() = secrets?.let { it.now >= it.max } == true
    private var secretsAt = 0L
    private var extras = Extras()

    /** What waits for your party. */
    var watcher = Watcher.BEHIND_DOOR
        private set
    var isWitherLocked = false
        private set
    var isStarting = false
        private set
    var isOver = false
        private set
    val isInBoss get() = extras.isInBoss
    private var roomId: String? = null

    enum class Watcher { BEHIND_DOOR, FIGHTS, DONE }

    /**
     * From the tab list and the sidebar, without colours. The server fills the list anew, so for a moment nothing is in
     * it, and after the end it counts in other ways. The line of the Watcher comes some seconds before its room counts.
     */
    fun read(tab: List<String>, sidebar: List<String>) {
        val new = Facts.read(tab, sidebar)
        val lines = sidebar.map(String::trim)
        isStarting = lines.any(STARTING::containsMatchIn)
        val room = lines.firstNotNullOfOrNull(ROOM_ID::find)?.groupValues?.get(1)
        if (room != roomId) {
            roomId = room
            secrets = null
        }
        if (isOver || new.rooms < facts.rooms) return
        if (watcher == Watcher.DONE && new.rooms > facts.rooms) extras = extras.copy(isBloodDone = true)
        if (new.keys.wither > 0) isWitherLocked = false
        facts = new
        work()
    }

    fun stand(x: Double, z: Double) {
        if (extras.isInBoss || !floor.isBossRoom(x, z)) return
        extras = extras.copy(isInBoss = true)
        work()
    }

    fun hear(line: String) {
        extras = when {
            MIMIC.matches(line) -> extras.copy(hasMimic = true)
            PRINCE.matches(line) -> extras.copy(hasPrince = true)
            BAT.matches(line) -> extras.copy(hasBat = true)
            else -> extras
        }
        when {
            BLOOD_OPEN.matches(line) -> watcher = Watcher.FIGHTS
            BLOOD_DONE.matches(line) -> watcher = Watcher.DONE
            WITHER_LOCKED.matches(line) -> isWitherLocked = true
            WITHER_OPENED.matches(line) -> isWitherLocked = false
            OVER.containsMatchIn(line) -> isOver = true
            else -> return
        }
    }

    /** The action bar leaves them out now and then, so a room without any is one where they stay away. */
    fun bar(bar: ActionBar, now: Long) {
        if (bar.secrets == null && now - secretsAt < GAP) return
        if (bar.secrets != null) secretsAt = now
        secrets = bar.secrets
    }

    private fun work() {
        score = if (facts.seconds == null || facts.allRooms == null) null else Score(floor, facts, extras)
    }

    private companion object {
        const val GAP = 1500L
        val STARTING by HypixelValues.pattern("dungeon.starting")
        val ROOM_ID by HypixelValues.pattern("dungeon.room_id")
        val MIMIC by HypixelValues.pattern("dungeon.mimic")
        val PRINCE by HypixelValues.pattern("dungeon.prince")
        val BAT by HypixelValues.pattern("dungeon.bat")
        val BLOOD_OPEN by HypixelValues.pattern("dungeon.blood_open")
        val BLOOD_DONE by HypixelValues.pattern("dungeon.blood_done")
        val WITHER_OPENED by HypixelValues.pattern("dungeon.wither_opened")
        val WITHER_LOCKED by HypixelValues.pattern("dungeon.wither_locked")
        val OVER by HypixelValues.pattern("dungeon.over")
    }
}
