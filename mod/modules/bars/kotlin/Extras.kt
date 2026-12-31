package dev.omega24.geode.module.bars

import dev.omega24.geode.game.ActionBar
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Icon
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.entity.ai.attributes.Attributes
import kotlin.math.roundToInt

/** What only sometimes says something: each stands here while it does. */
class Extras(
    private val isWanted: () -> Boolean,
    private val hasSpeed: () -> Boolean,
    private val hasRiftTime: () -> Boolean,
) : HudPart("extras", Zone.MIDDLE, 1) {
    override val kind get() = PartKind.PASSING

    private class Extra(val icon: Icon, val isWanted: () -> Boolean, val color: () -> Int) {
        var text = ""

        /** How full its bar is; without one there is only the text. */
        var share: Float? = null
        var ticksLeft = 0

        fun show(new: String, ticks: Int) {
            if (new != text) text = new
            ticksLeft = ticks
        }
    }

    private val vitality = Extra(Icon.HEART, isWanted) { Theme.red }
    private val healing = Extra(Icon.HEART, isWanted) { Theme.green }
    private val air = Extra(Icon.BUBBLE, isWanted) { Theme.aqua }
    private val pressure = Extra(Icon.WAVES, isWanted) { Theme.blue }
    private val speed = Extra(Icon.BOLT, isWanted) { Theme.text }
    private val riftTime = Extra(Icon.CLOCK, hasRiftTime) { Theme.purple }
    private val all = listOf(riftTime, vitality, healing, air, pressure, speed)
    private var shown = emptyList<Extra>()
    private var lastSpeed = -1

    override val title get() = "Extra stats"
    override val comes get() = TEXT + (Style.NUMBERS to "full")
    override val height get() = 9
    override val width get() = widest
    override val visible get() = shown.isNotEmpty()
    private var widest = 0

    fun read(bar: ActionBar) {
        bar.vitality?.let {
            vitality.show("${look.number(it.now.toLong())}/${look.number(it.max.toLong())}", BAR_TICKS)
        }
        bar.healing?.let { healing.show("+${look.number(it.toLong())}", BAR_TICKS) }
        bar.riftTime?.let {
            riftTime.show(it, BAR_TICKS)
            riftTime.share = Minecraft.getInstance().player?.experienceProgress // runs down with the time
        }
        bar.pressure?.let { pressure.show("$it%", BAR_TICKS) }
        measure()
    }

    fun tick(player: LocalPlayer?) {
        for (extra in all) if (extra.ticksLeft > 0) extra.ticksLeft--
        if (player == null) return
        if (player.airSupply < player.maxAirSupply) {
            air.show("${(player.airSupply / 20).coerceAtLeast(0)} s", 2)
        }
        // The base is what SkyBlock gives you; running adds to it.
        val now = (player.getAttributeBaseValue(Attributes.MOVEMENT_SPEED) * 1000).roundToInt()
        if (hasSpeed() && now != lastSpeed && lastSpeed >= 0) speed.show("$now", SPEED_TICKS)
        lastSpeed = now
        measure()
    }

    private fun measure() {
        val font = Minecraft.getInstance().font
        shown = all.filter { it.ticksLeft > 0 && it.isWanted() }
        widest = shown.sumOf { ICON + font.width(it.text) + barRoom(it) + GAP } - GAP
    }

    private fun barRoom(extra: Extra) = if (extra.share == null) 0 else NEAR + BAR

    override fun Canvas.draw() {
        var x = 0
        for (extra in shown) {
            val color = extra.color()
            extra.icon.draw(this, x, 0, color)
            text(extra.text, x + ICON, 0, color)
            val end = x + ICON + font.width(extra.text)
            extra.share?.let { meter(end + NEAR, 3, BAR, it, color) }
            x = end + barRoom(extra) + GAP
        }
    }

    private companion object {
        const val ICON = 9
        const val GAP = 8
        const val NEAR = 2
        const val BAR = 40

        /** The action bar comes every half second or so, and sometimes without a piece. */
        const val BAR_TICKS = 40
        const val SPEED_TICKS = 60
    }
}
