package dev.omega24.geode.module.together

import com.google.gson.JsonPrimitive
import dev.omega24.geode.together.ACCOUNT
import dev.omega24.geode.together.Messages
import dev.omega24.geode.together.field
import dev.omega24.geode.together.list
import dev.omega24.geode.together.text
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse.BodyHandlers
import java.time.Duration

/** [done] comes in every case, also after a fault that nobody thought of; that one goes on to the log. */
fun answered(ask: () -> List<String>, done: (isDone: Boolean, said: List<String>) -> Unit) {
    var isDone = false
    var said = listOf("§cThat did not work. §7The log says why")
    try {
        said = ask()
        isDone = true
    } catch (e: IOException) {
        said = listOf("§cThat did not work: §7${e.message.orEmpty()}")
    } catch (e: IllegalArgumentException) {
        said = listOf("§c${e.message.orEmpty()}")
    } finally {
        done(isDone, said)
    }
}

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
        fun words(text: String): List<String> {
            val all = Messages.parse(text)
            val goals = all.list("goals", MOST_GOALS)
            val isSignedIn = !all.field("signedInUntil").isJsonNull
            return listOf(
                "Account" to all.text("account", ACCOUNT),
                "Signed in until" to if (isSignedIn) all.text("signedInUntil", DATE).take(DAY) else "no",
                "Keys of your PCs" to "${all.list("pcs", MOST_PCS).size()}",
                "Shared goals" to
                    "${goals.size()}, made by you: ${goals.count { it.field("isMine") == JsonPrimitive(true) }}",
                "What you gained for them, locked" to "${goals.count { !it.field("report").isJsonNull }}",
            ).map { (name, value) -> "§7$name: §f$value" }
        }

        private val DATE = Regex("""\d{4}-\d\d-\d\dT[0-9:.+Z-]+""")
        private const val DAY = 10
        private const val MOST_GOALS = 1000
        private const val MOST_PCS = 100
    }
}
