package dev.omega24.geode.module.nucleus

import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

/**
 * The parts of the Crystal Hollows, the crystal that you get in each and where the compass leads. After
 * WishingCompassSolver of Skyblocker (LGPL-3.0). The nucleus lies on corners of the others, so it is first.
 */
enum class Zone(private val box: AABB, private val crystal: String) {
    NUCLEUS(AABB(462.0, 63.0, 461.0, 564.0, 181.0, 565.0), "none"),
    JUNGLE(AABB(201.0, 63.0, 201.0, 513.0, 189.0, 513.0), "Amethyst"),
    MITHRIL(AABB(512.0, 63.0, 201.0, 824.0, 189.0, 513.0), "Jade"),
    GOBLIN(AABB(201.0, 63.0, 512.0, 513.0, 189.0, 824.0), "Amber"),
    PRECURSOR(AABB(512.0, 63.0, 512.0, 824.0, 189.0, 824.0), "Sapphire"),
    MAGMA(AABB(201.0, 30.0, 201.0, 824.0, 64.0, 824.0), "Topaz"),
    ;

    /** What the compass of this part leads to. Without the widgets in [tab] it can be one of two. */
    fun target(at: Vec3, tab: List<String>, hasKey: Boolean): String {
        val state = tab.firstOrNull { it.trim().startsWith("$crystal: ") }
        val isDone = state != null && "Not Found" !in state
        if (isDone || !box.inflate(FAR, 0.0, FAR).contains(at)) return UNKNOWN
        return when (this) {
            NUCLEUS -> UNKNOWN
            JUNGLE -> if (hasKey) TEMPLE else "Odawa"
            MITHRIL -> "Mines of Divan"
            GOBLIN -> ruler(tab)
            PRECURSOR -> "Precursor City"
            MAGMA -> "Khazad-dûm"
        }
    }

    private fun ruler(tab: List<String>) = when {
        tab.any { it.trim().startsWith("King's Scent") } -> "Goblin Queen"
        tab.any { it.trim().startsWith("Active Effects:") } -> "King Yolkar"
        else -> "Goblin Queen or King Yolkar"
    }

    companion object {
        const val UNKNOWN = "Wishing Compass target"
        const val TEMPLE = "Jungle Temple"

        /** The compass leads to the middle of the temple. */
        val TEMPLE_DOOR = Vec3(-57.0, 36.0, -21.0)
        private const val FAR = 100.0
        private val ALL = AABB(201.0, 30.0, 201.0, 824.0, 189.0, 824.0)

        fun of(at: Vec3) = entries.firstOrNull { it.box.contains(at) } ?: NUCLEUS

        fun isInHollows(at: Vec3) = ALL.contains(at)
    }
}
