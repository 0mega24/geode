package dev.omega24.geode.module.bars

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.ActionBar
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.Skills
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.approach
import dev.omega24.geode.hud.hide
import dev.omega24.geode.hud.show
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements

/** Health, defense and mana inside the strip, with the skill XP that you just got. */
class Main : Module() {
    override val title = "Health, Mana and skill XP"

    override fun Scope.start() {
        ScreenTextReader.ownBars(this)
        hide(
            VanillaHudElements.ARMOR_BAR,
            VanillaHudElements.FOOD_BAR,
            VanillaHudElements.AIR_BAR,
            // Without the hotbar of the game they would lie under the bars.
            VanillaHudElements.INFO_BAR,
            VanillaHudElements.INFO_BAR_FOREGROUND,
            VanillaHudElements.EXPERIENCE_LEVEL,
        )
        val icons by switch("icons", "Health and mana icons", false)
        val style by setting("style", "Bar style", "line", Kind.Choice(BarLook.STYLES))
        val number by setting("number", "Numbers", "above", Kind.Choice(listOf("above", "inside", "off")))
        val thick by setting("height", "Bar height", 3, Kind.Number(1..8))
        val wide by setting("width", "Bar width", 68, Kind.Number(40..120, 4))
        val effects by switch("effects", "Poison and wither color")
        var together = ALL

        fun bars(piece: Piece? = null) = Bars(
            { icons },
            { effects },
            BarLook({ style }, { thick }, { wide }) { piece?.number(number, together == NOTHING) ?: number },
            piece,
        )
        val bars = bars()
        val pieces = Piece.entries.map(::bars)
        var all = listOf(bars)
        val skill = SkillGain()
        val wantsExtras by switch("extras", "Vitality, healing, air and pressure")
        val riftTime by switch("riftTime", "Rift time")
        val speed by switch("speed", "Speed when it changes", false)
        val extras = Extras({ wantsExtras }, { speed }, { riftTime }, { bars.now })
        val more = setting("more", "More numbers", "", MORE) { extras.pick(it) }
        extras.pick(more.value)
        onStop { ScreenTextReader.ownsTrueDefense = false }
        ScreenTextReader.actionBarChanged.listen {
            for (one in all) one.read(it)
            skill.read(it)
            extras.read(it)
        }
        val instantMana by switch("instantMana", "Instant mana use")
        GameEvents.used.listen { if (instantMana) all.forEach(Bars::used) }
        GameEvents.world.listen {
            all.forEach(Bars::leave)
            extras.leave()
        }
        hideHeartsWhile { bars.visible }
        GameEvents.tick.listen {
            for (one in all) one.tick(it.player)
            skill.tick()
            extras.tick(it.player)
        }
        val parts = part()

        fun put(kept: String) {
            together = kept
            parts.stop()
            val own = pieces.filter { kept == NOTHING || (kept != ALL && it.piece?.isNumber == false) }
            all = own + bars
            own.ifEmpty { all }.forEach { parts.show(it) }
        }
        put(setting("together", "Keep together", ALL, Kind.Choice(listOf(ALL, "bar and number", NOTHING)), ::put).value)
        show(skill)
        show(extras)
    }

    private fun Extras.pick(words: String) {
        more = MORE.split(words).filter { it in MORE.known }
        ScreenTextReader.ownsTrueDefense = hasTrueDefense
    }

    private companion object {
        const val ALL = "all"
        const val NOTHING = "nothing"
        val MORE = ListSetting("Add a number", known = Extras.MORE)
    }

    /** Until our health is known, those of the game are all there is. */
    private fun Scope.hideHeartsWhile(isShown: () -> Boolean) {
        val hearts = part()
        var isHidden = false
        GameEvents.tick.listen {
            if (isShown() == isHidden) return@listen
            isHidden = !isHidden
            if (isHidden) hearts.hide(VanillaHudElements.HEALTH_BAR) else hearts.stop()
        }
    }
}

/** The skill you just used: its level, what you got, and how far the level is. */
private class SkillGain : HudPart("skill", Zone.MIDDLE, 2) {
    override val kind get() = PartKind.PASSING
    private var label = Theme.paint("")
    private var gain = ""
    private var share = 0f
    private var filled = 0f
    private var ticksLeft = 0

    override val visible get() = ticksLeft > 0
    override val height get() = 13
    override val comes get() = TEXT + (Style.NUMBERS to "full")
    override val width get() = 116

    fun read(bar: ActionBar) {
        val skill = bar.skill ?: return
        val level = Skills.read(skill, ScreenTextReader.tab.skillLevel(skill.name))
        Skills.keep(skill.name)
        // Pink for a level that Hypixel does not give you, because the skill ends before it.
        val number = level?.let { " ${if (it.over) "§d" else "§f"}${it.level}" }.orEmpty()
        val new = Theme.paint("§7${skill.name}$number", look.ink)
        if (new != label) filled = 0f
        label = new
        gain = "+${look.numbers(skill.gain)}"
        share = ((level?.percent ?: skill.percent ?: 0f) / 100).coerceIn(0f, 1f)
        ticksLeft = SHOWN_TICKS
    }

    fun tick() {
        if (ticksLeft > 0) ticksLeft--
    }

    override fun Canvas.draw() {
        filled = approach(filled, share, seconds, 8f)
        text(label, 0, 0)
        textRight(gain, width, 0, Theme.aqua)
        meter(0, 10, width, filled, Theme.aqua)
    }

    private companion object {
        const val SHOWN_TICKS = 60
    }
}
