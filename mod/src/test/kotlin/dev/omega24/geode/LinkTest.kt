package dev.omega24.geode

import com.google.gson.JsonObject
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import dev.omega24.geode.module.together.OwnData
import dev.omega24.geode.together.Fact
import dev.omega24.geode.together.GoalCounting
import dev.omega24.geode.together.GoalMembership
import dev.omega24.geode.together.LockedGoals
import dev.omega24.geode.together.PartyFacts
import dev.omega24.geode.together.PartyRun
import dev.omega24.geode.together.PcKeys
import dev.omega24.geode.together.Ping
import dev.omega24.geode.together.Player
import dev.omega24.geode.together.Say
import dev.omega24.geode.together.ServerConnection
import dev.omega24.geode.together.ServerConnection.ConnectionState
import dev.omega24.geode.together.SharedGoals
import dev.omega24.geode.together.Signed
import dev.omega24.geode.together.Told
import dev.omega24.geode.together.Waits
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.security.MessageDigest
import java.time.Duration
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.LockSupport
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private fun account(n: Int) = "00000000-0000-4000-8000-%012d".format(n)

private fun secret(n: Int, room: String = "Altar") = Fact("dungeon", "secret", "$room/$n", 1)

private fun found(n: Int) = Fact("dungeon", "found", "Deathmite", n)

private fun eventually(what: String, isSo: () -> Boolean) {
    val tries = 4000
    repeat(tries) {
        if (isSo()) return
        LockSupport.parkNanos(5_000_000)
    }
    error("Not in 20 seconds: $what")
}

/** The two lists, without a server. */
class FactsTest {
    private val here = PartyRun("m1", setOf(account(1), account(2)))
    private val told = Told("m1", account(2), listOf(secret(1), found(3)))

    private fun after(steps: List<PartyFacts.() -> Unit>) = PartyFacts(account(1))
        .apply {
            enter(here)
        }.apply { steps.forEach { it() } }

    private fun <R> after(name: String, vararg steps: PartyFacts.() -> Unit, result: R) = Case(
        name,
        steps.toList(),
        result,
    )

    @TestFactory
    fun `what counts`() = table(
        after("nothing yet", result = listOf(0, 0)),
        after("seen", { see(secret(1)) }, result = listOf(1, 0)),
        after("told", { take(told) }, result = listOf(1, 3)),
        after("mine is higher", { see(found(5)) }, { take(told) }, result = listOf(1, 5)),
        after("theirs is higher", { take(told) }, { see(found(2)) }, result = listOf(1, 3)),
        after("told by nobody of the party", { take(told.copy(from = account(3))) }, result = listOf(0, 0)),
        after("told of another run", { take(told.copy(server = "m2")) }, result = listOf(0, 0)),
        after("a member off", { see(found(2)) }, { take(told) }, { believe(account(2), false) }, result = listOf(0, 2)),
        after(
            "and on again",
            { believe(account(2), false) },
            { take(told) },
            { believe(account(2), true) },
            result = listOf(1, 3),
        ),
        after(
            "another server",
            { see(secret(1)) },
            { take(told) },
            { enter(here.copy(server = "m2")) },
            result = listOf(0, 0),
        ),
        after("a member left", { take(told) }, { enter(here.copy(party = setOf(account(1)))) }, result = listOf(1, 3)),
        after("a room of nobody", { see(secret(1, "My House")) }, result = listOf(0, 0)),
    ) { steps -> after(steps).run { listOf(value(secret(1)), value(found(1))) } }

    @Test
    fun `one member cannot fill the world with marks`() {
        fun ping(from: Int, x: Int) = Ping(account(from), x, 0, 0, 0)
        val facts = after(emptyList())
        (1..9).forEach { facts.take("m1", ping(2, it)) }
        facts.take("m1", ping(1, 20))
        assertEquals(listOf(7, 8, 9, 20), facts.pings.map { it.x })
        facts.believe(account(2), false)
        assertEquals(listOf(20), facts.pings.map { it.x })
    }

