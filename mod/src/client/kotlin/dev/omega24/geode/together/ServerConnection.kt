package dev.omega24.geode.together

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpRequest.BodyPublishers
import java.net.http.HttpResponse.BodyHandlers
import java.net.http.WebSocket
import java.net.http.WebSocketHandshakeException
import java.nio.ByteBuffer
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Who plays. [join] tells Mojang what we join, and throws an [IOException] when that fails. The Minecraft token stays in
 * there and never gets to the [ServerConnection].
 */
class Player(val name: String, val id: String, val join: (String) -> Unit)

/**
 * How long to wait: between two lines, at most after failures, for a sign of life, between two questions to Mojang,
 * between two reports of one goal, and between two looks at what there is to say: one tick, so what is seen together goes
 * together. Mojang takes about 6 joins in 30 seconds from one player, and joining Hypixel needs them too. A test waits less.
 */
class Waits(
    val between: Duration = Duration.ofSeconds(1),
    val longest: Duration = Duration.ofMinutes(1),
    val silence: Duration = Duration.ofSeconds(50),
    val signIn: Duration = Duration.ofMinutes(1),
    val goals: Duration = Duration.ofSeconds(5),
    val tick: Duration = Duration.ofMillis(50),
)

/**
 * One WebSocket to the server, which may break at any time and comes back by itself. It works on threads of its own: the
 * game calls [enter] and [see] and reads [facts] and the goals, and none of these waits for the network.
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

    /** Held while something is said, so nothing counts as said over a new line that went over the old one. */
    private val speaking = ReentrantLock()
    private val changed = lock.newCondition()
    private val closed = CountDownLatch(1)
    private var greeted: PartyRun? = null
    private var line: Line? = null
    private var askedMojang: Long? = null

    init {
        val isHere = address.scheme == "http" && address.host in HERE
        require(address.scheme == "https" || isHere) { "Only https, but for a server on this PC" }
        require(address.host != null && address.userInfo == null) { "This is no address of a server" }
        for (work in listOf(::listen, ::speak)) Thread.ofVirtual().name("geode-together").start(work)
    }

    /**
     * At each change of the place or the party. Null when there is none, and as soon as the game begins to join a
     * server: then Mojang is not asked for us. A crowd is no party.
     */
    fun enter(run: PartyRun?) = lock.withLock {
        facts.enter(run?.takeIf { it.party.size <= MOST_MEMBERS })
        if (state == ConnectionState.REFUSED) state = ConnectionState.APART
        if (facts.run == null) line?.end()
        changed.signalAll()
    }

    fun see(fact: Fact) {
        if (facts.see(fact)) lock.withLock { changed.signalAll() }
    }

    override fun close() {
        closed.countDown()
        lock.withLock {
            line?.end()
            changed.signalAll()
        }
        http.shutdownNow()
    }

    private fun listen() = eachTime(
        waits.between,
        { facts.run != null && state != ConnectionState.REFUSED && (token != null || maySignIn()) },
    ) {
        val pass = token ?: signIn()
        speaking.withLock {
            greeted = null
            facts.sayAllAgain()
            goals?.sayAllAgain()
        }
        val open = connect(pass)
        try {
            lock.withLock {
                line = open
                if (facts.run == null) open.end()
                state = ConnectionState.TOGETHER
                changed.signalAll()
            }
            open.awaitEnd()
        } finally {
            lock.withLock {
                state = ConnectionState.APART
                line = null
            }
            open.end()
        }
    }

    private fun connect(pass: String): Line {
        val line = Line(pass)
        val scheme = if (address.scheme == "https") "wss" else "ws"
        val asked = http
            .newWebSocketBuilder()
            .header("Authorization", "Bearer $pass")
            .connectTimeout(ANSWER)
            .buildAsync(URI("$scheme://${address.authority}/v1/bus"), line)
        try {
            asked.orFail()
        } catch (e: IOException) {
            val status = (e.cause?.cause as? WebSocketHandshakeException)?.response?.statusCode()
            if (status == UNKNOWN) forget(pass)
            throw if (status == null) e else IOException("the server answers $status", e)
        }
        return line
    }

    /** A token that is no longer good: the next line begins with a new sign-in. */
    private fun forget(pass: String) = lock.withLock { if (token == pass) token = null }

    /** The line that is there now. Java calls it with one message after the other. */
    private inner class Line(private val pass: String) : WebSocket.Listener {
        @Volatile
        private var socket: WebSocket? = null

        @Volatile
        private var isAlive = true
        private val over = CountDownLatch(1)
        private val text = StringBuilder()

        fun send(message: JsonObject) {
            socket?.sendText("$message", true)?.orFail()
        }

        fun end() {
            over.countDown()
            socket?.abort()
        }

        /** A dead line looks like a silent one, but the server says something every 20 seconds. */
        fun awaitEnd() {
            while (!over.await(waits.silence.toNanos(), TimeUnit.NANOSECONDS)) {
                if (!isAlive) throw IOException("the line is silent")
                isAlive = false
            }
        }

        override fun onOpen(socket: WebSocket) {
            this.socket = socket
            next(socket)
        }

        override fun onText(socket: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
            text.append(data)
            if (text.length > LONGEST) {
                log("The server sends a message without an end")
                end()
                return null
            }
            if (last) {
                hear(text.toString(), pass)
                text.clear()
            }
            return next(socket)
        }

        override fun onPing(socket: WebSocket, message: ByteBuffer) = next(socket)

        private fun next(socket: WebSocket): CompletionStage<*>? {
            isAlive = true
            goals?.stillThere()
            socket.request(1)
            return null
        }

        override fun onClose(socket: WebSocket, status: Int, reason: String): CompletionStage<*>? {
            over.countDown()
            return null
        }

        override fun onError(socket: WebSocket, error: Throwable) {
            log("The line to the server broke: ${error.message}")
            over.countDown()
        }
    }

    private fun hear(text: String, pass: String) {
        try {
            val event = Messages.parse(text)
            val (topic, kind) = Messages.topicAndKind(event)
            when (topic) {
                "party" -> hearParty(kind, event)
                "goal" -> hearGoal(kind, event)
                "me" -> hearAnswer(kind, event, pass)
            }
        } catch (e: IllegalArgumentException) {
            log("A message of the server is left out: ${e.message}")
        }
    }

    private fun hearParty(kind: String, event: JsonElement) {
        when (kind) {
            "fact" -> facts.take(Messages.told(event))
            "ping" -> Messages.ping(event).let { (server, ping) -> facts.take(server, ping) }
        }
    }

    private fun hearGoal(kind: String, event: JsonElement) {
        when (kind) {
            "goal" -> goals?.hear(Messages.goal(event))
            "end" -> goals?.ended(Messages.goalId(event))
        }
    }

    private fun hearAnswer(kind: String, event: JsonElement, pass: String) {
        when (kind) {
            "ended" -> {
                forget(pass)
            }

            "goals" -> {
                goals?.keepOnly(Messages.goalIds(event))
            }

            "done" -> {
                goals?.answered(Messages.answer(event).first)
            }

            "refused" -> {
                val (id, why) = Messages.answer(event)
                goals?.answered(id)
                log("The server does not take this: $why")
            }

            "later" -> {
                goals?.later(Messages.answer(event).first, now() + waits.longest.toNanos())
            }
        }
    }

    private fun speak() = eachTime(waits.tick, { state == ConnectionState.TOGETHER }) {
        speaking.withLock {
            val open = lock.withLock { line } ?: return@withLock
            try {
                sayNews(open)
            } catch (e: IOException) {
                log("The line to the server broke: ${e.message}")
                open.end()
            }
        }
    }

    /** In the order in which the server needs it: first where I am. */
    private fun sayNews(open: Line) {
        facts.next(MOST_AT_ONCE)?.let { say ->
            if (say.run != greeted) open.send(Messages.event("here", "party", Messages.here(say.run)))
            greeted = say.run
            if (say.facts.any()) open.send(Messages.event("party", "fact", Messages.seen(say.facts)))
            facts.said(say)
        }
        facts.nextPing()?.let { open.send(Messages.event("party", "ping", Messages.place(it))) }
        goals?.next(now(), waits.goals.toNanos())?.let {
            open.send(Messages.event("goal/${it.goal}", it.kind, it.data, it.id))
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
        val request = HttpRequest
            .newBuilder(address.resolve(path))
            .timeout(ANSWER)
            .POST(body)
            .build()
        val answer = http.send(request, BodyHandlers.limiting(BodyHandlers.ofString(), LONGEST_ANSWER))
        if (answer.statusCode() == UNKNOWN) throw Refused()
        if (answer.statusCode() !in GOOD) throw IOException("the server answers ${answer.statusCode()}")
        return Messages.parse(answer.body())
    }

    private fun json(body: JsonElement) = BodyPublishers.ofString(body.toString())

    private fun <T> CompletableFuture<T>.orFail(): T = try {
        get(ANSWER.toNanos(), TimeUnit.NANOSECONDS)
    } catch (e: ExecutionException) {
        throw IOException(e.cause?.message, e)
    } catch (e: TimeoutException) {
        throw IOException("no answer in time", e)
    }

    /** Does [work] whenever [isDue], which may come with time alone, with a [pause] after it, and waits longer after each failure. */
    private fun eachTime(pause: Duration, isDue: () -> Boolean, work: () -> Unit) {
        var wait: Duration
        var next = pause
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
                wait = pause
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

    private companion object {
        val HERE = setOf("localhost", "127.0.0.1", "[::1]")
        val ANSWER: Duration = Duration.ofSeconds(10)
        val GOOD = 200..299
        const val UNKNOWN = 401
        const val MOST_AT_ONCE = 20
        const val MOST_MEMBERS = 32
        const val LONGEST_ANSWER = 64L * 1024
        const val LONGEST = 1024 * 1024
    }
}
