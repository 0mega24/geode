package dev.omega24.geode.module.light

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Look
import dev.omega24.geode.game.Look.look

class Main : Module() {
    override val page = Page.LOOK
    override val title = "Camera and light"
    override val help = "Brighter caves, a fixed time of day, and no view of your own face"
    override val onByDefault get() = false

    override fun Scope.start() {
        val light by setting("light", "Extra brightness", 100, Kind.Number(0..1000, 50, "%"))
        val time by setting("time", "Time of day", "real", Kind.Choice(TIMES.keys.toList()))
        val front by switch("front", "Front view when you change the camera", false)
        look(Look::light) { if (Boards.place.inSkyBlock) light / 100f else 0f }
        look(Look::skyTime) { if (Boards.place.inSkyBlock) TIMES.getValue(time) else -1 }
        look(Look::hasFrontView) { front }
    }

    private companion object {
        val TIMES = linkedMapOf(
            "real" to -1L,
            "sunrise" to 23_000L,
            "day" to 1_000L,
            "noon" to 6_000L,
            "sunset" to 12_000L,
            "night" to 13_000L,
            "midnight" to 18_000L,
        )
    }
}
