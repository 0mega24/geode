package dev.omega24.geode.module.alerts

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Alert
import dev.omega24.geode.game.Alerts
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Stats
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Spring
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.show
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

/** The only place where alerts get their look and sound. */
class Main : Module() {
    override val page = Page.ALERTS
    override val title = "Alerts"
    override val help = "A short text above the crosshair and one sound when something needs you"

    override fun Scope.start() {
        val sound by switch("sound", "Play a sound")
        val seconds by setting("seconds", "Time on the screen", 3, Kind.Number(1..10, unit = " s"))
        // One switch for each kind, in the order of the patterns.
        val wanted = Triggers.CHAT.associateWith { setting(it.key, it.title, it.isOn, Kind.Switch) }
        val forge by switch("forge", "A forge is ready")
        val banner = Banner { seconds * 1000L }
        Alerts.raised.listen {
            banner.add(it)
            if (sound && it.isLoud) Alerts.ding()
        }
        Chats.heard.listen { message ->
            for ((trigger, setting) in wanted) {
                if (setting.value) trigger.read(message.coded, message.plain)?.let(Alerts::raise)
            }
        }
        var ready = -1
        Stats.tabRead.listen { tab ->
            val lines = tab.section("Forges")?.lines ?: return@listen
            val now = lines.count { "Ready!" in it }
            // The first look only tells how it was before you came.
            if (forge && ready in 0 until now) {
                Alerts
                    .raise(
                        "§aForge ready: ${lines.first { "Ready!" in it }.substringAfter(") ").substringBefore("§7:")}",
                    )
            }
            ready = now
        }
        show(banner)
    }
}

private class Banner(private val lifetime: () -> Long) : HudPart("alerts", Zone.ALERT, 0) {
    private class Line(val text: Component, val end: Long) {
        val size = Spring(0.6f)
    }

    private val lines = mutableListOf<Line>()

    override val width get() = 0
    override val height get() = lines.size * LINE
    override val visible: Boolean get() {
        val now = System.currentTimeMillis()
        lines.removeIf { it.end < now }
        return lines.isNotEmpty()
    }

    fun add(alert: Alert) {
        lines += Line(Theme.paint(alert.text), System.currentTimeMillis() + lifetime())
        if (lines.size > MOST) lines.removeFirst()
    }

    override fun Canvas.draw() {
        lines.forEachIndexed { i, line ->
            // Long texts get smaller, so they stay between the cards.
            val room = Minecraft.getInstance().window.guiScaledWidth / 3f
            val full = minOf(2f, room / font.width(line.text))
            val size = line.size.step(1f, seconds) * full
            at(-font.width(line.text) * size / 2, i * LINE + LINE / 2 - 4 * size, size) { text(line.text, 0, 0) }
        }
    }

    private companion object {
        const val LINE = 20
        const val MOST = 3
    }
}
