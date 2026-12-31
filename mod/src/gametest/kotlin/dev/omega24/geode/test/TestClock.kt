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
        if (System.getProperty("geode.bench") != null || System.getProperty("geode.film") != null) return
        // ReplayMod records by the clock of the PC.
        if (System.getProperty("geode.only") != "RecordTest") start()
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

        @Volatile
        private var client = Last(System.nanoTime())

        /** The local server has a clock of its own: it also makes ticks while the client makes none. */
        @Volatile
        private var server = Last(System.nanoTime())

        /** The date minus the clock. */
        private var toDate = 0L

        init {
            ClientTickEvents.END_CLIENT_TICK.register { game ->
                if (isFast) {
                    client = Last(clientNanos() + TICK)
                    unlimit(game.options)
                }
            }
            ServerTickEvents.END_SERVER_TICK.register { if (isFast) server = Last(serverNanos() + TICK) }
        }

        private fun clientNanos(): Long = client.let { last ->
            val since = System.nanoTime() - last.at
            last.said + if (isFast) (since - STUCK).coerceIn(0, LONGEST) else since
        }

        private fun serverNanos(): Long = server.let { it.said + System.nanoTime() - it.at }

        private fun nanos() = if (Thread.currentThread().name == "Server thread") serverNanos() else clientNanos()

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

        /** For a test that looks at what is drawn only by its numbers and in screenshots. The next test sets it back. */
        @Volatile
        var readsNumbers = false

        /**
         * Whether to paint the next one. A few always are, for what goes on only then, as the chunks. When the processor
         * draws, none are that nobody looks at: a screenshot paints its own.
         */
        @JvmStatic
        fun isPainted(game: Minecraft): Boolean {
            if (isSlow && game.level != null && game.levelRenderer.hasRenderedAllSections()) {
                return !readsNumbers && game.gui.screen() == null
            }
            return paints || ++pictures % UNPAINTED == 0
        }

        /** Also after [real]. */
        fun start() {
            client = Last(clientNanos())
            if (toDate == 0L) {
                toDate = System.currentTimeMillis() - clientNanos() / MILLI
                Clock.date = { toDate + clientNanos() / MILLI }
                Util.setTimeSource(::nanos)
            }
            isFast = true
        }

        /** From here on it goes as fast as that of the PC, for films and for what measures the PC. */
        fun real() {
            client = Last(clientNanos())
            isFast = false
        }

        private const val UNLIMITED = 260
        private const val UNPAINTED = 8
    }
}
