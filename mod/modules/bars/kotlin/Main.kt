package dev.omega24.geode.module.bars

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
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
import dev.omega24.geode.hud.BarText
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
import kotlin.math.PI
import kotlin.math.sin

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

/** What of the bars can have a place of its own. [part] is the name of it in the settings. */
private enum class Piece(val part: String, val title: String) {
    HEALTH("health", "Health"),
    HEALTH_NUMBER("healthNumber", "Health number"),
    DEFENSE("defense", "Defense"),
    MANA("mana", "Mana"),
    MANA_NUMBER("manaNumber", "Mana number"),
    ;

    val isNumber get() = this == HEALTH_NUMBER || this == MANA_NUMBER

    /** Where the number stands when you chose [number], and [isApart] from its bar or not. */
    fun number(number: String, isApart: Boolean) = when {
        number == "off" -> number
        isNumber -> "alone"
        isApart -> "off"
        else -> number
    }
}

/** All of them, or only one [piece]. */
private class Bars(
    private val hasIcons: () -> Boolean,
    private val hasEffects: () -> Boolean,
    private val shape: BarLook,
    val piece: Piece?,
) : HudPart(piece?.part ?: "bars", Zone.MIDDLE, 0) {
    override val title get() = piece?.title ?: super.title
    override val kind get() = PartKind.VALUE
    override val hasCard get() = true
    override val comes get() = listOfNotNull(Style.NUMBERS to "full", if (piece == null) null else Style.CARD to "off")
        .toMap<Trait<*>, String>()
    private val side get() = if (card) SIDE else 0
    override val width get() = 2 * side + when (piece) {
        null -> maxOf(narrowest, health.width + mana.width + 2 * GAP + DEFENSE)
        Piece.DEFENSE -> ICON + Minecraft.getInstance().font.width(defense)
        else -> bar.width
    }

    /** Above the hotbar of the game they are as wide as that, in place of the hearts and the food. */
    private val isAtHotbar get() = piece == null && Hud.hasHotbar && !Hud.hasStrip && !isPlaced
    private val narrowest get() = if (isAtHotbar) HOTBAR else 0
    override val height get() = high + 2 * side
    private val high get() = if (shape.number() == "above") LINE + shape.thick else maxOf(LEAST, shape.thick)

    /** Where the bar and the numbers start, from the top. */
    private val line get() = if (shape.number() == "above") LINE else (high - shape.thick) / 2
    private val words get() = if (shape.number() == "above") TEXT else (high - 7) / 2
    override val inStrip get() = piece == null
    override val weight get() = Weight.BIG
    override val visible get() = when (piece) {
        null -> health.amount != null
        Piece.DEFENSE -> defense.isNotEmpty()
        else -> bar.amount != null && !(piece.isNumber && shape.number() == "off")
    }

    private val health = Bar(Icon.HEART, hasIcons, ::healthColor)
    private val mana = Bar(Icon.STAR, hasIcons) { BarText.mana }
    private val bar get() = if (piece == Piece.MANA || piece == Piece.MANA_NUMBER) mana else health
    private val guess = ManaGuess()
    private var defense = ""

    /** The look that the health was written in. */
    private var shown: PartStyle? = null
    private var written = 0
    private var writtenMost: Int? = null
    private val healthCount = Counting { BarText.isSmooth }
    private val manaCount = Counting { BarText.isSmooth }

    private val healthNow = HealthNow()
    val now get() = healthNow.amount
    private var overflow = 0

    /** A warning, as in Skyblocker: the colour of the hearts that the game has then. */
    private fun healthColor(): Int {
        val player = Minecraft.getInstance().player
        return when {
            player == null || !hasEffects() -> BarText.health
            player.hasEffect(MobEffects.WITHER) -> Theme.dark
            player.hasEffect(MobEffects.POISON) -> Theme.defense
            else -> BarText.health
        }
    }

    /** Another island may not say it, and then the old number would stay. */
    fun leave() {
        defense = ""
    }

    /** Takes off what the tool in the hand costs, before Hypixel tells. */
    fun used() {
        val tool = Minecraft.getInstance().player?.mainHandItem ?: return
        guess.click(Ability.cost(tool.lore) ?: return, Dates.now())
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
        val isCounting = guess.amount?.let { manaCount.step(it.now) } == true
        if (guess.isGuess || isCounting) showMana()
        if (player == null) return
        healthNow.tick(player.health, player.maxHealth, Boards.place.island == "The Rift")
        now?.let { healthCount.step(it.now) }
        showHealth()
    }

    private fun showHealth() {
        val new = healthNow.amount
        val now = new?.let { healthCount.value(it.now) } ?: 0
        val most = new?.max?.takeIf { BarText.hasHealthMaximum }
        if (new == health.amount && shown === look && now == written && most == writtenMost) return
        shown = look
        written = now
        writtenMost = most
        val text = look.number(now.toLong())
        health.set(new, if (new == null) "" else most?.let { BarText.write(text, look.number(it.toLong())) } ?: text)
    }

    private fun showMana() {
        val new = guess.amount ?: return
        val sign = if (guess.isGuess && new.now < new.max) "~" else ""
        val over = if (overflow > 0) " +${look.number(overflow.toLong())}" else ""
        val now = look.number(manaCount.value(new.now).toLong())
        mana.set(new, sign + BarText.write(now, look.number(new.max.toLong())) + over, overflow)
    }

    override fun Canvas.draw() {
        if (card) tile(width, height)
        at(side.toFloat(), side.toFloat()) {
            when (piece) {
                null -> bars()
                Piece.DEFENSE -> defense(0)
                else -> with(bar) { draw(0) }
            }
        }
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
            defense(x)
        }
        with(mana) { draw(manaX) }
    }

    private fun Canvas.defense(x: Int) {
        Icon.SHIELD.draw(this, x, words, Theme.green)
        text(defense, x + ICON, words, Theme.green)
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
            return when (shape.number()) {
                "off" -> line
                "alone" -> if (hasIcon()) letters else letters - ICON
                else -> maxOf(line, letters)
            }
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

        /** What is over the maximum is absorption; it is the last part of the line. */
        private fun parts(amount: NowAndMax, color: Int): List<BarLook.Part> {
            val parts = mutableListOf(
                BarLook.Part(trail, ARGB.color(TRAIL, lighter(color))),
                BarLook.Part(filled, color),
            )
            if (amount.now > amount.max) {
                parts += BarLook.Part(1f, Theme.coins)
                parts += BarLook.Part(amount.max / amount.now.toFloat(), color)
            }
            if (beside > 0) parts += BarLook.Part((beside / amount.max.toFloat()).coerceAtMost(1f), lighter(color))
            return parts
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
            shape.draw(this, 0, line, width, parts(amount, color))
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