    @TestFactory
    fun `what is still to say`(): List<DynamicTest> {
        val old = Say(here, listOf(found(2)))
        return table(
            after("seen", { see(found(2)) }, result = listOf(found(2))),
            after("said", { see(found(2)) }, { said(old) }, result = listOf()),
            after("grew on the way", { see(found(2)) }, { see(found(3)) }, { said(old) }, result = listOf(found(3))),
            after(
                "said in the run before",
                { enter(here.copy(server = "m2")) },
                { see(found(2)) },
                { said(old) },
                result = listOf(found(2)),
            ),
            after(
                "the server started anew",
                { see(found(2)) },
                { said(old) },
                { sayAllAgain() },
                result = listOf(found(2)),
            ),
            after("what others said", { take(told) }, result = listOf()),
        ) { steps -> after(steps).next(20)?.facts }
    }
}

/** The line itself. Its server is a small one of our own here, and the real one where that was built. */
class LinkTest {
    private val waits = Waits(Duration.ofMillis(60), Duration.ofMillis(300), Duration.ofSeconds(30))
    private val open = CopyOnWriteArrayList<AutoCloseable>()
    private val logs = CopyOnWriteArrayList<String>()
    private val clock = TestClock()

    @AfterEach
    fun close() = open.reversed().forEach(AutoCloseable::close)

    @TestFactory
    fun `addresses that it takes`() = table(
        "https://geode.example" gives true,
        "http://127.0.0.1:8077" gives true,
        "http://localhost:8077" gives true,
        "http://geode.example" gives false,
        "http://127.0.0.1.example" gives false,
        "https://me:word@geode.example" gives false,
        "file:///etc/passwd" gives false,
    ) { address -> runCatching { ServerConnection(URI(address), Player("P1", account(1)) {}).close() }.isSuccess }

    @Test
    fun `nonsense is left out and the line goes on`() {
        val fact = """{"scope":"dungeon","kind":"found","key":"Deathmite","value":4}"""
        val data = """{"server":"m1","facts":[$fact]}"""
        val good = """{"v":1,"topic":"party","kind":"fact","from":"${account(2)}","data":$data}"""
        val wrong = listOf("{", "[]", "null", """{"v":1,"topic":"party","kind":"fact"}""")
        val later = listOf("""{"v":1,"topic":"weather","kind":"rain"}""", """{"v":1,"topic":"party","kind":"dance"}""")
        val address = lines { wrong + later + good }
        val link = link(address, 1, Player("P1", account(1)) {}, "w".repeat(43))
        link.enter(PartyRun("m1", setOf(account(2))))
        eventually("the good one is taken") { link.facts.value(found(1)) == 4 }
        assertEquals(wrong.size, logs.count { "Skipped" in it })
    }

    @Test
    fun `a line that says nothing more is opened anew`() {
        val opened = AtomicInteger()
        val address = lines {
            opened.incrementAndGet()
            listOf()
        }
        val quick = Waits(waits.between, waits.longest, Duration.ofMillis(200))
        link(address, 1, Player("P1", account(1)) {}, "w".repeat(43), quick).enter(PartyRun("m1", setOf()))
        eventually("a third line") { opened.get() == 3 }
    }

