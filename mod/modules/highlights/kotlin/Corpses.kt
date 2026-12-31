package dev.omega24.geode.module.highlights

import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Waypoint
import net.minecraft.core.BlockPos

/**
 * The corpses of a mineshaft that you have seen. They do not move, so a square stays on each until you open it: a place
 * that you know, not a view through walls. After CorpseFinder of Skyblocker (LGPL-3.0).
 */
class Corpses {
    private class Corpse(val kind: String, val mark: Waypoint)

    private val seen = HashMap<BlockPos, Corpse>()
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
        val kind = kind(helmet) ?: return
        if (isInSight && at !in opened && at !in seen) {
            seen[at] =
                Corpse(
                    kind,
                    Waypoint("${kind.lowercase().replaceFirstChar(Char::uppercase)} corpse", at.above(), color),
                )
            marks = seen.values.map { it.mark }
        }
        seen[at]?.mark?.isSilent = isInSight
    }

    /** `LAPIS CORPSE LOOT!` is about the nearest one of its kind. */
    fun hear(line: String, me: BlockPos) {
        val kind = OPENED.find(line)?.groupValues?.get(1) ?: return
        val at = seen.filterValues { it.kind == kind }.keys.minByOrNull(me::distSqr) ?: return
        seen -= at
        opened += at
        marks = seen.values.map { it.mark }
    }

    companion object {
        private val OPENED by HypixelValues.pattern("mining.corpse_opened")

        /** One for each of [KINDS]: what it wears on the head. */
        private val HELMETS by HypixelValues.patterns("mining.corpse_helmets")

        /** From CorpseType of Skyblocker (LGPL-3.0). */
        private val KINDS = listOf("LAPIS", "UMBER", "TUNGSTEN", "VANGUARD")

        /** Null for a stand that is no corpse. */
        fun kind(helmet: String) = KINDS.getOrNull(HELMETS.indexOfFirst { it.matches(helmet) })
    }
}
