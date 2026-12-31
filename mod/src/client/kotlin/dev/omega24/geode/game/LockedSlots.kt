package dev.omega24.geode.game

/**
 * What stands in `kept.json`. An item is kept everywhere. Slots and pairs are those of one inventory: each profile has
 * its own, and the Rift another one. Every one of them starts with what was locked before they were apart.
 */
class LockedSlots {
    class Locks(val slots: MutableSet<Int> = mutableSetOf(), val pairs: MutableMap<Int, Int> = mutableMapOf())

    val items = mutableSetOf<String>()
    private val slots = mutableSetOf<Int>()

    /** Any slot, and the one in the hotbar that it changes places with. */
    private val pairs = mutableMapOf<Int, Int>()
    private val places = mutableMapOf<String, Locks>()

    /** The profile that you played on last. It counts until Hypixel has told which one it is, so no lock is open then. */
    private var last = ""

    fun at(profile: String, isRift: Boolean): Locks {
        if (profile.isNotEmpty()) last = profile
        if (last.isEmpty()) return Locks(slots, pairs)
        val name = if (isRift) "$last, Rift" else last
        return places.getOrPut(name) { Locks(slots.toMutableSet(), pairs.toMutableMap()) }
    }
}