    /** A WebSocket that says something at the start, and then nothing. */
    private fun lines(says: () -> List<String>): URI {
        val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress()).also(open::add)
        Thread.ofVirtual().start {
            while (!server.isClosed) {
                val line = runCatching { server.accept() }.getOrNull() ?: break
                open += line
                val head = line.getInputStream().bufferedReader().let { generateSequence(it::readLine) }
                val key = head
                    .takeWhile { it.isNotEmpty() }
                    .toList()
                    .first { it.startsWith("Sec-WebSocket-Key", ignoreCase = true) }
                    .substringAfter(": ")
                val hash =
                    MessageDigest
                        .getInstance("SHA-1")
                        .digest("${key}258EAFA5-E914-47DA-95CA-C5AB0DC85B11".toByteArray())
                val accept = Base64.getEncoder().encodeToString(hash)
                val out = line.getOutputStream()
                out.write(
                    (
                        "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                            "Sec-WebSocket-Accept: $accept\r\n\r\n"
                    ).toByteArray(),
                )
                says().map { it.toByteArray() }.forEach {
                    val size = if (it.size <
                        126
                    ) {
                        byteArrayOf(it.size.toByte())
                    } else {
                        byteArrayOf(126, (it.size shr 8).toByte(), it.size.toByte())
                    }
                    out.write(byteArrayOf(0x81.toByte()) + size + it)
                }
                out.flush()
            }
        }
        return URI("http://127.0.0.1:${server.localPort}")
    }

    @TestFactory
    fun `who stands before the server has to be read first`() = table(
        Case("nobody", Triple("", "", null), ConnectionState.REFUSED),
        Case("a company", Triple("Cloudflare", "", null), ConnectionState.BEHIND),
        Case("another one than before", Triple("Cloudflare", "Fastly", null), ConnectionState.BEHIND),
        Case("as the player has read", Triple("Cloudflare", "Cloudflare", null), ConnectionState.REFUSED),
    ) { (says, read, token) ->
        val asked = CopyOnWriteArrayList<String>()
        val address = serve { exchange ->
            asked += exchange.requestURI.path
            val word = """{"word":"${"w".repeat(43)}","behind":"$says"}""".toByteArray()
            val isWord = exchange.requestURI.path == "/v1/login"
            exchange.sendResponseHeaders(if (isWord) 200 else 401, if (isWord) word.size.toLong() else -1)
            if (isWord) exchange.responseBody.write(word)
            exchange.close()
        }
        val link =
            ServerConnection(address, Player("P1", account(1)) {}, Signed(token, read), waits = waits).also(open::add)
        link.enter(PartyRun("m1", setOf()))
        eventually("it stops") { link.state != ConnectionState.APART }
        LockSupport.parkNanos(waits.longest.toNanos() * 2)
        assertEquals(if (link.state == ConnectionState.BEHIND) 1 else 2, asked.size, "$asked")
        link.state
    }

    @TestFactory
    fun `only our server can say that all was deleted`() = table(
        Case("another page on its address", "/v1/login" to "t".repeat(43), ConnectionState.APART),
        Case("after the first sign-in of this PC", "/v1/login/check" to null, ConnectionState.APART),
        Case("when this PC was signed in", "/v1/login/check" to "t".repeat(43), ConnectionState.DELETED),
    ) { (gone, token) ->
        val asked = AtomicInteger()
        val address = serve { exchange ->
            val path = exchange.requestURI.path
            val word = """{"word":"${"w".repeat(43)}"}""".toByteArray()
            val isWord = path == "/v1/login" && path != gone
            val status = if (path == gone) {
                410
            } else if (isWord) {
                200
            } else {
                401
            }
            exchange.sendResponseHeaders(status, if (isWord) word.size.toLong() else -1)
            if (isWord) exchange.responseBody.write(word)
            exchange.close()
            if (path == gone) asked.incrementAndGet()
        }
        val link = ServerConnection(address, Player("P1", account(1)) {}, Signed(token), waits = waits).also(open::add)
        link.enter(PartyRun("m1", setOf()))
        eventually("it is gone") { asked.get() > 0 }
        LockSupport.parkNanos(waits.longest.toNanos() * 2)
        link.state
    }

    private fun askedAgainAfter(seconds: Long, joins: AtomicInteger, player: Player, token: String? = null): Boolean {
        val address = serve { exchange ->
            val answer = when (exchange.requestURI.path) {
                "/v1/login" -> """{"word":"${"w".repeat(43)}"}"""
                "/v1/login/check" -> """{"token":"${"t".repeat(43)}","until":1}"""
                else -> null
            }?.toByteArray()
            exchange.sendResponseHeaders(if (answer == null) 401 else 200, answer?.size?.toLong() ?: -1)
            answer?.let(exchange.responseBody::write)
            exchange.close()
        }
        val clock = TestClock()
        val link = link(address, 1, player, token, clock = clock)
        link.enter(PartyRun("m1", setOf()))
        eventually("Mojang is asked") { joins.get() == 1 }
        clock.pass(Duration.ofSeconds(seconds))
        link.enter(PartyRun("m2", setOf()))
        val looked = clock.looks
        eventually("it is asked again, or the clock says no") { joins.get() > 1 || clock.looks > looked + 3 }
        return joins.get() > 1
    }

    @TestFactory
    fun `Mojang is asked at most once a minute`() = table(
        Case("it fails, 0 seconds later", Triple(0L, false, null), false),
        Case("it fails, 59 seconds later", Triple(59L, false, null), false),
        Case("it fails, a minute later", Triple(60L, false, null), true),
        Case("another game took the new token, 59 seconds later", Triple(59L, true, null), false),
        Case("another game took the old token, 59 seconds later", Triple(59L, true, "o".repeat(43)), false),
        Case("another game took the new token, a minute later", Triple(60L, true, null), true),
    ) { (seconds, isUp, token) ->
        val joins = AtomicInteger()
        val player = Player("P1", account(1)) {
            joins.incrementAndGet()
            if (!isUp) throw IOException("Mojang is down")
        }
        askedAgainAfter(seconds, joins, player, token)
    }

    @Test
    fun `Mojang is not asked while the game joins a server`() {
        val joins = AtomicInteger()
        lateinit var link: ServerConnection
        val address = serve { exchange ->
            link.enter(null)
            val word = """{"word":"${"w".repeat(43)}"}""".toByteArray()
            exchange.sendResponseHeaders(200, word.size.toLong())
            exchange.responseBody.write(word)
            exchange.close()
        }
        link = link(address, 1, Player("P1", account(1)) { joins.incrementAndGet() })
        link.enter(PartyRun("m1", setOf()))
        eventually("it says why") { logs.any { "no sign-in" in it } }
        assertEquals(0, joins.get())
    }

    /** The same three play through a server that is killed, a game that starts anew and a token that was taken back. */
    @Test
    @EnabledIfEnvironmentVariable(named = "GEODE_TEST_SERVER", matches = ".+")
    fun `all know the same after each break`() {
        val mojang = Mojang().also(open::add)
        val server = Server(mojang.address, (1..4).map(::account)).also(open::add)
        val party = PartyRun("m1", (1..3).map(::account).toSet())
        val games = (1..3).map { link(server.address, it, mojang.player(it)) }.toMutableList()
        val stranger = link(server.address, 4, mojang.player(4))
        stranger.enter(party.copy(party = party.party + account(4)))
        games.forEach { it.enter(party) }

        val all = (1..6).map(::secret) + (1..8).map { secret(it, "Cathedral") }

        fun see(facts: List<Fact>) = facts.forEach { games[Random.nextInt(games.size)].see(it) }

        fun allKnow(facts: List<Fact>, whenIsIt: String) = eventually("all know ${facts.size} $whenIsIt") {
            games.all { game -> facts.all { game.facts.value(it) == 1 } }
        }
        see(all.take(4))
        allKnow(all.take(4), "at first")

        server.kill()
        eventually("all notice") { games.all { it.state == ConnectionState.APART } }
        see(all.subList(4, 8))
        assertTrue(all.take(4).all { games[0].facts.value(it) == 1 }, "without the server the marks go on")
        server.start()
        allKnow(all.take(8), "after the server came back")

        val mine = games[0]
            .facts.saw.keys
            .map { it.copy(value = 1) }
        games[0].close()
        games[0] = link(server.address, 1, mojang.player(1), "x".repeat(43)).also { it.enter(party) }
        allKnow(all.take(8), "after a game started anew with an old token, $mine of its own")

        see(all.drop(8))
        allKnow(all, "at the end")

        games[1].facts.point(-120, 69, 34)
        eventually("the others see the ping") {
            listOf(0, 2).all { n ->
                games[n].facts.pings.map { listOf(it.x, it.y, it.z) } == listOf(listOf(-120, 69, 34))
            }
        }
        assertEquals(listOf(), stranger.facts.pings, "the stranger sees no ping")
        assertEquals(0, all.sumOf { stranger.facts.value(it) }, "the stranger knows nothing")
        assertEquals(ConnectionState.TOGETHER, stranger.state)
        assertEquals(listOf(), logs.filter { "Skipped" in it || "Unreadable" in it })
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "GEODE_TEST_SERVER", matches = ".+")
    fun `who is not on the list asks once`() {
        val mojang = Mojang().also(open::add)
        val server = Server(mojang.address, listOf(account(1))).also(open::add)
        val stranger = link(server.address, 4, mojang.player(4))
        stranger.enter(PartyRun("m1", setOf()))
        eventually("refused") { stranger.state == ConnectionState.REFUSED }
        LockSupport.parkNanos(waits.longest.toNanos() * 2)
        assertEquals(1, mojang.joined.size)
        clock.pass(Duration.ofMinutes(1))
        stranger.enter(PartyRun("m2", setOf()))
        eventually("a new place is a new try") { mojang.joined.size == 2 }
    }

    /** One gathers while the server is away, one leaves and comes back, one was never asked. */
    @Test
    @EnabledIfEnvironmentVariable(named = "GEODE_TEST_SERVER", matches = ".+")
    fun `a shared goal goes on after each break`() {
        val mojang = Mojang().also(open::add)
        val server = Server(mojang.address, (1..3).map(::account)).also(open::add)
        val goals = (1..3).map { SharedGoals(account(it), { true }, { 0 }) }.toMutableList()
        val chats = FakeMojang()
        val keys = (1..3).map { PcKeys() }
        val safes =
            goals
                .mapIndexed { n, goal -> LockedGoals(goal, keys[n], chats.chatKey(account(n + 1)), { 0 }) }
                .toMutableList()
        safes[1].party = setOf(account(1))

        fun play(n: Int) = link(server.address, n, mojang.player(n), goals = safes[n - 1])
            .also { it.enter(PartyRun("m$n", setOf())) }
        val games = (1..3).map(::play)

        fun knows(n: Int, have: Long, mine: Long, whenIsIt: String) = eventually("$n knows $have, $mine $whenIsIt") {
            clock.pass(Duration.ofSeconds(5))
            goals[n - 1].all.any { goal ->
                goals[n - 1].progress(goal.id, "LEATHER")?.let { it.have == have && it.mine == mine } == true
            }
        }

        fun state(n: Int, state: GoalMembership?) = eventually("$n is $state") {
            clock.pass(Duration.ofSeconds(5))
            goals[n - 1].all.map { it.state } == listOfNotNull(state)
        }
        val id = goals[0].make(GoalCounting.GAINED, mapOf("LEATHER" to 512), setOf(account(2)))
        state(1, GoalMembership.JOINED)
        state(2, GoalMembership.INVITED)
        goals[1].join(id)
        state(2, GoalMembership.JOINED)
        goals[0].gained("LEATHER", 100)
        goals[1].gained("LEATHER", 140)
        knows(1, 240, 100, "at first")
        knows(2, 240, 140, "at first")

        server.kill()
        eventually("it is noticed") { games.all { it.state == ConnectionState.APART } }
        goals[0].gained("LEATHER", 5)
        knows(1, 245, 105, "without the server")
        server.start()
        knows(2, 245, 140, "after the server came back")

        games[0].close()
        goals[0] = SharedGoals(account(1), { true }, { 0 }, goals[0].save())
        safes[0] = LockedGoals(goals[0], keys[0], chats.chatKey(account(1)), { 0 }, saved = safes[0].save())
        knows(1, 245, 105, "after a new start of the game, before the server is asked")
        play(1)
        goals[0].gained("LEATHER", 1)
        knows(2, 246, 140, "after a new start of the game")

        goals[1].leave(id)
        state(2, GoalMembership.LEFT)
        goals[1].gained("LEATHER", 50)
        goals[1].join(id)
        knows(2, 246, 140, "back again")
        assertEquals(listOf(), goals[2].all, "the stranger sees nothing")
        goals[2].join(id)
        eventually("the stranger is refused") { logs.any { it.startsWith("P3: Server rejected this") } }
        assertEquals(listOf(), goals[2].all)
        goals[2].make(GoalCounting.GAINED, mapOf("LEATHER" to 1), setOf(account(2)))
        state(3, GoalMembership.JOINED)
        goals[0].putOut(id, account(2))
        state(2, null)
        knows(1, 106, 106, "without the one put out")
        safes[1].party = setOf(account(3))
        state(2, GoalMembership.INVITED)
    }

    /** All that the server keeps of one of two players, and then nothing. */
    @Test
    @EnabledIfEnvironmentVariable(named = "GEODE_TEST_SERVER", matches = ".+")
    fun `you see what is kept of you, and it goes`() {
        val mojang = Mojang().also(open::add)
        val server = Server(mojang.address, listOf(7, 8).map(::account)).also(open::add)
        val chats = FakeMojang()
        val goals = listOf(7, 8).map { SharedGoals(account(it), { true }, { 0 }) }
        val tokens = ConcurrentHashMap<Int, String>()
        val games = listOf(7, 8).map { n ->
            val locked = LockedGoals(goals[n - 7], PcKeys(), chats.chatKey(account(n)), { 0 })
            locked.party = setOf(account(7))
            ServerConnection(
                server.address,
                mojang.player(n),
                keep = { tokens[n] = it },
                waits = waits,
                now = clock::now,
                locked = locked,
            ).also(open::add).also { it.enter(PartyRun("m$n", setOf())) }
        }
        val _ = goals[0].make(GoalCounting.GAINED, mapOf("LEATHER" to 512), setOf(account(8)))

        fun seen(n: Int) = OwnData(server.address, tokens.getValue(n)).read()
        eventually("8 is invited") { goals[1].all.size == 1 }
        assertEquals(
            listOf("§7Account: §f${account(8)}", "§7Keys of your PCs: §f1", "§7Shared goals: §f1, made by you: 0"),
            OwnData.words(seen(8)).filter { "Signed" !in it && "gained" !in it },
        )
        assertTrue("made by you: 1" in OwnData.words(seen(7)).joinToString())

        games[0].close()
        OwnData(server.address, tokens.getValue(7)).delete()
        val error = assertFailsWith<IOException> { seen(7) }
        assertEquals("the server answers 401", error.message)
        eventually("the goal is gone for the other too") { goals[1].all.isEmpty() }
        assertTrue("Shared goals: §f0" in OwnData.words(seen(8)).joinToString())
    }

    /** One PC is off while the player deletes all on another, and one has a line. */
    @Test
    @EnabledIfEnvironmentVariable(named = "GEODE_TEST_SERVER", matches = ".+")
    fun `a delete on one PC ends the yes of the others`() {
        val mojang = Mojang().also(open::add)
        val server = Server(mojang.address, listOf(account(9))).also(open::add)
        lateinit var token: String

        fun pc(signed: Signed = Signed()) =
            ServerConnection(server.address, mojang.player(9), signed, { token = it }, waits = waits, now = clock::now)
                .also(open::add)
                .also { it.enter(PartyRun("m1", setOf())) }

        fun isDeleted(pc: ServerConnection) = eventually("it hears of the delete") {
            pc.state == ConnectionState.DELETED
        }
        val second = pc()
        eventually("it is there") { second.state == ConnectionState.TOGETHER }
        OwnData(server.address, token).delete()
        isDeleted(second)
        isDeleted(pc(Signed(token)))
        assertEquals(1, mojang.joined.size - 1, "each asked Mojang once")
        val anew = pc()
        eventually("a new yes counts") { anew.state == ConnectionState.TOGETHER }
    }

    private fun link(
        address: URI,
        n: Int,
        player: Player,
        token: String? = null,
        waits: Waits = this.waits,
        clock: TestClock = this.clock,
        goals: LockedGoals? = null,
    ) = ServerConnection(
        address,
        player,
        Signed(token),
        log = { logs += "P$n: $it" },
        waits = waits,
        now = clock::now,
        locked = goals,
    ).also(open::add)

    /** Goes on only when told to, and knows how often somebody looked at it. */
    private class TestClock {
        private val nanos = AtomicLong()
        private val looked = AtomicInteger()
        val looks get() = looked.get()

        fun now() = nanos.get().also { looked.incrementAndGet() }

        fun pass(time: Duration) = nanos.addAndGet(time.toNanos())
    }

    private fun serve(answer: (HttpExchange) -> Unit): URI {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val threads = Executors.newVirtualThreadPerTaskExecutor()
        server.executor = threads
        server.createContext("/", answer)
        server.start()
        open += AutoCloseable { server.stop(0).also { threads.shutdownNow() } }
        return URI("http://127.0.0.1:${server.address.port}")
    }

    /** Knows who joined what, as the real one does. */
    private inner class Mojang : AutoCloseable {
        val joined: MutableSet<String> = ConcurrentHashMap.newKeySet()
        val address = serve { exchange ->
            val asked =
                exchange.requestURI.query
                    .split('&')
                    .associate { it.substringBefore('=') to it.substringAfter('=') }
            val name = asked.getValue("username")
            val yes =
                JsonObject()
                    .apply { addProperty("id", account(name.drop(1).toInt()).replace("-", "")) }
                    .toString()
                    .toByteArray()
            if ("$name ${asked["serverId"]}" in joined) {
                exchange.sendResponseHeaders(200, yes.size.toLong())
                exchange.responseBody.write(yes)
            } else {
                exchange.sendResponseHeaders(204, -1)
            }
            exchange.close()
        }

        fun player(n: Int) = Player("P$n", account(n)) { joined += "P$n $it" }

        override fun close() = Unit
    }

    /** The real server. All that it would ask on the internet goes to a closed door on this PC. */
    private class Server(private val mojang: URI, private val players: List<String>) : AutoCloseable {
        private val port = ServerSocket(0).use { it.localPort }
        private val secret = File.createTempFile("geode", ".token").apply { writeText("test-".repeat(8)) }
        private lateinit var process: Process
        val address = URI("http://127.0.0.1:$port")

        init {
            start()
        }

        fun start() {
            process = ProcessBuilder(System.getenv("GEODE_TEST_SERVER"))
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .apply {
                    environment() += mapOf(
                        "GEODE_DB" to System.getenv("GEODE_TEST_DB"),
                        "GEODE_TOKEN_FILE" to secret.path,
                        "GEODE_LISTEN_HOME" to "127.0.0.1:0",
                        "GEODE_LISTEN_PLAYERS" to "127.0.0.1:$port",
                        "GEODE_ADDRESS" to "127.0.0.1:$port",
                        "GEODE_PLAYERS" to players.joinToString(" "),
                        "GEODE_MOJANG" to "$mojang",
                        "HTTPS_PROXY" to "http://127.0.0.1:1",
                    )
                }.start()
            eventually("the server listens") { runCatching { Socket("127.0.0.1", port).close() }.isSuccess }
        }

        fun kill() {
            process.destroyForcibly().waitFor()
        }

        override fun close() {
            kill()
            secret.delete()
        }
    }
}
