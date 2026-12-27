package dev.omega24.geode.module.bars

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.ActionBar
import dev.omega24.geode.game.ActionBar.Amount
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.ManaGuess
import dev.omega24.geode.game.Skills
import dev.omega24.geode.game.Stats
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Icon
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.approach
import dev.omega24.geode.hud.darker
import dev.omega24.geode.hud.hide
import dev.omega24.geode.hud.lighter
import dev.omega24.geode.hud.show
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.util.ARGB
import net.minecraft.world.entity.ai.attributes.Attributes
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** Health, defense and mana inside the strip, with the skill XP that you just got. */
class Main : Module() {
    override val page = Page.HUD
    override val title = "Health, mana, skill"
    override val help = "Health and mana bars, defense, and a bar for the skill you just used"

    override fun Scope.start() {
        Stats.ownBars(this)
        hide(
            VanillaHudElements.HEALTH_BAR,
            VanillaHudElements.ARMOR_BAR,
            VanillaHudElements.FOOD_BAR,
            VanillaHudElements.AIR_BAR,
            // They would lie under the bars when the strip is off.
            VanillaHudElements.INFO_BAR,
            VanillaHudElements.INFO_BAR_FOREGROUND,
            VanillaHudElements.EXPERIENCE_LEVEL,
        )
        val bars = Bars()
        val skill = SkillGain()
        val wantsExtras by switch("extras", "Vitality, air, pressure and speed, when they matter")
        val extras = Extras { wantsExtras }
        Stats.actionBarChanged.listen {
            bars.read(it)
            skill.read(it)
            extras.read(it)
        }
        Incoming.tick.listen {
            bars.tick(it.player)
            skill.tick()
            extras.tick(it.player)
        }
        show(bars)
        show(skill)
        show(extras)
    }
}

private class Bars : HudPart("bars", Zone.MIDDLE, 0) {
    override val width get() = 2 * BAR + 2 * GAP + DEFENSE
    override val height get() = HEIGHT
    override val inStrip get() = true
    override val visible get() = health.amount != null

    private val health = Bar(Icon.HEART) { Theme.health }
    private val mana = Bar(Icon.DROP) { Theme.mana }
    private val guess = ManaGuess()
    private var defense = ""

    // What Hypixel said last, and the health that the game had then.
    private var said: Amount? = null
    private var saidAt = 0f

    fun read(bar: ActionBar) {
        bar.health?.let {
            said = it
            saidAt = Minecraft.getInstance().player?.health ?: 0f
            showHealth(it)
        }
        guess.read(bar, System.currentTimeMillis())
        showMana()
        bar.defense?.let { defense = "%,d".format(it) }
    }

    /** The action bar comes twice a second at best, and not always with everything. */
    fun tick(player: LocalPlayer?) {
        guess.tick(System.currentTimeMillis())
        if (guess.isGuess) showMana()
        val said = said ?: return
        if (player == null || player.maxHealth <= 0) return
        val change = (player.health - saidAt) / player.maxHealth * said.max
        showHealth(said.copy(now = (said.now + change).roundToInt().coerceAtLeast(0)))
    }

    private fun showHealth(new: Amount) {
        if (new != health.amount) health.set(new, "%,d".format(new.now))
    }

    private fun showMana() {
        val new = guess.amount ?: return
        val sign = if (guess.isGuess && new.now < new.max) "~" else ""
        mana.set(new, "$sign%,d/%,d".format(new.now, new.max))
    }

    override fun Canvas.draw() {
        with(health) { draw(0) }
        if (defense.isNotEmpty()) {
            // A plain number: defense is never "half full".
            val x = BAR + GAP + (DEFENSE - 9 - font.width(defense)) / 2
            Icon.SHIELD.draw(this, x, 2, Theme.green)
            text(defense, x + 9, 2, Theme.green)
        }
        with(mana) { draw(BAR + 2 * GAP + DEFENSE) }
    }

    private class Bar(private val icon: Icon, private val color: () -> Int) {
        var amount: Amount? = null
            private set
        private var text = ""
        private var filled = -1f

        /** Runs behind the bar, so a hit stays visible for a moment. */
        private var trail = 0f

        fun set(new: Amount, text: String) {
            amount = new
            this.text = text
        }

