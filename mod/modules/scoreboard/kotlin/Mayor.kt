package dev.omega24.geode.module.scoreboard

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.log
import dev.omega24.geode.data.Web
import dev.omega24.geode.hud.CardRow
import net.minecraft.client.Minecraft
import java.util.concurrent.CompletableFuture

/** The mayor, the minister and what they do, from the public list of Hypixel. It is read only while the line is on. */
class Mayor(private val changed: () -> Unit) {
    private var rows = emptyList<CardRow>()
    private var next = 0L

    /** What was read last; an old answer is asked for again. */
    fun rows(): List<CardRow> {
        if (!Web.isOff && Dates.now() >= next) load()
        return rows
    }

    private fun load() {
        next = Dates.now() + RETRY
        CompletableFuture.supplyAsync { read(Web.text(ADDRESS)) }.whenCompleteAsync({ new, error ->
            if (error != null) return@whenCompleteAsync log.warn("The mayor cannot be read: {}", error.message)
            next = Dates.now() + KEPT
            rows = new
            changed()
        }, Minecraft.getInstance())
    }

    companion object {
        private const val ADDRESS = "https://api.hypixel.net/v2/resources/skyblock/election"
        private const val RETRY = 10 * 60_000L
        private const val KEPT = 60 * 60_000L

        fun read(text: String): List<CardRow> {
            val mayor = JsonParser.parseString(text).asJsonObject.getAsJsonObject("mayor") ?: return emptyList()
            val perks = mayor.getAsJsonArray("perks")?.map { perk(it.asJsonObject) }.orEmpty()
            val minister = mayor.getAsJsonObject("minister")
            return listOf(CardRow("§eMayor", "§a${name(mayor)}")) + perks + if (minister == null) {
                emptyList()
            } else {
                listOf(CardRow("§eMinister", "§a${name(minister)}")) +
                    listOfNotNull(minister.getAsJsonObject("perk")?.let(::perk))
            }
        }

        private fun name(of: JsonObject) = of["name"].asString

        private fun perk(of: JsonObject) = CardRow("§f${name(of)}").apply {
            of["description"]?.asString?.takeIf(String::isNotEmpty)?.let { hint = listOf("§7$it") }
        }
    }
}
