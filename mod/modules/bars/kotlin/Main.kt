package dev.omega24.geode.module.bars

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.game.Ability
import dev.omega24.geode.game.ActionBar
import dev.omega24.geode.game.ActionBar.NowAndMax
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.ManaGuess
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.Skills
import dev.omega24.geode.game.Weight
import dev.omega24.geode.game.lore
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Icon
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.PartStyle
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Trait
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.approach
import dev.omega24.geode.hud.hide
import dev.omega24.geode.hud.lighter
import dev.omega24.geode.hud.show
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.util.ARGB
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.ai.attributes.Attributes
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** Health, defense and mana inside the strip, with the skill XP that you just got. */
class Main : Module() {
    override val page = SettingsPage.HUD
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
        val bars = Bars({ icons }, { effects }, BarLook({ style }, { thick }, { wide }, { number }))
        val skill = SkillGain()
        val wantsExtras by switch("extras", "Vitality, healing, air and pressure")
        val riftTime by switch("riftTime", "Rift time")
        val speed by switch("speed", "Speed when it changes", false)
        val extras = Extras({ wantsExtras }, { speed }, { riftTime })
        ScreenTextReader.actionBarChanged.listen {
            bars.read(it)
            skill.read(it)
            extras.read(it)
        }
        GameEvents.used.listen {
            bars.used(
                Minecraft
                    .getInstance()
                    .player
                    ?.mainHandItem
                    ?.lore
                    .orEmpty(),
            )
        }
        GameEvents.world.listen { bars.leave() }
        hideHeartsWhile { bars.visible }
        GameEvents.tick.listen {
            bars.tick(it.player)
            skill.tick()
            extras.tick(it.player)
        }
        show(bars)
        show(skill)
        show(extras)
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

private class Bars(
    private val hasIcons: () -> Boolean,
    private val hasEffects: () -> Boolean,
    private val shape: BarLook,
) : HudPart("bars", Zone.MIDDLE, 0) {
    override val kind get() = PartKind.VALUE
    override val hasCard get() = true
    override val comes get() = mapOf<Trait<*>, String>(Style.NUMBERS to "full")
    private val side get() = if (card) SIDE else 0
    override val width get() = maxOf(narrowest, health.width + mana.width + 2 * GAP + DEFENSE) + 2 * side

    /** Above the hotbar of the game they are as wide as that, in place of the hearts and the food. */
    private val isAtHotbar get() = Hud.hasHotbar && !Hud.hasStrip && !isPlaced
    private val narrowest get() = if (isAtHotbar) HOTBAR else 0
    override val height get() = high + 2 * side
    private val high get() = if (shape.number() == "above") LINE + shape.thick else maxOf(LEAST, shape.thick)

    /** Where the bar and the numbers start, from the top. */
    private val line get() = if (shape.number() == "above") LINE else (high - shape.thick) / 2
    private val words get() = if (shape.number() == "above") TEXT else (high - 7) / 2
    override val inStrip get() = true
    override val weight get() = Weight.BIG
    override val visible get() = health.amount != null

    private val health = Bar(Icon.HEART, hasIcons, ::healthColor)
    private val mana = Bar(Icon.STAR, hasIcons) { Theme.mana }
    private val guess = ManaGuess()
    private var defense = ""

    /** The look that the health was written in. */
    private var shown: PartStyle? = null

    private val healthNow = HealthNow()
    private var overflow = 0

    /** A warning, as in Skyblocker: the colour of the hearts that the game has then. */
    private fun healthColor(): Int {
        val player = Minecraft.getInstance().player
        return when {
            player == null || !hasEffects() -> Theme.health
            player.hasEffect(MobEffects.WITHER) -> Theme.dark
            player.hasEffect(MobEffects.POISON) -> Theme.defense
            else -> Theme.health
        }
    }

    /** Another island may not say it, and then the old number would stay. */
    fun leave() {
        defense = ""
    }

    fun used(lore: List<String>) {
        guess.click(Ability.cost(lore) ?: return, Dates.now())
        showMana()
    }

    fun read(bar: ActionBar) {
        bar.health?.let { healthNow.read(it, Minecraft.getInstance().player?.health ?: 0f) }
        showHealth()
        if (bar.mana != null) overflow = bar.overflow
        guess.read(bar, Dates.now())
        showMana()
        bar.defense?.let { defense = look.number(it.toLong()) }
    }

    /** The action bar comes twice a second at best, and not always with everything. */
    fun tick(player: LocalPlayer?) {
        guess.tick(Dates.now())
        if (guess.isGuess) showMana()
        if (player == null) return
        healthNow.tick(player.health, player.maxHealth, Boards.place.island == "The Rift")
        showHealth()
    }

    private fun showHealth() {
        val new = healthNow.amount
        if (new == health.amount && shown === look) return
        shown = look
        health.set(new, new?.let { look.number(it.now.toLong()) }.orEmpty())
    }

    private fun showMana() {
        val new = guess.amount ?: return
        val sign = if (guess.isGuess && new.now < new.max) "~" else ""
        val over = if (overflow > 0) " +${look.number(overflow.toLong())}" else ""
        mana.set(new, "$sign${look.number(new.now.toLong())}/${look.number(new.max.toLong())}$over", overflow)
    }

    override fun Canvas.draw() {
        if (card) tile(width, height)
        at(side.toFloat(), side.toFloat()) { bars() }
    }

    private fun Canvas.bars() {
        with(health) { draw(0) }
        val manaX = this@Bars.width - 2 * side - mana.width
        if (defense.isNotEmpty()) {
            // A plain number: defense is never "half full".
            val x = if (isAtHotbar) {
                (health.width + manaX - ICON - font.width(defense)) / 2
            } else {
                health.width + GAP
            }
            Icon.SHIELD.draw(this, x, words, Theme.green)
            text(defense, x + ICON, words, Theme.green)
        }
        with(mana) { draw(manaX) }
    }

    private inner class Bar(private val icon: Icon, private val hasIcon: () -> Boolean, private val color: () -> Int) {
        var amount: NowAndMax? = null
            private set
        private var text = ""
        private var filled = -1f

        private var letters = 0

        /** Large numbers need more than the usual room. */
        val width: Int get() {
            val line = if (isAtHotbar) AT_HOTBAR else shape.width()
            return if (shape.number() == "off") line else maxOf(line, letters)
        }

        /** Runs behind the bar, so a hit stays visible for a moment. */
        private var trail = 0f

        /** What Hypixel counts beside the amount. */
        private var beside = 0

        fun set(new: NowAndMax?, text: String, beside: Int = 0) {
            amount = new
            this.beside = beside
            this.text = text
            letters = ICON + Minecraft.getInstance().font.width(text)
        }

        fun Canvas.draw(x: Int) = at(x.toFloat(), 0f) {
            // Hypixel says no mana while you hold a drill; above the hotbar its bar keeps the place.
            val amount = amount ?: return@at if (isAtHotbar) shape.draw(this, 0, line, width, emptyList()) else Unit
            if (filled < 0) filled = amount.share
            filled = approach(filled, amount.share, seconds, 14f)
            trail = if (trail < filled) filled else approach(trail, filled, seconds, 3f)
            val color = color()
            // Low: the number and its sign beat like a heart.
            val turn = Dates.now() % BEAT * 2 * PI / BEAT
            val beat = if (amount.share >= LOW) 0f else (sin(turn) + 1).toFloat() / 2
            val shade = ARGB.srgbLerp(beat, Theme.letters(color), Theme.text)
            val parts = mutableListOf(
                BarLook.Part(trail, ARGB.color(TRAIL, lighter(color))),
                BarLook.Part(filled, color),
            )
            // What is over the maximum is absorption; it is the last part of the line.
            if (amount.now > amount.max) {
                parts += BarLook.Part(1f, Theme.coins)
                parts += BarLook.Part(amount.max / amount.now.toFloat(), color)
            }
            if (beside > 0) parts += BarLook.Part((beside / amount.max.toFloat()).coerceAtMost(1f), lighter(color))
            shape.draw(this, 0, line, width, parts)
            if (shape.number() == "off") return@at
            val from = if (hasIcon()) ICON else 0
            if (hasIcon()) {
                icon
                    .draw(this, if (shape.isInside) 2 else 0, words, if (shape.isInside) Theme.text else shade)
            }
            if (shape.isInside) {
                // White on the colour of the bar; low health still beats.
                text(text, from + (width - from - font.width(text)) / 2, words, if (beat > 0) shade else Theme.text)
            } else {
                text(text, from, words, shade)
            }
        }
    }

    private companion object {
        const val SIDE = 6
        const val HOTBAR = 182
        const val AT_HOTBAR = 65
        const val DEFENSE = 36
        const val GAP = 8

        /** As far from its sign, and as high, as the other numbers of the strip. */
        const val ICON = 10
        const val TEXT = 1
        const val LINE = 10
        const val LEAST = 9
        const val TRAIL = 150
        const val LOW = 0.3f
        const val BEAT = 900L
    }
}

/** What only sometimes says something: each stands here while it does. */
private class Extras(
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
        val new = Theme.paint("§7${skill.name}$number")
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
