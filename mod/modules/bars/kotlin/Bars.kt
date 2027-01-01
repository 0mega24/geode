package dev.omega24.geode.module.bars

import dev.omega24.geode.core.Dates
import dev.omega24.geode.game.Ability
import dev.omega24.geode.game.ActionBar
import dev.omega24.geode.game.ActionBar.NowAndMax
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.ManaGuess
import dev.omega24.geode.game.Weight
import dev.omega24.geode.game.lore
import dev.omega24.geode.hud.BarText
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Icon
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.PartStyle
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Trait
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.approach
import dev.omega24.geode.hud.lighter
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.util.ARGB
import net.minecraft.world.effect.MobEffects
import kotlin.math.PI
import kotlin.math.sin

/** What of the bars can have a place of its own. [part] is the name of it in the settings. */
enum class Piece(val part: String, val title: String) {
    HEALTH("health", "Health"),
    HEALTH_NUMBER("healthNumber", "Health number"),
    DEFENSE("defense", "Defense"),
    MANA("mana", "Mana"),
    MANA_NUMBER("manaNumber", "Mana number"),
    PANEL("panel", "Health and mana panel"),
    ;

    val isNumber get() = this == HEALTH_NUMBER || this == MANA_NUMBER

    /** Whether it is there when you keep so much together. */
    fun isIn(kept: String) = when (kept) {
        ALL -> false
        IN_PANEL -> this == PANEL
        NUMBERED -> this != PANEL && !isNumber
        else -> this != PANEL
    }

    /** Where the number stands when you chose [number], and [isApart] from its bar or not. */
    fun number(number: String, isApart: Boolean) = when {
        number == "off" -> number
        isNumber -> "alone"
        isApart -> "off"
        else -> number
    }

    companion object {
        const val ALL = "all"
        const val IN_PANEL = "panel"
        const val NUMBERED = "bar and number"
        const val NOTHING = "nothing"
        val KEPT = listOf(ALL, IN_PANEL, NUMBERED, NOTHING)
    }
}

