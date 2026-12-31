package dev.omega24.geode.module.info

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.show
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundSetTimePacket
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** FPS, TPS, ping and the clock in one line. TPS is measured as in Odin (BSD-3): by the time between time packets. */
class Main : Module() {
    override val page = SettingsPage.HUD
    override val title = "FPS, TPS, ping and clock"
    override val onByDefault get() = false

    override fun Scope.start() {
        val fps by switch("fps", "FPS")
        val tps by switch("tps", "TPS")
        val ping by switch("ping", "Ping")
        val clock by switch("clock", "Clock")
        val day by switch("day", "Server age (days)", false)
        val line = Line()
        val server = Server()
        var ticks = 0
        GameEvents.packet.listen { if (it is ClientboundSetTimePacket) server.time() }
        GameEvents.world.listen { server.reset() }
        GameEvents.tick.listen { game ->
            if (++ticks % 10 != 0) return@listen
            val player = game.player ?: return@listen
            line.text = Theme.paint(
                listOfNotNull(
                    if (fps) "§f${game.fps} §7fps" else null,
                    if (tps) "${server.color()}%.1f §7tps".format(server.tps) else null,
                    if (ping) "§f${player.connection.getPlayerInfo(player.uuid)?.latency ?: 0} §7ms" else null,
                    if (day) "§7day §f${(game.level?.gameTime ?: 0) / DAY}" else null,
                    if (clock) "§f${line.look.clock(LocalTime.now().format(CLOCK))}" else null,
                ).joinToString("  "),
            )
        }
        show(line)
    }

    private companion object {
        const val DAY = 24_000
        val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}

private class Server {
    private val samples = ArrayDeque<Float>()
    private var last = 0L
    val tps get() = if (samples.isEmpty()) 20f else samples.average().toFloat()

    fun time() {
        val now = Dates.now()
        if (last > 0) samples.addLast((20_000f / (now - last + 1)).coerceIn(0f, 20f))
        if (samples.size > 10) samples.removeFirst()
        last = now
    }

    fun reset() {
        samples.clear()
        last = 0
    }

    fun color() = if (tps > 18) {
        "§f"
    } else if (tps > 14) {
        "§e"
    } else {
        "§c"
    }
}

private class Line : HudPart("info", Zone.NOTES, 0) {
    override val kind get() = PartKind.VALUE
    override val comes get() = TEXT + (Style.CLOCK to "24 h")
    var text: Component = Component.empty()

    override val width get() = Minecraft.getInstance().font.width(text)
    override val height get() = 9

    override fun Canvas.draw() = text(text, 0, 0)
}
