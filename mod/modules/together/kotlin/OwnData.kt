package dev.omega24.geode.module.together

import com.google.gson.JsonElement
import com.google.gson.JsonParser
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers
import java.time.Duration
import java.time.OffsetDateTime
import java.time.ZoneId

/** All that a server keeps of you: to read it, and to have it gone. Each waits for the network, and fails with an [IOException]. */
class OwnData(private val server: URI, private val token: String) {
    fun read(): String = ask("GET")

    fun delete() {
        ask("DELETE")
    }

    private fun ask(how: String): String {
        val request = HttpRequest
            .newBuilder(server.resolve("/v1/me"))
            .timeout(LONGEST)
            .header("Authorization", "Bearer $token")
            .method(how, HttpRequest.BodyPublishers.noBody())
            .build()
        val answer = HttpClient.newBuilder().connectTimeout(LONGEST).build().use {
            it.send(request, BodyHandlers.limiting(BodyHandlers.ofString(), MOST))
        }
        if (answer.statusCode() !in GOOD) throw IOException("the server answers ${answer.statusCode()}")
        return answer.body()
    }

    companion object {
        private val LONGEST = Duration.ofSeconds(10)
        private val GOOD = 200..299
        private const val MOST = 16L * 1024 * 1024

        /** What stands in the answer, in words. The copy has all of it. An [IllegalArgumentException] for another form. */
        fun words(text: String): List<String> = try {
            val all = JsonParser.parseString(text).asJsonObject
            val goals = all["goals"].asJsonArray.map { it.asJsonObject }
            val pcs = all["pcs"].asJsonArray.size()
            listOf(
                "Account" to all["account"].asString,
                "Signed in until" to (all["signedInUntil"].takeUnless(JsonElement::isJsonNull)?.let(::date) ?: "no"),
                "Keys of your PCs" to "$pcs",
                "Shared goals" to "${goals.size}, made by you: ${goals.count { it["isMine"].asBoolean }}",
                "What you gained for them, locked" to "${goals.count { !it["report"].isJsonNull }}",
            ).map { (name, value) -> "§7$name: §f${value.replace("§", "")}" }
        } catch (e: RuntimeException) {
            throw IllegalArgumentException("an answer that Geode cannot read", e)
        }

        private fun date(json: JsonElement) =
            "${OffsetDateTime.parse(json.asString).atZoneSameInstant(ZoneId.systemDefault()).toLocalDate()}"
    }
}
