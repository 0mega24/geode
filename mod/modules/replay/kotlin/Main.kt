package dev.omega24.geode.module.replay

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.MixinEvents
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.show
import net.minecraft.client.Minecraft
import java.util.Locale

/**
 * Takes the place of the sign that ReplayMod draws over whatever stands at the top left. Outside of SkyBlock our HUD is
 * not drawn, so ReplayMod's own stays there.
 */
class Main : Module() {
    override val title = "Recording indicator"
    override val help = "ReplayMod"

    override fun Scope.start() {
        val style by setting("style", "Indicator style", DOT, Kind.Choice(listOf(DOT, TIME, "only when paused")))
        val sign = Sign()
        MixinEvents.recordingSign.listen {
            sign.read(it, style)
            !Boards.place.inSkyBlock
        }
        show(sign)
    }
}

private const val DOT = "dot"
private const val TIME = "dot and time"

private class Sign : HudPart("replay", Zone.CORNER, 0) {
    override val kind get() = PartKind.VALUE
    private var until = 0L
    private var isPaused = false
    private var text = ""

    override val visible get() = Dates.now() < until
    override val width get() = if (text.isEmpty()) {
        SIGN
    } else {
        SIGN + Space.APART +
            Minecraft.getInstance().font.width(text)
    }
    override val height get() = 9

    fun read(recording: MixinEvents.Recording, style: String) {
        isPaused = recording.isPaused
        text = when {
            isPaused -> "Paused"
            style == TIME -> clock(recording.millis / 1000)
            else -> ""
        }
        until = if (isPaused || style == DOT || style == TIME) Dates.now() + STAYS else 0
    }

    private fun clock(seconds: Long): String {
        val low = "%02d:%02d".format(Locale.ROOT, seconds / 60 % 60, seconds % 60)
        return if (seconds < 3600) low else "${seconds / 3600}:$low"
    }

    override fun Canvas.draw() {
        if (isPaused) {
            fill(0, 1, 2, SIGN + 1, Theme.quiet)
            fill(SIGN - 2, 1, 2, SIGN + 1, Theme.quiet)
        } else {
            spot(0, 2, SIGN, SIGN, Theme.red)
        }
        if (text.isNotEmpty()) text(text, SIGN + Space.APART, 0, Theme.quiet)
    }

    private companion object {
        const val SIGN = 5

        /** ReplayMod tells it in each frame and says nothing when it stops. */
        const val STAYS = 1000L
    }
}
