package dev.omega24.geode.together

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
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
 * One WebSocket to the server, which may break at any time and comes back by itself. It works on threads of its own: the
 * game calls [enter] and [see] and reads [facts] and the goals, and none of these waits for the network.
 *
 * [signed] is from last time, and [keep] stores a new token. Both belong to this [address] only.
 * [now] counts nanoseconds from any start. The [locked] goals go over the same line, whenever it is there.
 */
class ServerConnection(
    private val address: URI,
    private val player: Player,
    private val signed: Signed = Signed(),
    private val keep: (String) -> Unit = {},
    private val log: (String) -> Unit = {},
    private val waits: Waits = Waits(),
    private val now: () -> Long = System::nanoTime,
    private val locked: LockedGoals? = null,
) : AutoCloseable {
    /** In the last three nothing more is asked. Only a new place is a new try for who was refused. */
    enum class ConnectionState { APART, TOGETHER, REFUSED, DELETED, BEHIND }

    val facts = PartyFacts(player.id)
    private val goals = locked?.goals

    @Volatile
    var state = ConnectionState.APART
        private set

    /** Who stands before this server, as it says at a sign-in. */
    val behind get() = signIn.behind

    @Volatile
    private var token = signed.token

    private val http = HttpClient.newBuilder().connectTimeout(ANSWER).build()
    private val signIn = SignIn(address, player, signed, http)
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
        require(address.scheme == "https" || isHere) { "HTTPS only, except on this PC" }
        require(address.host != null && address.userInfo == null) { "Not a server address" }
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
        { facts.run != null && state in GOING && (token != null || maySignIn()) },
    ) {
        val pass = token ?: newToken()
        speaking.withLock {
            greeted = null
            facts.sayAllAgain()
            locked?.sayAllAgain()
        }
        val open = connect(pass)
        try {
            locked?.let { introduce(it, open) }
            lock.withLock {
                line = open
                if (facts.run == null) open.end()
                state = ConnectionState.TOGETHER
                changed.signalAll()
            }
            open.awaitEnd()
        } finally {
            lock.withLock {
                if (state == ConnectionState.TOGETHER) state = ConnectionState.APART
                line = null
            }
            open.end()
        }
    }

    /** Before any goal. Without a chat key the goals stay as they are on this PC, until the next line. */
    private fun introduce(goals: LockedGoals, open: Line) {
        val card = goals.card() ?: return log("No shared goals now: Mojang gives no chat key")
        open.send(Messages.event("me", "pc", card))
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
            log("Connection lost: ${error.message.orEmpty()}")
            over.countDown()
        }
    }

    /** Nothing may be thrown out of here: Java would end the line, and the next one brings the same message again. */
    private fun hear(text: String, pass: String) {
        try {
            known {
                val event = Messages.parse(text)
                val (topic, kind) = Messages.topicAndKind(event)
                when (topic) {
                    "party" -> hearParty(kind, event)
                    "goal" -> hearGoal(kind, event)
                    "me" -> hearAnswer(kind, event, pass)
                }
            }
        } catch (e: IllegalArgumentException) {
            log("Skipped a server message: ${e.message}")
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
            "goal" -> locked?.hear(Messages.lockedGoal(event))
            "asked" -> Messages.asked(event).let { (id, maker) -> locked?.asked(id, maker) }
            "end" -> locked?.ended(Messages.goalId(event))
        }
    }

    private fun hearAnswer(kind: String, event: JsonElement, pass: String) {
        when (kind) {
            "ended" -> {
                forget(pass)
            }

            "deleted" -> {
                lock.withLock { state = ConnectionState.DELETED }
            }

            "goals" -> {
                locked?.keepOnly(Messages.goalIds(event))
            }

            "done" -> {
                goals?.answered(Messages.answer(event).first)
            }

            "refused" -> {
                val (id, why) = Messages.answer(event)
                goals?.answered(id)
                log("Server rejected this: $why")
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
                log("Connection lost: ${e.message}")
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
        locked?.next(now(), waits.goals.toNanos())?.let {
            open.send(Messages.event("goal/${it.goal}", it.kind, it.data, it.id))
        }
    }

    /** However the last one ended: two games with one account take the token from each other again and again. */
    private fun maySignIn() = isOver(waits.signIn, askedMojang)

    private fun isOver(wait: Duration, since: Long?) = since == null || now() - since >= wait.toNanos()

    private fun newToken() = signIn
        .ask {
            if (facts.run == null) throw IOException("no sign-in while the game is on no server")
            askedMojang = now()
        }.also {
            token = it
            keep(it)
        }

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
        } catch (e: SignInEnded) {
            lock.withLock { state = e.state }
            log("Sharing failed: ${e.message}")
        } catch (e: IOException) {
            log("Server not responding: ${e.message}")
        } catch (e: IllegalArgumentException) {
            log("Unreadable server reply: ${e.message}")
        }
        return false
    }

    private fun isClosedAfter(wait: Duration) = closed.await(wait.toNanos(), TimeUnit.NANOSECONDS)

    private companion object {
        val HERE = setOf("localhost", "127.0.0.1", "[::1]")
        val GOING = setOf(ConnectionState.APART, ConnectionState.TOGETHER)
        const val MOST_AT_ONCE = 20
        const val MOST_MEMBERS = 32
        const val LONGEST = 1024 * 1024
    }
}
