package dev.omega24.geode.data

import com.google.gson.JsonParser
import it.unimi.dsi.fastutil.longs.LongHeapPriorityQueue
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import java.io.Reader

/** A place on the map of an island. [at] is the block of your eyes there. */
class NamedSpot(val name: String, val tags: Set<String>, val at: BlockPos)

/** The ways of one island: places, and which one you can reach from which. The maps are from SkyHanni-REPO (MIT). */
class Graph private constructor(val spots: List<NamedSpot>, private val ahead: Links, private val back: Links) {
    /** For each place, the ones that it is joined to, all in one row. */
    private class Links(val start: IntArray, val to: IntArray, val length: FloatArray)

    /** How far each place is from the goal, and the next place on the way there; -1 at the goal and where no way is. */
    class Way(val left: FloatArray, private val next: IntArray) {
        fun from(spot: Int): List<Int> = generateSequence(spot) { next[it].takeIf { place -> place >= 0 } }.toList()
    }

    /** Indexes in [spots], the nearest first. */
    fun nearest(at: Vec3, count: Int): List<Int> {
        val near = IntArray(count)
        val far = DoubleArray(count) { Double.MAX_VALUE }
        for (i in spots.indices) {
            val distance = spots[i].at.distToCenterSqr(at)
            if (distance >= far[count - 1]) continue
            var place = count - 1
            while (place > 0 && far[place - 1] > distance) {
                far[place] = far[place - 1]
                near[place] = near[place - 1]
                place--
            }
            far[place] = distance
            near[place] = i
        }
        return near.take(minOf(count, spots.size))
    }

    /** The way to [goal] from every place, so leaving the way needs no new search. */
    fun to(goal: Int) = search(goal, back)

    /** How far every place is from [start]. */
    fun from(start: Int): FloatArray = search(start, ahead).left

    /** Dijkstra's algorithm. */
    private fun search(start: Int, links: Links): Way {
        val left = FloatArray(spots.size) { Float.MAX_VALUE }
        val next = IntArray(spots.size) { -1 }
        val open = LongHeapPriorityQueue()
        left[start] = 0f
        open.enqueue(start.toLong())
        while (!open.isEmpty) {
            val first = open.dequeueLong()
            val spot = first.toInt()
            // An older, longer way to a place that is done.
            if (Float.fromBits((first ushr 32).toInt()) > left[spot]) continue
            for (i in links.start[spot]..<links.start[spot + 1]) {
                val length = left[spot] + links.length[i]
                val to = links.to[i]
                if (length >= left[to]) continue
                left[to] = length
                next[to] = spot
                // The bits of positive floats sort as the floats do.
                open.enqueue((length.toRawBits().toLong() shl 32) or to.toLong())
            }
        }
        return Way(left, next)
    }

    companion object {
        /** `{"5":{"Position":"1:70:2","Name":"Bank","Tags":["npc"],"Neighbours":{"7":3.16}}}`, in any order of numbers. */
        fun read(json: Reader): Graph {
            val all = JsonParser.parseReader(json).asJsonObject
            val index = all.keySet().withIndex().associate { it.value to it.index }
            val spots = ArrayList<NamedSpot>(all.size())
            val links = ArrayList<Triple<Int, Int, Float>>(all.size() * 3)
            for ((key, value) in all.entrySet()) {
                val spot = value.asJsonObject
                val (x, y, z) = spot["Position"].asString.split(':').map { it.toDouble().toInt() }
                val tags = spot["Tags"]
                    ?.asJsonArray
                    ?.map { it.asString }
                    ?.toSet()
                    .orEmpty()
                spots +=
                    NamedSpot(spot["Name"]?.asString?.takeIf { it != "no_area" }.orEmpty(), tags, BlockPos(x, y, z))
                for ((to, length) in spot["Neighbours"]?.asJsonObject?.entrySet().orEmpty()) {
                    links += Triple(index.getValue(key), index[to] ?: continue, length.asFloat)
                }
            }
            return Graph(
                spots,
                links(spots.size, links, { it.first }, { it.second }),
                links(spots.size, links, { it.second }, { it.first }),
            )
        }

        private fun links(
            size: Int,
            all: List<Triple<Int, Int, Float>>,
            from: (Triple<Int, Int, Float>) -> Int,
            to: (Triple<Int, Int, Float>) -> Int,
        ): Links {
            val sorted = all.sortedBy(from)
            val start = IntArray(size + 1)
            for (link in sorted) start[from(link) + 1]++
            for (i in 1..size) start[i] += start[i - 1]
            return Links(start, IntArray(sorted.size) { to(sorted[it]) }, FloatArray(sorted.size) { sorted[it].third })
        }
    }
}
