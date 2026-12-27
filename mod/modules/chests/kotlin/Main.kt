package dev.omega24.geode.module.chests

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Scenery.scenery
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.hud.Theme
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

/** The treasure chests that you dig out in the Crystal Hollows, with the time until each one is gone. */
class Main : Module() {
    override val page = Page.MINING
    override val title = "Powder chests"
    override val help = "Seconds left over each treasure chest you find in the Crystal Hollows"
    override val onByDefault get() = false

    override fun Scope.start() {
        val time by switch("time", "Seconds over the chest")
        val lead by switch("lead", "Show the way to the one that is gone first", false)
        val chests = Chests()
        var mine: Waypoint? = null

        /** A place that you marked yourself stays. */
        fun lead(to: BlockPos?) {
            val goal = Waypoints.goal
            if (goal != null && goal !== mine) return
            if (goal?.at == to) return
            if (to == null) Waypoints.clear() else mine = Waypoints.mark("Chest", to)
        }
        Incoming.packet.listen { if (Boards.place.island == "Crystal Hollows") chests.hear(it) }
        Incoming.world.listen { chests.clear() }
        var ticks = 0
        Incoming.tick.listen { game ->
            if (++ticks % EVERY != 0) return@listen
            chests.look(game)
            if (lead) lead(chests.ends.minByOrNull { it.value }?.key)
        }
        onStop { if (mine != null && Waypoints.goal === mine) Waypoints.clear() }
        scenery {
            val now = System.currentTimeMillis()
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
                if (time) text("${left.coerceAtLeast(0)}", Vec3.atCenterOf(at).add(0.0, 0.8, 0.0), 0.6f)
            }
        }
    }

    private companion object {
        const val EVERY = 5
        const val PLENTY = 30
        const val SOON = 10

        /** A chest is a bit smaller than its block. */
        val SHAPE: AABB = AABB(0.0625, 0.0, 0.0625, 0.9375, 0.875, 0.9375).inflate(0.004)
    }
}
