package dev.omega24.geode.module.menu

import dev.omega24.geode.core.readCount
import dev.omega24.geode.data.HypixelValues
import kotlin.math.floor
import kotlin.math.pow

/** What the text of a perk in the tree of HotM or HotF says. */
class Perk(val name: String, lore: List<String>) {
    private val steps = LEVEL.find(lore.firstOrNull().orEmpty())?.groupValues
    private val price = lore
        .dropWhile { it != "Cost" }
        .getOrNull(1)
        ?.let(PRICE::find)
        ?.groupValues

    /** What the next level costs, and in what: `Mithril Powder`, `Token of the Mountain`. */
    val cost = price?.get(1)?.let(::readCount) ?: 0
    val coin = price?.get(2).orEmpty()

    val isTier = TIER.matches(name)
    val isLocked = coin.startsWith("Token") || lore.any { it.startsWith("Requires ") }
    val isReady = lore.any { it == "Click to unlock!" }
    val isOff = lore.any { it == "DISABLED" || it == "Right-click to enable!" }
    val level = if (isLocked) 0 else steps?.get(1)?.toInt() ?: 1

    /** The text names the highest level only until you have reached it. */
    val most = steps?.get(2)?.toIntOrNull()
    val isFull = !isLocked && (most == null || level >= most)
    val share = if (isLocked) 0f else level.toFloat() / (most ?: level).coerceAtLeast(1)

    private fun cost(level: Int): Long {
        if (name == "Mining Master") return floor((level + 7.0).pow(5)).toLong()
        return floor((level + 1.0).pow(POWERS[name] ?: return -1)).toLong()
    }

    /** What all levels up to [wanted] cost; null when what we know does not agree with the price in the menu. */
    fun costTo(wanted: Int): Long? {
        if (isLocked || isFull || cost == 0L || cost(level + 1) != cost) return null
        return (level + 1..wanted).sumOf(::cost)
    }

    /** The level that [powder] is enough for. */
    fun levelFor(powder: Long): Int {
        var left = powder
        var reached = level
        while (reached < (most ?: 0)) {
            left -= cost(reached + 1)
            if (left < 0) break
            reached++
        }
        return reached
    }

    companion object {
        private val LEVEL by HypixelValues.pattern("items.perk_level")
        private val PRICE by HypixelValues.pattern("items.price")
        val TIER by HypixelValues.pattern("items.tier")

        /** A level costs `(level + 1) ^ power`. From HotmData and HotfData of SkyHanni (LGPL-2.1). */
        private val POWERS = mapOf(
            "Mining Speed" to 3.0,
            "Mining Fortune" to 3.05,
            "Titanium Insanium" to 3.1,
            "Luck of the Cave" to 3.07,
            "Efficient Miner" to 2.6,
            "Quick Forge" to 3.2,
            "Old-School" to 4.0,
            "Professional" to 2.3,
            "Mole" to 2.17883,
            "Gem Lover" to 4.0,
            "Seasoned Mineman" to 2.3,
            "Fortunate Mineman" to 3.2,
            "Blockhead" to 4.0,
            "Keep It Cool" to 3.07,
            "Lonesome Miner" to 3.07,
            "Great Explorer" to 4.0,
            "Powder Buff" to 3.2,
            "Speedy Mineman" to 3.2,
            "Subterranean Fisher" to 3.07,
            "No Stone Unturned" to 3.05,
            "Strong Arm" to 2.3,
            "Steady Hand" to 2.6,
            "Warm Heart" to 3.1,
            "Surveyor" to 4.0,
            "Metal Head" to 4.0,
            "Rags to Riches" to 3.05,
            "Eager Adventurer" to 2.3,
            "Crystalline" to 3.3,
            "Gifts from the Departed" to 2.45,
            "Dead Man's Chest" to 3.2,
            "Vanguard Seeker" to 3.1,
            "Sweep" to 3.0,
            "Foraging Fortune" to 3.105,
            "Strength Boost" to 3.1,
            "Speed Boost" to 3.1,
            "Luck of the Forest" to 3.07,
            "Deep Waters" to 2.9,
            "Efficient Forager" to 2.6,
            "Collector" to 2.9,
            "Forest Strength" to 3.4,
            "Hunter's Luck" to 3.2,
            "Galatea's Might" to 3.2,
            "Essence Fortune" to 3.2,
            "Forest Speed" to 3.4,
            "Half Empty" to 4.1,
            "Ricochet" to 5.5,
            "Half Full" to 4.1,
        )
    }
}
