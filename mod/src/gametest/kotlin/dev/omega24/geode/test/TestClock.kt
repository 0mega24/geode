package dev.omega24.geode.test

import dev.omega24.geode.loader.Clock
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.minecraft.client.InactivityFpsLimit
import net.minecraft.client.Minecraft
import net.minecraft.client.Options
import net.minecraft.util.Util

/**
 * The time of a test game. It goes on by one tick as soon as the game has made one, so each picture is a tick and all
 * goes as fast as the PC can. Between two ticks it stands, so that how fast the PC is changes nothing. Minecraft asks it
 * through [Util], Geode also through [Clock]. The first of all tests, so that those after it have it.
 */
class TestClock : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        goesOn()
        if (System.getProperty("geode.bench") != null || System.getProperty("geode.film") != null) return
        // ReplayMod records by the clock of the PC.
        if (System.getProperty("geode.only") != "RecordTest") start()
    }

    /** However long the game waits without a tick, it sees time go on, or it would wait for good. A frozen one sees little. */
    private fun goesOn() {
        var pc = 0L
        val time = ClientTime { pc }
        time.turn(isFast = true)
        repeat(1200) {
            pc += TICK
            time.now()
        }
        val waited = time.now()
        check(waited > TICK * 20 * 50) { "after a minute without a tick the clock says $waited" }
        pc += TICK * 20 * 600
        val frozen = time.now() - waited
        check(frozen == LONGEST) { "ten minutes frozen are $frozen" }
    }

    /** What the client takes for the time; [pc] is the real one. */
    private class ClientTime(private val pc: () -> Long) {
        private var isFast = false
        private var said = pc()
        private var at = said
        private var asked = said

        @Synchronized
        fun now(): Long {
            val now = pc()
            // The game asks all the time, also while it waits, but not while it is frozen.
            if (isFast) at += (now - asked - LONGEST).coerceAtLeast(0)
            asked = now
            return said + if (isFast) (now - at - STUCK).coerceAtLeast(0) else now - at
        }

        @Synchronized
        fun tick() {
            said = now() + TICK
            at = pc()
        }

        @Synchronized
        fun turn(isFast: Boolean) {
            said = now()
            at = pc()
            this.isFast = isFast
        }
    }

    /** One for the whole game: Shared.kt takes this class only from its start, never from the code of an agent. */
    companion object {
        private const val TICK = 50_000_000L

        /** Whether the processor draws, because the PC has no graphics card. */
        @JvmField
        val isSlow = System.getProperty("geode.slow") != null

        private const val MILLI = 1_000_000L

        /** Without a tick for so long the game waits for something, as while a world is made, and then time goes on. */
        private const val STUCK = 500_000_000L

        /** `scripts/game` freezes a game for minutes, and that is no time for it. */
        private const val LONGEST = 10_000_000_000L

        /** What a clock said at its last tick, and when that was. */
        private class Last(val said: Long, val at: Long = System.nanoTime())

        @Volatile
        private var isFast = false

        private val client = ClientTime(System::nanoTime)

        /** The local server has a clock of its own: it also makes ticks while the client makes none. */
        @Volatile
        private var server = Last(System.nanoTime())

        /** The date minus the clock. */
        private var toDate = 0L

        init {
            ClientTickEvents.END_CLIENT_TICK.register { game ->
                if (isFast) {
                    client.tick()
                    unlimit(game.options)
                }
            }
            ServerTickEvents.END_SERVER_TICK.register { if (isFast) server = Last(serverNanos() + TICK) }
        }

        private fun serverNanos(): Long = server.let { it.said + System.nanoTime() - it.at }

        private fun nanos() = if (Thread.currentThread().name == "Server thread") serverNanos() else client.now()

        /** The tests set the options back, and each of these holds the game at the speed of a screen. */
        private fun unlimit(options: Options) {
            if (options.enableVsync().get()) options.enableVsync().set(false)
            if (options.framerateLimit().get() < UNLIMITED) options.framerateLimit().set(UNLIMITED)
            options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED)
        }

        /**
         * Whether to paint each picture. Only a recording at full speed goes without: it waits for its packets, while
         * other tests wait some ticks for them, and those would be too short.
         */
        @Volatile
        var paints = true
        private var pictures = 0

        /** Of a test that looks at what is drawn only by its numbers and in screenshots. The next test sets it back. */
        @Volatile
        var readsNumbers = false

        /**
         * Whether to paint the next one. A few always are, for what goes on only then, as the chunks. When the processor
         * draws, a test that reads numbers goes without as soon as its world is whole: a screenshot paints its own.
         */
        @JvmStatic
        fun isPainted(game: Minecraft): Boolean {
            if (isSlow && readsNumbers) return game.level == null || !game.levelRenderer.hasRenderedAllSections()
            return paints || ++pictures % UNPAINTED == 0
        }

        /** Also after [real]. */
        fun start() {
            client.turn(isFast = true)
            if (toDate == 0L) {
                toDate = System.currentTimeMillis() - client.now() / MILLI
                Clock.date = { toDate + client.now() / MILLI }
                Util.setTimeSource(::nanos)
            }
            isFast = true
        }

        /** From here on it goes as fast as that of the PC, for films and for what measures the PC. */
        fun real() {
            client.turn(isFast = false)
            isFast = false
        }

        private const val UNLIMITED = 260
        private const val UNPAINTED = 8
    }
}