        fun Canvas.draw(x: Int) = at(x.toFloat(), 0f) {
            val amount = amount ?: return@at
            if (filled < 0) filled = amount.share
            filled = approach(filled, amount.share, seconds, 14f)
            trail = if (trail < filled) filled else approach(trail, filled, seconds, 3f)
            tile(BAR, HEIGHT, Theme.bar, Theme.barEdge, cut = 1)
            val inside = BAR - 2
            val end = (inside * filled).toInt()
            val color = color()
            fill(1 + end, 1, (inside * trail).toInt() - end, INSIDE_HEIGHT, ARGB.color(TRAIL, lighter(color)))
            shaded(1, end, color)
            // What is over the maximum is absorption; it is the last part of the bar.
            val extra = if (amount.now > amount.max) inside * (amount.now - amount.max) / amount.now else 0
            shaded(1 + end - extra, extra, Theme.coins)
            if (amount.share < LOW) {
                val beat = (sin(System.currentTimeMillis() % BEAT * 2 * PI / BEAT) + 1) / 2
                fill(1, 1, inside, INSIDE_HEIGHT, ARGB.color((beat * 70).toInt(), lighter(color)))
            }
            icon.draw(this, 3, 2, lighter(color))
            text(text, (BAR + 8 - font.width(text)) / 2, 2)
        }

        private fun Canvas.shaded(x: Int, width: Int, color: Int) {
            if (width <= 0) return
            fill(x, 1, width, 1, lighter(color))
            fill(x, 2, width, 4, color)
            fill(x, 6, width, INSIDE_HEIGHT - 5, darker(color))
        }
    }

    private companion object {
        const val BAR = 68
        const val DEFENSE = 32
        const val GAP = 3
        const val HEIGHT = 12
        const val INSIDE_HEIGHT = 10
        const val TRAIL = 150
        const val LOW = 0.3f
        const val BEAT = 900L
    }
}

/** What only sometimes says something: each stands here while it does. */
private class Extras(private val isWanted: () -> Boolean) : HudPart("extras", Zone.MIDDLE, 1) {
    private class Extra(val icon: Icon, val color: () -> Int) {
        var text = ""
        var ticksLeft = 0

        fun show(new: String, ticks: Int) {
            if (new != text) text = new
            ticksLeft = ticks
        }
    }

    private val vitality = Extra(Icon.HEART) { Theme.red }
    private val air = Extra(Icon.BUBBLE) { Theme.aqua }
    private val pressure = Extra(Icon.WAVES) { Theme.blue }
    private val speed = Extra(Icon.BOLT) { Theme.text }
    private val all = listOf(vitality, air, pressure, speed)
    private var lastSpeed = -1

    override val title get() = "Vitality, air, pressure, speed"
    override val height get() = 9
    override val width get() = widest
    override val visible get() = isWanted() && all.any { it.ticksLeft > 0 }
    private var widest = 0

    fun read(bar: ActionBar) {
        bar.vitality?.let { vitality.show("%,d/%,d".format(it.now, it.max), BAR_TICKS) }
        bar.pressure?.let { pressure.show("$it%", BAR_TICKS) }
    }

    fun tick(player: LocalPlayer?) {
        for (extra in all) if (extra.ticksLeft > 0) extra.ticksLeft--
        if (player == null) return
        if (player.airSupply < player.maxAirSupply) {
            air.show("${(player.airSupply / 20).coerceAtLeast(0)} s", 2)
        }
        // The base is what SkyBlock gives you; running adds to it.
        val now = (player.getAttributeBaseValue(Attributes.MOVEMENT_SPEED) * 1000).roundToInt()
        if (now != lastSpeed && lastSpeed >= 0) speed.show("$now", SPEED_TICKS)
        lastSpeed = now
        val font = Minecraft.getInstance().font
        widest = all.sumOf { if (it.ticksLeft > 0) ICON + font.width(it.text) + GAP else 0 } - GAP
    }

    override fun Canvas.draw() {
        var x = 0
        for (extra in all) {
            if (extra.ticksLeft <= 0) continue
            val color = extra.color()
            extra.icon.draw(this, x, 0, color)
            text(extra.text, x + ICON, 0, color)
            x += ICON + font.width(extra.text) + GAP
        }
    }

    private companion object {
        const val ICON = 9
        const val GAP = 8

        /** The action bar comes every half second or so, and sometimes without a piece. */
        const val BAR_TICKS = 40
        const val SPEED_TICKS = 60
    }
}

/** The skill you just used: its level, what you got, and how far the level is. */
private class SkillGain : HudPart("skill", Zone.MIDDLE, 2) {
    private var label = Theme.paint("")
    private var gain = ""
    private var share = 0f
    private var filled = 0f
    private var ticksLeft = 0

    override val visible get() = ticksLeft > 0
    override val height get() = 13
    override val width get() = 116

    fun read(bar: ActionBar) {
        val skill = bar.skill ?: return
        val level = Skills.read(skill, Stats.tab.skillLevel(skill.name))
        Skills.keep(skill.name)
        // Pink for a level that Hypixel does not give you, because the skill ends before it.
        val number = level?.let { " ${if (it.over) "§d" else "§f"}${it.level}" }.orEmpty()
        val new = Theme.paint("§7${skill.name}$number")
        if (new != label) filled = 0f
        label = new
        gain = "+${skill.gain}"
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
