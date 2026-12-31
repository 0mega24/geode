package dev.omega24.geode.data

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.core.log
import dev.omega24.geode.core.withoutSign
import java.io.IOException
import java.util.concurrent.CompletableFuture
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.moveTo
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** What an NPC pays for an item, from Hypixel's public item list. By name, because the sack messages have no ids. */
object NpcPrices {
    private const val SOURCE = "https://api.hypixel.net/v2/resources/skyblock/items"
    private const val DAY = 24 * 60 * 60 * 1000L
    private val CODE = Regex("§.|%%\\w+%%")
    private val file by lazy { dataDir.resolve("npc-prices.json") }

    @Volatile
    private var prices = emptyMap<String, Double>()

    /** 0 for what no NPC buys. [name] may have `§` colours. */
    fun of(name: String) = prices[key(name)] ?: 0.0

    /** Reads the saved prices, and new ones when they are older than a day. */
    fun open() {
        CompletableFuture
            .runAsync {
                if (file.exists()) prices = Gson().fromJson(file.readText(), MAP)
                val isOld = !file.exists() || System.currentTimeMillis() - file.getLastModifiedTime().toMillis() > DAY
                if (isOld && !Web.isOff) save(read(Web.text(SOURCE)))
            }.exceptionally {
                log.warn("No new NPC prices: {}", it.toString())
                null
            }
    }

    private fun save(new: Map<String, Double>) {
        if (new.isEmpty()) throw IOException("the item list has no prices")
        file.parent.createDirectories()
        val part = file.resolveSibling("${file.fileName}.part")
        part.writeText(Gson().toJson(new))
        part.moveTo(file, overwrite = true)
        prices = new
    }

    fun read(json: String): Map<String, Double> {
        val out = HashMap<String, Double>()
        for (item in JsonParser.parseString(json).asJsonObject.getAsJsonArray("items")) {
            val all = item.asJsonObject
            val price = all.get("npc_sell_price")?.asDouble ?: continue
            // Some names are there twice, such as an item and its form for a quest. The lower price promises less.
            out.merge(key(all.get("name").asString), price, ::minOf)
        }
        return out
    }

    private fun key(name: String) = name
        .replace(CODE, "")
        .trim()
        .withoutSign
        .lowercase()

    private val MAP = object : TypeToken<Map<String, Double>>() {}
}
