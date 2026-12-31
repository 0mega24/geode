package dev.omega24.geode

import com.google.gson.JsonObject
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import dev.omega24.geode.together.Fact
import dev.omega24.geode.together.PartyFacts
import dev.omega24.geode.together.PartyRun
import dev.omega24.geode.together.Player
import dev.omega24.geode.together.Say
import dev.omega24.geode.together.ServerConnection
import dev.omega24.geode.together.Told
import dev.omega24.geode.together.Waits
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.locks.LockSupport
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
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
        val good = """{"server":"m1","from":"${account(2)}","facts":[$fact]}"""
        val address = serve { exchange ->
            if (exchange.requestMethod == "GET") {
                exchange.sendResponseHeaders(200, 0)
                listOf("{", "[]", "null", "{\"server\":1}", good).forEach {
                    exchange.responseBody.write("data: $it\n\n".toByteArray())
                }
                exchange.responseBody.flush()
            } else {
                exchange.sendResponseHeaders(204, -1)
            }
        }
        val link = link(address, 1, Player("P1", account(1)) {}, "w".repeat(43))
        link.enter(PartyRun("m1", setOf(account(2))))
        eventually("the good one is taken") { link.facts.value(found(1)) == 4 }
        assertEquals(4, logs.count { "left out" in it })
    }

    @Test
    fun `a line that says nothing more is opened anew`() {
        val asked = CopyOnWriteArrayList<String>()
        val address = serve { exchange ->
            asked += exchange.requestMethod
            exchange
                .sendResponseHeaders(
                    if (exchange.requestMethod == "GET") 200 else 204,
                    if (exchange.requestMethod == "GET") 0 else -1,
                )
            exchange.responseBody.write(": hello\n\n".toByteArray())
            exchange.responseBody.flush()
        }
        val quick = Waits(waits.between, waits.longest, Duration.ofMillis(200))
        link(address, 1, Player("P1", account(1)) {}, "w".repeat(43), quick).enter(PartyRun("m1", setOf()))
        eventually("a third line") { asked.count { it == "GET" } == 3 }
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
        eventually("all notice") { games.all { it.state == ServerConnection.ConnectionState.APART } }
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
        assertEquals(0, all.sumOf { stranger.facts.value(it) }, "the stranger knows nothing")
        assertEquals(ServerConnection.ConnectionState.TOGETHER, stranger.state)
        assertEquals(listOf(), logs.filter { "left out" in it || "understand" in it })
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "GEODE_TEST_SERVER", matches = ".+")
    fun `who is not on the list asks once`() {
        val mojang = Mojang().also(open::add)
        val server = Server(mojang.address, listOf(account(1))).also(open::add)
        val stranger = link(server.address, 4, mojang.player(4))
        stranger.enter(PartyRun("m1", setOf()))
        eventually("refused") { stranger.state == ServerConnection.ConnectionState.REFUSED }
        LockSupport.parkNanos(waits.longest.toNanos() * 2)
        assertEquals(1, mojang.joined.size)
        stranger.enter(PartyRun("m2", setOf()))
        eventually("a new place is a new try") { mojang.joined.size == 2 }
    }

    private fun link(address: URI, n: Int, player: Player, token: String? = null, waits: Waits = this.waits) =
        ServerConnection(address, player, token, log = { logs += "P$n: $it" }, waits = waits).also(open::add)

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
                        "GEODE_LISTEN" to "127.0.0.1:$port",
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
