package dev.omega24.geode.test

import dev.omega24.geode.engine.Clock
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.InactivityFpsLimit
import net.minecraft.client.Minecraft
import net.minecraft.util.Util
import java.util.concurrent.locks.LockSupport

/**
 * The time of a test game. It goes on by one tick as soon as the game has made one, so each picture is a tick and all
 * goes as fast as the PC can. Between two ticks it stands, so that how fast the PC is changes nothing. Minecraft asks it
 * through [Util], Geode also through [Clock]. The first of all tests, so that those after it have it.
 */
class TestClock : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (System.getProperty("geode.bench") == null && System.getProperty("geode.film") == null) start()
    }

    /** One for the whole game: Shared.kt takes this class only from its start, never from the code of an agent. */
    companion object {
        private const val TICK = 50_000_000L
        private const val MILLI = 1_000_000L

        /** Without a tick for so long the game waits for something, as while a world is made, and then time goes on. */
        private const val STUCK = 500_000_000L

        /** `scripts/game` freezes a game for minutes, and that is no time for it. */
        private const val LONGEST = 10_000_000_000L

        @Volatile
        private var isFast = false

        /** What the clock said at the last tick, and when that was. */
        @Volatile
        private var last = 0L to 0L

        /** The date minus the clock. */
        @Volatile
        private var toDate = 0L

        init {
            ClientTickEvents.END_CLIENT_TICK.register { if (isFast) tick(it) }
        }

        private fun nanos(): Long {
            val (said, at) = last
            val since = System.nanoTime() - at
            return said + if (isFast) (since - STUCK).coerceIn(0, LONGEST) else since
        }

        private fun tick(game: Minecraft) {
            last = nanos() + TICK to System.nanoTime()
            // It sleeps until its next tick by the clock of the PC, and only looks at this one when it wakes.
            LockSupport.unpark(game.singleplayerServer?.runningThread)
            // The tests set the options back, and each of these holds the game at the speed of a screen.
            game.options.enableVsync().let { if (it.get()) it.set(false) }
            game.options.framerateLimit().let { if (it.get() < UNLIMITED) it.set(UNLIMITED) }
            game.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED)
        }

        fun start() {
            if (isFast) return
            last = nanos().let { if (last.second == 0L) System.nanoTime() else it } to System.nanoTime()
            if (toDate == 0L) toDate = System.currentTimeMillis() - last.first / MILLI
            Clock.date = { toDate + nanos() / MILLI }
            Util.setTimeSource(::nanos)
            isFast = true
        }

        /** From here on it goes as fast as that of the PC, for films and for what measures the PC. */
        fun real() {
            last = nanos() to System.nanoTime()
            isFast = false
        }

        /** From here on it is this date, in milliseconds. */
        fun date(now: Long) {
            toDate = now - nanos() / MILLI
        }

        private const val UNLIMITED = 260
    }
}
