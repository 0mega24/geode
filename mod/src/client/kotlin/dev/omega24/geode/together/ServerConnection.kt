package dev.omega24.geode.together

import com.google.gson.JsonElement
import java.io.IOException
import java.io.InputStream
import java.io.Reader
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpRequest.BodyPublishers
import java.net.http.HttpResponse
import java.net.http.HttpResponse.BodyHandlers
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Who plays. [join] tells Mojang what we join, and throws an [IOException] when that fails. The Minecraft token stays in
 * there and never gets to the [ServerConnection].
 */
class Player(val name: String, val id: String, val join: (String) -> Unit)

/**
 * How long to wait: between two messages, at most after failures, for a sign of life, between two questions to Mojang,
 * and between two looks at the shared goals. Mojang takes about 6 joins in 30 seconds from one player, and joining Hypixel needs them too. A test waits less.
 */
class Waits(
    val between: Duration = Duration.ofSeconds(1),
    val longest: Duration = Duration.ofMinutes(1),
    val silence: Duration = Duration.ofSeconds(50),
    val signIn: Duration = Duration.ofMinutes(1),
    val goals: Duration = Duration.ofMinutes(1),
)

/**
 * Tells the server what I saw and hears what the party saw, over a line that may break at any time. It works on threads
 * of its own: the game calls [enter] and [see] and reads [facts], and none of these waits for the network.
 *
 * [token] is the one from last time, and [keep] stores a new one. It belongs to this [address] only.
 * [now] counts nanoseconds from any start. The [goals] go over the same line, whenever it is there.
 */
