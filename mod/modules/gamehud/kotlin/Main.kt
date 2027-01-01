package dev.omega24.geode.module.gamehud

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.VANILLA
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.hud.GameHud
import dev.omega24.geode.hud.GamePart
import dev.omega24.geode.hud.Pulse
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.hide
import dev.omega24.geode.hud.redraw
import dev.omega24.geode.hud.show
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.DeltaTracker
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.contextualbar.ExperienceBar
import net.minecraft.network.chat.Component
import net.minecraft.util.ARGB

/** The HUD of the game itself: where its bars stand, its crosshair, and what of it you do not want to see. */
class Main : Module() {
    override val title = "Hotbar, XP bar and crosshair"

    override fun Scope.start() {
        show(GamePart("Hotbar", setOf(VanillaHudElements.HOTBAR), top = 22, height = 22))
        show(GamePart("XP bar", LEVEL_BAR, top = 36, height = 12))
        show(GamePart("Action bar", setOf(VanillaHudElements.OVERLAY_MESSAGE), top = 72, height = 9))

        whileOn("effects", "Hide effect icons") { hide(VanillaHudElements.MOB_EFFECTS) }
        val bag = switch("bag", "Hide effects in the inventory") { GameHud.hidesEffects = it }
        GameHud.hidesEffects = bag.value
        onStop { GameHud.hidesEffects = true }
        whileOn("itemName", "Hide held item name") { hide(VanillaHudElements.HELD_ITEM_TOOLTIP) }
        crosshair()
        val jump = JumpBar()
        show(jump)
        whileOn("jump", "Upright horse jump bar") {
            jump.isOn = true
            onStop { jump.isOn = false }
            redraw(VanillaHudElements.INFO_BAR) { graphics, draw ->
                val game = Minecraft.getInstance()
                if (game.player?.jumpableVehicle() == null) return@redraw draw.run()
                if (game.gameMode?.hasExperience() == true) {
                    ExperienceBar(game).extractBackground(graphics, DeltaTracker.ZERO)
                }
            }
        }
        level()
        pulse()
    }

    private fun Scope.pulse() {
        val least by setting("pulseFrom", "Hotbar animation from", 5, Kind.Number(1..50, 1, "%"))
        val own = part()

        fun use(look: String) {
            own.stop()
            if (look !in PULSES) return
            val pulse = Pulse(shakes = look == SHAKE)
            val changes = Changes()
            GameHud.pulse = pulse
            own.onStop { GameHud.pulse = null }
            with(own) {
                GameEvents.world.listen { changes.leave() }
                ScreenTextReader.actionBarChanged.listen { bar ->
                    changes.read(bar, least)?.let { (change, share) -> pulse.start(change, share) }
                }
            }
        }
        val look = setting("pulse", "Hotbar animation", OFF, Kind.Choice(listOf(OFF) + PULSES), ::use)
        use(look.value)
    }

    private fun Scope.crosshair() {
        val look = Crosshair()
        val own = part()

        fun use() {
            own.stop()
            if (look.isOfGame) return
            own.redraw(VanillaHudElements.CROSSHAIR) { graphics, draw -> look.draw(graphics, draw) }
        }
        val shape = setting("cross", "Crosshair", VANILLA, Kind.Choice(listOf(VANILLA) + Crosshair.SHAPES, OLD)) {
            look.shape = it
            use()
        }
        val color = setting("crossColor", "Crosshair color", VANILLA, COLORS) {
            look.color = Theme.named(it)
            use()
        }
        val size = setting("crossSize", "Crosshair size", 100, Kind.Number(50..300, 25, "%")) {
            look.percent = it
            use()
        }
        val third = switch("crossThird", "Crosshair in third person", false) {
            look.inThird = it
            use()
        }
        look.shape = shape.value
        look.color = Theme.named(color.value)
        look.percent = size.value
        look.inThird = third.value
        use()
    }

    private fun Scope.level() {
        var color = GREEN
        var hasOutline = true
        val own = part()

        fun use() {
            own.stop()
            if (color == GREEN && hasOutline) return
            own.redraw(VanillaHudElements.EXPERIENCE_LEVEL) { graphics, _ -> level(graphics, color, hasOutline) }
        }
        val chosen = setting("level", "Level number color", VANILLA, COLORS) {
            color = Theme.named(it) ?: GREEN
            use()
        }
        val outline = switch("outline", "Level number outline") {
            hasOutline = it
            use()
        }
        color = Theme.named(chosen.value) ?: GREEN
        hasOutline = outline.value
        use()
    }

    /** As the game draws it, which has no choice of its own. */
    private fun level(graphics: GuiGraphicsExtractor, color: Int, hasOutline: Boolean) {
        val game = Minecraft.getInstance()
        val level = game.player?.experienceLevel ?: return
        if (level <= 0 || game.gameMode?.hasExperience() != true) return
        val text = Component.translatable("gui.experience.level", level)
        val x = (graphics.guiWidth() - game.font.width(text)) / 2
        val y = graphics.guiHeight() - LEVEL_TOP
        if (hasOutline) {
            for ((right, down) in SIDES) graphics.text(game.font, text, x + right, y + down, BLACK, false)
        }
        graphics.text(game.font, text, x, y, color, false)
    }

    /** What [start] does counts only while the switch is on. */
    private fun Scope.whileOn(name: String, title: String, start: Scope.() -> Unit) {
        val own = part()
        val setting = switch(name, title, false) { if (it) own.start() else own.stop() }
        if (setting.value) own.start()
    }

    private companion object {
        const val OFF = "off"
        const val SHAKE = "color and shake"
        val PULSES = listOf("color", SHAKE)
        val OLD = mapOf("as in the game" to VANILLA)
        val COLORS = Kind.Choice(listOf(VANILLA) + Theme.names, OLD)
        val LEVEL_BAR = setOf(
            VanillaHudElements.INFO_BAR,
            VanillaHudElements.INFO_BAR_FOREGROUND,
            VanillaHudElements.EXPERIENCE_LEVEL,
        )
        val GREEN = ARGB.color(128, 255, 32)
        val BLACK = ARGB.color(0, 0, 0)
        const val LEVEL_TOP = 35
        val SIDES = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
    }
}
