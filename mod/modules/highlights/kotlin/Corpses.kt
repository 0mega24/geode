package dev.omega24.geode.module.highlights

import dev.omega24.geode.game.Corpse
import dev.omega24.geode.game.Waypoint
import net.minecraft.core.BlockPos

/**
 * The corpses of a mineshaft that you have seen. They do not move, so a square stays on each until you open it: a place
 * that you know, not a view through walls. After CorpseFinder of Skyblocker (LGPL-3.0).
 */
class Corpses {
    private class Find(val corpse: Corpse, val mark: Waypoint)

    private val seen = HashMap<BlockPos, Find>()
    private val opened = HashSet<BlockPos>()

    var marks = emptyList<Waypoint>()
        private set

    fun clear() {
        seen.clear()
        opened.clear()
        marks = emptyList()
    }

    fun isOpened(at: BlockPos) = at in opened

    /** [helmet] is what it wears. While you see it ([isInSight]), its light is enough. */
    fun look(at: BlockPos, helmet: String, isInSight: Boolean, color: Int) {
        val corpse = Corpse.wearing(helmet) ?: return
        if (isInSight && at !in opened && at !in seen) {
            seen[at] = Find(corpse, Waypoint("${corpse.title} corpse", at.above(), color))
            marks = seen.values.map { it.mark }
        }
        seen[at]?.mark?.isSilent = isInSight
    }

    /** `LAPIS CORPSE LOOT!` is about the nearest one of its kind. */
    fun hear(line: String, me: BlockPos) {
        val corpse = Corpse.opened(line) ?: return
        val at = seen.filterValues { it.corpse == corpse }.keys.minByOrNull(me::distSqr) ?: return
        seen -= at
        opened += at
        marks = seen.values.map { it.mark }
    }
}