class ServerConnection(
    private val address: URI,
    private val player: Player,
    @Volatile private var token: String? = null,
    private val keep: (String) -> Unit = {},
    private val log: (String) -> Unit = {},
    private val waits: Waits = Waits(),
    private val now: () -> Long = System::nanoTime,
    private val goals: SharedGoals? = null,
) : AutoCloseable {
    enum class ConnectionState { APART, TOGETHER, REFUSED }

    private class Refused : IOException("the server does not let this account in")

    val facts = PartyFacts(player.id)

    @Volatile
    var state = ConnectionState.APART
        private set

    private val http = HttpClient.newBuilder().connectTimeout(ANSWER).build()
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private val closed = CountDownLatch(1)
    private var greeted: PartyRun? = null
    private var line: InputStream? = null
    private var askedMojang: Long? = null
    private var askedGoals: Long? = null

    @Volatile
    private var isAlive = false

    init {
        val isHere = address.scheme == "http" && address.host in HERE
        require(address.scheme == "https" || isHere) { "Only https, but for a server on this PC" }
        require(address.host != null && address.userInfo == null) { "This is no address of a server" }
        for (work in listOf(::listen, ::speak, ::watch, ::share)) Thread.ofVirtual().name("geode-together").start(work)
    }

    /**
     * At each change of the place or the party. Null when there is none, and as soon as the game begins to join a
     * server: then Mojang is not asked for us. A crowd is no party.
     */
    fun enter(run: PartyRun?) = lock.withLock {
        facts.enter(run?.takeIf { it.party.size <= MOST_MEMBERS })
        if (state == ConnectionState.REFUSED) state = ConnectionState.APART
        if (facts.run == null) line?.close()
        changed.signalAll()
    }

    fun see(fact: Fact) {
        if (facts.see(fact)) lock.withLock { changed.signalAll() }
    }

    override fun close() {
        closed.countDown()
        lock.withLock { changed.signalAll() }
        http.shutdownNow()
    }

    private fun listen() = eachTime(
        { facts.run != null && state != ConnectionState.REFUSED && (token != null || maySignIn()) },
    ) {
        val pass = token ?: signIn()
        val answer = http.send(request("/v1/party", pass).build(), BodyHandlers.ofInputStream())
        answer.body().use { body ->
            accept(answer, pass)
            try {
                open(body)
                body.reader().buffered().let { generateSequence { it.shortLine() }.forEach(::hear) }
            } catch (e: IOException) {
                log("The line to the server broke: ${e.message}")
            } finally {
                lock.withLock { state = ConnectionState.APART }
            }
        }
    }

    /** All is said again, as the server may have started anew and know nothing. */
    private fun open(body: InputStream) = lock.withLock {
        isAlive = true
        line = body
        greeted = null
        facts.sayAllAgain()
        state = ConnectionState.TOGETHER
        changed.signalAll()
    }

    private fun hear(text: String) {
        isAlive = true
        if (!text.startsWith(DATA)) return
        try {
            facts.take(Messages.told(Messages.parse(text.removePrefix(DATA))))
        } catch (e: IllegalArgumentException) {
            log("A message of the server is left out: ${e.message}")
        }
    }

    private fun speak() = eachTime(
        { state == ConnectionState.TOGETHER && facts.next(1)?.let { it.run != greeted || it.facts.any() } == true },
    ) {
        val say = facts.next(MOST_AT_ONCE)
        val pass = token
        if (say != null && pass != null) {
            accept(
                http.send(request("/v1/party", pass).POST(json(Messages.say(say))).build(), BodyHandlers.discarding()),
                pass,
            )
            facts.said(say)
            lock.withLock { greeted = say.run }
        }
    }

    /** Others see my part a minute later, which is soon enough; what the player asks for goes at once. */
    private fun share() = eachTime(
        {
            goals != null && state == ConnectionState.TOGETHER &&
                (goals.request != null || isOver(waits.goals, askedGoals))
        },
    ) {
        val pass = token
        if (goals != null && pass != null) {
            generateSequence { goals.request }.forEach {
                aboutGoals(pass, it)
                goals.sent(it)
            }
            aboutGoals(pass, GoalRequest("GET", ""))?.let { goals.hear(Messages.sharedGoals(it)) }
            for ((id, report) in goals.reports) {
                aboutGoals(pass, GoalRequest("POST", "/$id/me", Messages.report(report)))
                    ?.let { goals.answered(report, Messages.shared(it)) }
            }
            askedGoals = now()
        }
    }

    /** Null when there is nothing to say, or when the server will never take it, as with a goal that has ended. */
    private fun aboutGoals(pass: String, ask: GoalRequest): JsonElement? {
        val answer = http.send(
            request("/v1/shared${ask.path}", pass)
                .method(ask.method, ask.body?.let(::json) ?: BodyPublishers.noBody())
                .build(),
            BodyHandlers.limiting(BodyHandlers.ofString(), LONGEST_LINE.toLong()),
        )
        if (answer.statusCode() in NEVER) {
            log("The server does not take this for a goal: ${answer.statusCode()} ${answer.body().trim()}")
            return null
        }
        accept(answer, pass)
        return answer.body().takeIf { it.isNotEmpty() }?.let(Messages::parse)
    }

    /** A dead line looks like a silent one, but the server says something every 20 seconds. */
    private fun watch() {
        while (!isClosedAfter(waits.silence)) {
            lock.withLock { if (state == ConnectionState.TOGETHER && !isAlive) line?.close() }
            isAlive = false
        }
    }

    /** However the last one ended: two games with one account take the token from each other again and again. */
    private fun maySignIn() = isOver(waits.signIn, askedMojang)

    private fun isOver(wait: Duration, since: Long?) = since == null || now() - since >= wait.toNanos()

    private fun signIn(): String {
        val word = Messages.word(ask("/v1/login", BodyPublishers.noBody()))
        if (facts.run == null) throw IOException("no sign-in while the game is on no server")
        askedMojang = now()
        player.join(Messages.join(address.authority.lowercase(), word))
        val new = Messages.token(ask("/v1/login/check", json(Messages.check(player.name, player.id, word))))
        token = new
        keep(new)
        return new
    }

    private fun ask(path: String, body: HttpRequest.BodyPublisher): JsonElement {
        val answer =
            http.send(request(path).POST(body).build(), BodyHandlers.limiting(BodyHandlers.ofString(), LONGEST_ANSWER))
        if (answer.statusCode() == UNKNOWN) throw Refused()
        accept(answer, null)
        return Messages.parse(answer.body())
    }

    private fun request(path: String, pass: String? = null) = HttpRequest
        .newBuilder(address.resolve(path))
        .timeout(ANSWER)
        .apply {
            if (pass != null) header("Authorization", "Bearer $pass")
        }

    private fun json(body: JsonElement) = BodyPublishers.ofString(body.toString())

    /** A token that is no longer good ends the line, and the next one begins with a new sign-in. */
    private fun accept(answer: HttpResponse<*>, pass: String?) {
        if (answer.statusCode() == UNKNOWN) {
            lock.withLock {
                if (token == pass) token = null
                line?.close()
            }
        }
        if (answer.statusCode() !in GOOD) throw IOException("the server answers ${answer.statusCode()}")
    }

    /** Does [work] whenever [isDue], which may come with time alone, not more often than [Waits.between], and waits longer after each failure. */
    private fun eachTime(isDue: () -> Boolean, work: () -> Unit) {
        var wait: Duration
        var next = waits.between
        do {
            lock.withLock {
                while (!isDue() && !isClosedAfter(Duration.ZERO)) {
                    changed.await(waits.between.toNanos(), TimeUnit.NANOSECONDS)
                }
            }
            if (isClosedAfter(Duration.ZERO)) return
            wait = next
            next = minOf(wait.multipliedBy(2), waits.longest)
            if (succeeds(work)) {
                wait = waits.between
                next = wait
            }
        } while (!isClosedAfter(wait))
    }

    private fun succeeds(work: () -> Unit): Boolean {
        try {
            work()
            return true
        } catch (e: Refused) {
            lock.withLock { state = ConnectionState.REFUSED }
            log("No sharing: ${e.message}")
        } catch (e: IOException) {
            log("No answer from the server: ${e.message}")
        } catch (e: IllegalArgumentException) {
            log("The server says what we do not understand: ${e.message}")
        }
        return false
    }

    private fun isClosedAfter(wait: Duration) = closed.await(wait.toNanos(), TimeUnit.NANOSECONDS)

    private fun Reader.shortLine(): String? {
        val text = StringBuilder()
        while (true) {
            val next = read()
            if (next < 0) return null
            if (next == '\n'.code) return text.toString()
            if (text.length == LONGEST_LINE) throw IOException("a line without an end")
            text.append(next.toChar())
        }
    }

    private companion object {
        val HERE = setOf("localhost", "127.0.0.1", "[::1]")
        val ANSWER: Duration = Duration.ofSeconds(10)
        val GOOD = 200..299
        const val UNKNOWN = 401

        /** No such goal, one too many, a wrong message. */
        val NEVER = setOf(404, 409, 422)
        const val DATA = "data: "
        const val MOST_AT_ONCE = 20
        const val MOST_MEMBERS = 32
        const val LONGEST_ANSWER = 64L * 1024
        const val LONGEST_LINE = 1024 * 1024
    }
}
