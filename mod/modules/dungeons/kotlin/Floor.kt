package dev.omega24.geode.module.dungeons

import dev.omega24.geode.data.HypixelValues

/** A floor of the Catacombs, with what its score asks for: the numbers of DungeonScore of Skyblocker (LGPL-3.0). */
enum class Floor(
    /** The share of all secrets, in percent, that gives the full points. */
    val secrets: Int,
    /** How many seconds a run may take before it costs points. */
    val seconds: Int,
) {
    E(30, 1200),
    F1(30, 600),
    F2(40, 600),
    F3(50, 600),
    F4(60, 720),
    F5(70, 600),
    F6(85, 720),
    F7(100, 840),
    M1(100, 480),
    M2(100, 480),
    M3(100, 480),
    M4(100, 480),
    M5(100, 480),
    M6(100, 600),
    M7(100, 840),
    ;

    private val number get() = if (this == E) 0 else name.drop(1).toInt()
    val hasMimic get() = number >= 6

    /** All rooms end at -7; the boss waits behind that. The corners are those of Odin (BSD-3-Clause). */
    fun isBossRoom(x: Double, z: Double) = when (number) {
        1 -> x > -71 && z > -39
        2, 3, 4 -> x > -39 && z > -39
        5, 6 -> x > -39 && z > -7
        7 -> x > -7 && z > -7
        else -> false
    }

    companion object {
        private val AREA by HypixelValues.pattern("dungeon.floor")

        /** From the area on the sidebar, such as `The Catacombs (F7)`. */
        fun of(area: String) = AREA.find(area)?.let { valueOf(it.groupValues[1]) }
    }
}
