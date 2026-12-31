package dev.omega24.geode.module.chests

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.game.WorldDrawing.scenery
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3

/** The treasure chests that you dig out in the Crystal Hollows, with the time until each one is gone. */
class Main : Module() {
    override val page = SettingsPage.MINING
    override val title = "Powder chests"
    override val onByDefault get() = false

    override fun Scope.start() {
        val time by switch("time", "Seconds left")
        val lead by switch("lead", "Path to the next to vanish", false)
        val spot by switch("lock", "Spot to look at on the lock")
        val chests = Chests()
        val lock = Lock()
        var mine: Waypoint? = null

        /** A place that you marked yourself stays. */
        fun lead(to: BlockPos?) {
            val goal = Waypoints.goal
            if (goal != null && goal !== mine) return
            if (goal?.at == to) return
            if (to == null) Waypoints.clear() else mine = Waypoints.mark("Chest", to)
        }
        GameEvents.packet.listen {
            if (Boards.place.island != "Crystal Hollows") return@listen
            chests.hear(it)
            if (spot) lock.hear(it, pointed(chests) != null)
        }
        Chats.heard.listen { if (FOUND.matches(it.plain)) chests.found(Dates.now()) }
        GameEvents.world.listen {
            chests.clear()
            lock.clear()
        }
        var ticks = 0
        GameEvents.tick.listen { game ->
            if (++ticks % EVERY != 0) return@listen
            chests.look(game)
            if (lead) lead(chests.ends.minByOrNull { it.value }?.key)
        }
        onStop { if (mine != null && Waypoints.goal === mine) Waypoints.clear() }
        scenery {
            val now = Dates.now()
            val open = if (spot) pointed(chests) else null
            open?.let { lock.spot(it, now) }?.let { box(AABB.ofSize(it, SPOT, SPOT, SPOT), Theme.aqua, 2f, 0.8f) }
            for ((at, end) in chests.ends) {
                val left = (end - now) / 1000
                val color = if (left > PLENTY) {
                    Theme.green
                } else if (left > SOON) {
                    Theme.title
                } else {
                    Theme.red
                }
                box(SHAPE.move(at), color, 2.5f, 0.15f)
                val turns = if (at == open) lock.turns else ""
                val words = listOf(if (time) "${left.coerceAtLeast(0)}" else "", turns).filter { it.isNotEmpty() }
                if (words.isNotEmpty()) text(words.joinToString("  "), Vec3.atCenterOf(at).add(0.0, 0.8, 0.0), 0.6f)
            }
        }
    }

    /** The one of [chests] that you look at. */
    private fun pointed(chests: Chests) =
        (Minecraft.getInstance().hitResult as? BlockHitResult)?.blockPos?.takeIf(chests.ends::containsKey)

    private companion object {
        val FOUND by HypixelValues.pattern("mining.chest_found")
        const val SPOT = 0.1
        const val EVERY = 5
        const val PLENTY = 30
        const val SOON = 10

        /** A chest is a bit smaller than its block. */
        val SHAPE: AABB = AABB(0.0625, 0.0, 0.0625, 0.9375, 0.875, 0.9375).inflate(0.004)
    }
}
