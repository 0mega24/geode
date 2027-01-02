package dev.omega24.geode.together

import com.google.gson.JsonElement
import dev.omega24.geode.together.ServerConnection.ConnectionState
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpRequest.BodyPublishers
import java.net.http.HttpResponse.BodyHandlers
import java.time.Duration

/** How long any answer of the server may take. */
internal val ANSWER: Duration = Duration.ofSeconds(10)
internal const val UNKNOWN = 401

/**
 * Who plays. [join] tells Mojang what we join, and throws an [IOException] when that fails. The Minecraft token stays in
 * there and never gets to the [ServerConnection].
 */
class Player(val name: String, val id: String, val join: (String) -> Unit)

/** What is left of the last sign-in: its [token], and the company [behind] which the server stands, if the player has read of it. */
class Signed(val token: String? = null, val behind: String = "")

/** To ask again changes nothing. */
internal class SignInEnded(val state: ConnectionState, why: String) : IOException(why)

/** Gets a token for the account of the [player]. */
internal class SignIn(
    private val address: URI,
    private val player: Player,
    private val signed: Signed,
    private val http: HttpClient,
) {
    @Volatile
    var behind = signed.behind
        private set
    private var wasIn = signed.token != null

    /** [mayJoin] comes before Mojang is asked, and throws when it must not be. Only then the server hears who plays. */
    fun ask(mayJoin: () -> Unit): String {
        val asked = ask("/v1/login", BodyPublishers.noBody(), REFUSED)
        val word = Messages.word(asked)
        behind = Messages.behind(asked)
        if (behind.isNotEmpty() && behind != signed.behind) {
            throw SignInEnded(ConnectionState.BEHIND, "the player has not read that $behind stands before the server")
        }
        mayJoin()
        player.join(Messages.join(address.authority.lowercase(), word))
        val check = Messages.check(player.name, player.id, word, wasIn)
        val ends = if (wasIn) REFUSED + DELETED else REFUSED
        return Messages.token(ask("/v1/login/check", BodyPublishers.ofString("$check"), ends)).also { wasIn = true }
    }

    /** What the status in [ends] mean only our server can say. Any other page on its address may answer with the same. */
    private fun ask(
        path: String,
        body: HttpRequest.BodyPublisher,
        ends: Map<Int, Pair<ConnectionState, String>>,
    ): JsonElement {
        val request = HttpRequest
            .newBuilder(address.resolve(path))
            .timeout(ANSWER)
            .POST(body)
            .build()
        val answer = http.send(request, BodyHandlers.limiting(BodyHandlers.ofString(), LONGEST_ANSWER))
        val status = answer.statusCode()
        ends[status]?.let { (state, why) -> throw SignInEnded(state, why) }
        if (status !in GOOD) throw IOException("the server answers $status")
        return Messages.parse(answer.body())
    }

    private companion object {
        val GOOD = 200..299
        val REFUSED = mapOf(UNKNOWN to (ConnectionState.REFUSED to "the server does not let this account in"))
        val DELETED = mapOf(410 to (ConnectionState.DELETED to "all about this account was deleted"))
        const val LONGEST_ANSWER = 64L * 1024
    }
}
