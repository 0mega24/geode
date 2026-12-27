package dev.omega24.geode.module.light

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Look
import dev.omega24.geode.game.Look.look
import net.minecraft.world.phys.Vec3

class Main : Module() {
    override val page = Page.LOOK
    override val title = "Camera and light"
    override val help = "Brighter caves, a fixed time of day, low flames, clear water, and no view of your own face"
    override val onByDefault get() = false

    override fun Scope.start() {
        val light by setting("light", "Extra brightness", 100, Kind.Number(0..1000, 50, "%"))
        val time by setting("time", "Time of day", "real", Kind.Choice(TIMES.keys.toList()))
        val front by switch("front", "Front view when you change the camera", false)
        look(Look::light) { if (Boards.place.inSkyBlock) light / 100f else 0f }
        look(Look::skyTime) { if (Boards.place.inSkyBlock) TIMES.getValue(time) else -1 }
        look(Look::hasFrontView) { front }
        val fire by setting("fire", "Flames before your eyes when you burn", 50, Kind.Number(0..100, 10, "%"))
        look(Look::fire) { if (Boards.place.inSkyBlock) fire / 100f else 1f }
        val clear by switch("clear", "See far in water and lava")
        look(Look::isClear) { clear && Boards.place.inSkyBlock }
        val glide by setting("teleport", "Glide after a teleport item", 0, Kind.Number(0..250, 25, " ms"))
        val jump = Glide()
        Incoming.used.listen { jump.used() }
        look(Look::camera) { if (glide > 0 && Boards.place.inSkyBlock) jump.at(it, glide) else it }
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

/** After ResponsiveSmoothAOTE of Skyblocker (LGPL-3.0). Only the picture is late; you are where the server put you. */
class Glide(private val now: () -> Long = System::currentTimeMillis) {
    private var usedAt = 0L
    private var from: Vec3? = null
    private var startedAt = 0L
    private var last: Vec3? = null

    fun used() {
        usedAt = now()
    }

    fun at(real: Vec3, length: Int): Vec3 {
        val distance = last?.distanceTo(real) ?: 0.0
        if (distance in NEAR..FAR && now() - usedAt < RECENT) {
            from = last
            startedAt = now()
        }
        last = real
        val start = from ?: return real
        val done = (now() - startedAt) / length.toDouble()
        if (done >= 1) {
            from = null
            return real
        }
        return start.lerp(real, done)
    }

    private companion object {
        const val NEAR = 2.5
        const val FAR = 70.0
        const val RECENT = 1000
    }
}
