package dev.omega24.geode.module.boss

import dev.omega24.geode.core.Kind as SettingKind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.IslandEvents
import dev.omega24.geode.game.Mobs.mobs
import dev.omega24.geode.game.SidebarLine.SidebarLineKind
import dev.omega24.geode.game.Sidebars
import dev.omega24.geode.game.bossEvents
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.hide
import dev.omega24.geode.hud.show
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.world.BossEvent.BossBarColor

/** Boss bars as a name over a thin line. Hypixel also uses them for events, where the line says nothing. */
class Main : Module() {
    override val title = "Boss bar"

    override fun Scope.start() {
        val most by setting("most", "Bars at once", 2, SettingKind.Number(0..5))
        val full by switch("full", "Full bars under events", false)
        hide(VanillaHudElements.BOSS_BAR)
        val own by switch("slayer", "Slayer boss")
        val slayer = Slayer()
        mobs { slayer.look() }
        show(Bars({ most }, { full }, { slayer.takeIf { own && it.now != null } }))
    }
}

private class Bars(private val most: () -> Int, private val full: () -> Boolean, private val slayer: () -> Slayer?) :
    HudPart("boss", Zone.TOP, 0) {
    override val kind get() = PartKind.CALL

    private class Bar(val name: Component, val share: Float, val color: Int)

    private var bars = emptyList<Bar>()

    override val comes get() = TEXT + (Style.WIDE to "100")
    private val line get() = wide(LINE)
    override val width get() = maxOf(line, bars.maxOf { Minecraft.getInstance().font.width(it.name) })
    override val height get() = bars.sumOf(::height)
    override val visible: Boolean get() {
        val own = slayer()?.let { Bar(it.text, it.now?.share ?: 1f, Theme.red) }
        bars = listOfNotNull(own) + Minecraft
            .getInstance()
            .bossEvents
            .filter { !Sidebars.isOwned(SidebarLineKind.HAPPENING) || IslandEvents.bar(it.name) == null }
            .take(most())
            .map { Bar(it.name, it.progress, color(it.color)) }
        return bars.isNotEmpty()
    }

    private fun height(bar: Bar) = if (hasLine(bar)) 15 else 11

    private fun hasLine(bar: Bar) = bar.share < 1f || full()

    override fun Canvas.draw() {
        var y = 0
        for (bar in bars) {
            text(bar.name, (width - font.width(bar.name)) / 2, y)
            if (hasLine(bar)) meter((width - line) / 2, y + 10, line, bar.share, bar.color)
            y += height(bar)
        }
    }

    private fun color(color: BossBarColor) =
        when (color) {
            BossBarColor.RED -> Theme.red
            BossBarColor.GREEN -> Theme.green
            BossBarColor.BLUE -> Theme.aqua
            BossBarColor.YELLOW -> Theme.yellow
            BossBarColor.WHITE -> Theme.text
            else -> Theme.pink
        }

    private companion object {
        const val LINE = 182
    }
}
