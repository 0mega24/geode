package dev.omega24.geode.module.bars

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.ActionBar
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Stats
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.darker
import dev.omega24.geode.hud.hide
import dev.omega24.geode.hud.show
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements

/** Health, defense and mana in the middle above the strip, with the skill XP that you just got. */
class Main : Module() {
    override val help = "health, defense, mana and skill XP"

    override fun Scope.start() {
        Stats.ownBars(this)
        hide(
            VanillaHudElements.HEALTH_BAR,
            VanillaHudElements.ARMOR_BAR,
            VanillaHudElements.FOOD_BAR,
            VanillaHudElements.INFO_BAR,
            VanillaHudElements.INFO_BAR_FOREGROUND,
            VanillaHudElements.EXPERIENCE_LEVEL,
        )
        val bars = Bars()
        val skill = SkillGain()
        Stats.actionBarChanged.listen {
            bars.read(it)
            skill.read(it)
        }
        Incoming.tick.listen { skill.tick() }
        show(bars)
        show(skill)
    }
}

private class Bars : HudPart("bars", Zone.MIDDLE, 0) {
    override val width get() = 188
    override val height get() = 12

    private var health = Bar("", 1f)
    private var defense = Bar("", 1f)
    private var mana = Bar("", 1f)
    override val visible get() = health.text.isNotEmpty()

    private class Bar(val text: String, val share: Float)

    fun read(bar: ActionBar) {
        bar.health?.let { health = Bar("%,d".format(it.now), it.share) }
        bar.defense?.let { defense = Bar("%,d".format(it), 1f) }
        bar.mana?.let { mana = Bar("%,d/%,d".format(it.now, it.max), it.share) }
    }

    override fun Canvas.draw() {
        bar(0, 74, health, Theme.health)
        bar(77, 34, defense, Theme.defense)
        bar(114, 74, mana, Theme.mana)
    }

    /** The value stands inside in white, so it reads the same on the full and the empty part. */
    private fun Canvas.bar(x: Int, width: Int, bar: Bar, color: Int) =
        at(x.toFloat(), 0f) {
            tile(width, height, Theme.bar, Theme.barEdge, cut = 1)
            val filled = ((width - 2) * bar.share).toInt()
            fill(1, 1, filled, 5, color)
            fill(1, 6, filled, height - 7, darker(color))
            text(bar.text, (width - font.width(bar.text)) / 2, 2)
        }
}

private class SkillGain : HudPart("skill", Zone.MIDDLE, 1) {
    private var gain = ""
    private var skillName = ""
    private var percent = ""
    private var ticksLeft = 0

    override val visible get() = ticksLeft > 0
    override val height get() = 9

    // The same as the bars, so both move together; the text is centred inside.
    override val width get() = 188

    fun read(bar: ActionBar) {
        val skill = bar.skill ?: return
        gain = "+${skill.gain} "
        skillName = "${skill.name} "
        percent = skill.percent?.let { "%.1f%%".format(it) }.orEmpty()
        ticksLeft = SHOWN_TICKS
    }

    fun tick() {
        if (ticksLeft > 0) ticksLeft--
    }

    override fun Canvas.draw() {
        val full = font.width(gain) + font.width(skillName) + font.width(percent)
        var x = (width - full) / 2
        text(gain, x, 0, Theme.aqua)
        x += font.width(gain)
        text(skillName, x, 0, Theme.quiet)
        x += font.width(skillName)
        text(percent, x, 0, Theme.coins)
    }

    private companion object {
        const val SHOWN_TICKS = 60
    }
}
