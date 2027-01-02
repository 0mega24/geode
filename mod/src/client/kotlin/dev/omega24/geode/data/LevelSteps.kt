package dev.omega24.geode.data

import com.google.gson.JsonObject

/**
 * What each level takes from the one before it. Past the last of [steps] the game has no more, and [next] makes one of
 * the step before, which other tools mostly take as it is.
 */
class LevelSteps(
    private val steps: List<Long>,
    private val next: (level: Int, step: Long) -> Long = { _, step -> step },
) {
    /** Where an amount stands: at [level], with [now] of [step] to the next one. */
    class Reached(val level: Int, val now: Double, val step: Long) {
        val share get() = (now / step).toFloat()
    }

    init {
        require(steps.isNotEmpty() && steps.last() > 0) { "Without a last step nothing ends" }
    }

    fun at(amount: Double): Reached {
        var left = amount
        var level = 0
        var step = steps[0]
        while (left >= step) {
            left -= step
            level++
            step = after(level, step)
        }
        return Reached(level, left, step)
    }

    /** All that one has at [level] and with [share] of the next one. */
    fun amount(level: Int, share: Double = 0.0): Double {
        var amount = 0.0
        var step = steps[0]
        for (reached in 1..level) {
            amount += step
            step = after(reached, step)
        }
        return amount + step * share
    }

    private fun after(level: Int, step: Long) = steps.getOrNull(level) ?: next(level, step)
}

/** From `constants/leveling.json` of the item data, where the Catacombs go on with 200,000,000 each. */
fun levelSteps(json: JsonObject): Map<String, LevelSteps> = listOf(
    "Catacombs" to "catacombs",
    "Runecrafting" to "runecrafting_xp",
    "Social" to "social",
).associate { (name, key) -> name to LevelSteps(json.longs(key)) }

/** From `constants/garden.json`: each crop by an id such as `NETHER_WART`, and the garden itself. */
fun cropSteps(json: JsonObject): Map<String, LevelSteps> {
    val crops = json.getAsJsonObject("crop_milestones")
    return crops.keySet().associateWith { LevelSteps(crops.longs(it)) } +
        ("Garden Level" to LevelSteps(json.longs("garden_exp")))
}

internal fun JsonObject.longs(key: String) = getAsJsonArray(key)?.map { it.asLong }.orEmpty()
