package dev.omega24.geode.module.gamehud

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import net.minecraft.client.Minecraft

/** How far you hold the jump of a horse, from the bottom to the top. */
internal class JumpBar : HudPart("jump", Zone.GAME, 100) {
    override val title = "Horse jump bar"
    override val width = 5
    override val height = 46
    override val kind get() = PartKind.PICTURE
    private val player get() = Minecraft.getInstance().player
    var isOn = false
    override val visible get() = isOn && player?.jumpableVehicle() != null

    override fun Canvas.draw() {
        spot(0, 0, width, height, Theme.meter)
        val player = player ?: return
        val waits = (player.jumpableVehicle()?.jumpCooldown ?: 0) > 0
        val full = if (waits) height else (height * player.jumpRidingScale).toInt()
        if (full > 2) spot(0, height - full, width, full, if (waits) Theme.quiet else Theme.accent)
    }
}
