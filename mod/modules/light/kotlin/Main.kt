package dev.omega24.geode.module.light

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.VANILLA
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.WorldRenderTweaks.look
import dev.omega24.geode.game.lore
import net.minecraft.client.Minecraft
import net.minecraft.world.phys.Vec3

class Main : Module() {
    override val title = "Light and visibility"
    override val onByDefault get() = false

    override fun Scope.start() {
        val light by setting("light", "Brightness boost", 100, Kind.Number(0..1000, 50, "%"))
        val time by setting("time", "Time of day", VANILLA, Kind.Choice(TIMES.keys.toList(), mapOf("real" to VANILLA)))
        val front by switch("front", "Front view with F5", false)
        look(WorldRenderTweaks::light) { if (Boards.place.inSkyBlock) light / 100f else 0f }
        look(WorldRenderTweaks::skyTime) { if (Boards.place.inSkyBlock) TIMES.getValue(time) else -1 }
        look(WorldRenderTweaks::hasFrontView) { front }
        val fire by setting("fire", "Fire overlay", 50, Kind.Number(0..100, 10, "%"))
        look(WorldRenderTweaks::fire) { if (Boards.place.inSkyBlock) fire / 100f else 1f }
        val clear by switch("clear", "Clear water and lava")
        look(WorldRenderTweaks::isClear) { clear && Boards.place.inSkyBlock }
        val glide by setting("teleport", "Smooth teleports", 0, Kind.Number(0..250, 25, " ms"))
        val jump = Glide()
        GameEvents.used.listen { slot ->
            val stack = Minecraft
                .getInstance()
                .player
                ?.inventory
                ?.getItem(slot) ?: return@listen
            if (glide > 0 && stack.lore.any(TELEPORT::containsMatchIn)) jump.used()
        }
        look(WorldRenderTweaks::camera) { if (glide > 0 && Boards.place.inSkyBlock) jump.at(it, glide) else it }
    }

    private companion object {
        val TELEPORT by HypixelValues.pattern("items.teleport")
        val TIMES = linkedMapOf(
            VANILLA to -1L,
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
class Glide(private val now: () -> Long = Dates::now) {
    private var usedAt = 0L
    private var from: Vec3? = null
    private var startedAt = 0L
    private var last: Vec3? = null

    /** Where the camera was, which is behind you during a glide. */
    private var shown: Vec3? = null

    fun used() {
        usedAt = now()
    }

    fun at(real: Vec3, length: Int) = place(real, length).also { shown = it }

    private fun place(real: Vec3, length: Int): Vec3 {
        val distance = last?.distanceTo(real) ?: 0.0
        if (distance in NEAR..FAR && now() - usedAt < RECENT) {
            from = shown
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