/** All of them, or only one [piece]. */
class Bars(
    hasIcons: () -> Boolean,
    private val hasEffects: () -> Boolean,
    private val shape: BarLook,
    val piece: Piece?,
) : HudPart(piece?.part ?: "bars", Zone.MIDDLE, 0) {
    override val title get() = piece?.title ?: super.title
    override val kind get() = PartKind.VALUE
    override val hasCard get() = true
    override val comes get() = listOfNotNull(
        Style.NUMBERS to "full",
        (Style.CARD to "off").takeIf { piece != null && !isPanel },
    ).toMap<Trait<*>, String>()
    private val isPanel get() = piece == Piece.PANEL
    private val side get() = if (card) SIDE else 0
    override val width get() = 2 * side + when {
        piece == null -> maxOf(narrowest, health.width + mana.width + 2 * GAP + DEFENSE)
        piece == Piece.DEFENSE -> defenseWide
        else -> bar.width
    }

    /** Above the hotbar of the game they are as wide as that, in place of the hearts and the food. */
    private val isAtHotbar get() = piece == null && Hud.hasHotbar && !Hud.hasStrip && !isPlaced
    private val narrowest get() = if (isAtHotbar) HOTBAR else 0
    override val height get() = 2 * side + if (isPanel) panelHigh else high
    private val high get() = if (shape.number() == "above") LINE + shape.thick else maxOf(LEAST, shape.thick)

    /** Where the bar and the numbers start, from the top. */
    private val line get() = if (shape.number() == "above") LINE else (high - shape.thick) / 2
    private val words get() = if (shape.number() == "above") TEXT else (high - 7) / 2
    override val inStrip get() = piece == null
    override val saysLevel get() = isPanel
    override val weight get() = Weight.BIG
    override val visible get() = when {
        piece == null -> health.amount != null
        piece == Piece.DEFENSE -> defense.isNotEmpty()
        else -> bar.amount != null && !(piece.isNumber && shape.number() == "off")
    }

    private val health = Bar(Icon.HEART, hasIcons, color = ::healthColor)
    private val mana = Bar(Icon.STAR, hasIcons) { BarText.mana }
    private val vitality = Bar(Icon.HEART, { true }, isWarning = false) { Theme.purple }
    private val level = Bar(Icon.BITS, hasIcons, isWarning = false) { Theme.experience }

    /** What the panel has below each other; one without an amount is not there. */
    private val rows = listOf(health, vitality, mana, level)
    private var vitalityTicks = 0
    private var absorption = ""
        set(new) {
            if (new == field) return
            field = new
            absorptionWide = wide(new)
        }
    private var absorptionWide = 0
    private val hasTop get() = defense.isNotEmpty() || absorption.isNotEmpty()
    private val panelHigh get() = rows.count { it.amount != null } * (high + Space.APART) - Space.APART +
        if (hasTop) TOP else 0
    private val panelWide get() = maxOf(
        shape.width(),
        rows.maxOf { it.letters },
        defenseWide + GAP + absorptionWide,
    )
    private val bar get() = if (piece == Piece.MANA || piece == Piece.MANA_NUMBER) mana else health
    private val guess = ManaGuess()
    private var defense = ""
        set(new) {
            field = new
            defenseWide = wide(new)
        }
    private var defenseWide = 0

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
        bar.vitality?.let {
            vitality.set(it, BarText.write(look.number(it.now.toLong()), look.number(it.max.toLong())))
            vitalityTicks = VITALITY_TICKS
        }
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
        if (isPanel) tickPanel(player)
    }

    private fun tickPanel(player: LocalPlayer) {
        if (vitalityTicks > 0 && --vitalityTicks == 0) vitality.set(null, "")
        val over = now?.let { it.now - it.max } ?: 0
        absorption = if (over > 0) "+${look.number(over.toLong())}" else ""
        level.set(NowAndMax((player.experienceProgress * FINE).toInt(), FINE), player.experienceLevel.toString())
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
            when {
                piece == null -> bars()
                isPanel -> panel()
                piece == Piece.DEFENSE -> defense(0, words)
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
            defense(x, words)
        }
        with(mana) { draw(manaX) }
    }

    private fun Canvas.defense(x: Int, y: Int) {
        Icon.SHIELD.draw(this, x, y, Theme.green)
        text(defense, x + ICON, y, Theme.green)
    }

    /** Defense and absorption in a line, and the bars below it. */
    private fun Canvas.panel() {
        if (defense.isNotEmpty()) defense(0, 0)
        if (absorption.isNotEmpty()) {
            val x = panelWide - absorptionWide
            Icon.HEART.draw(this, x, 0, Theme.coins)
            text(absorption, x + ICON, 0, Theme.coins)
        }
        var y = if (hasTop) TOP else 0
        for (row in rows) {
            if (row.amount == null) continue
            at(0f, y.toFloat()) { with(row) { draw(0) } }
            y += high + Space.APART
        }
    }

    /** A text with its sign; nothing for none. */
    private fun wide(text: String) = if (text.isEmpty()) 0 else ICON + Minecraft.getInstance().font.width(text)

    private inner class Bar(
        private val icon: Icon,
        private val hasIcon: () -> Boolean,
        private val isWarning: Boolean = true,
        private val color: () -> Int,
    ) {
        var amount: NowAndMax? = null
            private set
        private var text = ""
        private var filled = -1f

        var letters = 0
            private set

        /** Large numbers need more than the usual room. */
        val width: Int get() {
            if (isPanel) return panelWide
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
            val beat = if (amount.share >= LOW || !isWarning) 0f else (sin(turn) + 1).toFloat() / 2
            val shade = ARGB.srgbLerp(beat, Theme.letters(color), Theme.text)
            shape.draw(this, 0, line, width, parts(amount, color))
            if (shape.number() != "off") number(shade, beat > 0)
        }

        private fun Canvas.number(shade: Int, isLow: Boolean) {
            val from = if (hasIcon()) ICON else 0
            if (hasIcon()) {
                icon.draw(this, if (shape.isInside) 2 else 0, words, if (shape.isInside) Theme.text else shade)
            }
            if (shape.isInside) {
                // White on the colour of the bar; low health still beats.
                text(text, from + (width - from - font.width(text)) / 2, words, if (isLow) shade else Theme.text)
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

        /** From the line of the panel to its first bar. */
        const val TOP = 11

        /** As long as in [Extras]. */
        const val VITALITY_TICKS = 40
        const val FINE = 10_000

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
