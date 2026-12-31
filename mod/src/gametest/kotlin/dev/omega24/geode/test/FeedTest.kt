package dev.omega24.geode.test

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Signal
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Feed
import dev.omega24.geode.game.Incoming
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket
import net.minecraft.network.protocol.game.ClientboundResetScorePacket
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket
import net.minecraft.network.protocol.game.ClientboundSetScorePacket
import net.minecraft.world.level.GameType
import net.minecraft.world.scores.DisplaySlot
import net.minecraft.world.scores.PlayerTeam

/**
 * `test FeedTest shops`: plays a segment of real play. After each tick [Boards] must have what the game itself holds,
 * read anew by the way that was used before [Feed]. Then both ways take all its packets once more, for the time.
 */
class FeedTest : FabricClientGameTest {
    private val packets = ArrayList<Packet<*>>()
    private val wrong = LinkedHashSet<String>()
    private var ticks = 0

    override fun runTest(context: ClientGameTestContext) {
        val name = System.getProperty("geode.rows")?.ifEmpty { null } ?: return
        val scope = Scope("feed test")
        context.on { with(scope) { Incoming.packet.listen { packets += it } } }
        try {
            Raw(context).play(Segment.ALL.first { it.name == name }.file, 0, Int.MAX_VALUE) { compare(context) }
        } finally {
            context.on { scope.stop() }
        }
        context.on { time(name) }
        context.on { game ->
            game.level?.disconnect(Component.empty())
            game.disconnect(TitleScreen(), false)
        }
        check(ticks > 0 && wrong.isEmpty()) { "$ticks ticks; ${wrong.take(5)}" }
    }

    private fun compare(context: ClientGameTestContext) = context.on { game ->
        if (game.level == null || game.player == null) return@on
        ticks++
        val sidebar = sidebar(game)
        val tab = tab(game)
        if (sidebar != Boards.sidebar.map { it.string }) wrong += "sidebar ${Boards.sidebar.map { it.string }}, not $sidebar"
        if (tab != Boards.tab.map { it.string }) wrong += "tab ${Boards.tab.map { it.string } - tab}, not ${tab - Boards.tab.map { it.string }}"
    }

    private fun sidebar(game: Minecraft): List<String> {
        val board = game.level!!.scoreboard
        val shown = board.getDisplayObjective(DisplaySlot.SIDEBAR) ?: return emptyList()
        val scores = board.listPlayerScores(shown).filterNot { it.isHidden }
        return listOf(shown.displayName.string) + scores
            .sortedWith(compareBy({ -it.value() }, { it.owner().lowercase() }))
            .take(15)
            .map { PlayerTeam.formatNameForTeam(board.getPlayersTeam(it.owner()), it.ownerName()).string }
    }

    private fun tab(game: Minecraft) = game.player!!
        .connection.listedOnlinePlayers
        .sortedWith(
            compareBy(
                { -it.tabListOrder },
                { it.gameMode == GameType.SPECTATOR },
                { it.team?.name.orEmpty() },
                { it.profile.name().lowercase() },
            ),
        ).take(80)
        .map { game.gui.hud.tabList.getNameForDisplay(it).string }

    /** All packets through one signal with a `when`, as before, and through a table. Both have the one group of readers. */
    private fun time(name: String) {
        val scope = Scope("feed time")
        val before = Signal<Packet<*>>()
        var old = 0
        with(scope) { before.listen { if (isOld(it)) old++ } }
        val own = packets.count(::isOld)
        val read = packets.count { isOld(it) && !(it is ClientboundPlayerInfoUpdatePacket && it.actions() == PING) }
        fun nanos(run: (Packet<*>) -> Unit) = List(ROUNDS) {
            val from = System.nanoTime()
            packets.forEach(run)
            System.nanoTime() - from
        }.sorted()[ROUNDS / 2] / 1e6
        val was = nanos(before::send)
        val now = nanos(Feed::send)
        scope.stop()
        println(
            "FEED %s: %d ticks, %d packets, %d of the group, %d make it read; signal %.3f ms, table %.3f ms, a tick %.5f ms"
                .format(name, ticks, packets.size, own, read, was, now, now / ticks),
        )
        check(now / ticks < MOST_MS) { "$now ms for $ticks ticks" }
    }

    private fun isOld(packet: Packet<*>) = when (packet) {
        is ClientboundSetScorePacket, is ClientboundResetScorePacket, is ClientboundSetObjectivePacket,
        is ClientboundSetDisplayObjectivePacket, is ClientboundSetPlayerTeamPacket,
        is ClientboundPlayerInfoUpdatePacket, is ClientboundPlayerInfoRemovePacket,
        -> true

        else -> false
    }

    private companion object {
        val PING = setOf(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LATENCY)
        const val ROUNDS = 50
        const val MOST_MS = 0.1
    }
}
