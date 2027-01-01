package dev.omega24.geode.module.bars

import dev.omega24.geode.game.ActionBar
import dev.omega24.geode.game.ActionBar.NowAndMax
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
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** What only sometimes says something: each stands here while it does. */
class Extras(
    isWanted: () -> Boolean,
    hasVitality: () -> Boolean,
    private val hasSpeed: () -> Boolean,
    hasRiftTime: () -> Boolean,
    private val health: () -> NowAndMax?,
) : HudPart("extras", Zone.MIDDLE, 1) {
    override val kind get() = PartKind.PASSING

    private class Extra(val icon: Icon, val isWanted: () -> Boolean, val color: () -> Int) {
        var text = ""

        /** How full its bar is; without one there is only the text. */
        var share: Float? = null
        var ticksLeft = 0

        /** So many pictures of an item in place of the sign and the text. */
        var pictures = 0

        fun show(new: String, ticks: Int) {
            if (new != text) text = new
            ticksLeft = ticks
        }
    }

    private val vitality = Extra(Icon.HEART, { isWanted() && hasVitality() }) { Theme.red }
    private val healing = Extra(Icon.HEART, isWanted) { Theme.green }
    private val air = Extra(Icon.BUBBLE, isWanted) { Theme.aqua }
    private val pressure = Extra(Icon.WAVES, isWanted) { Theme.blue }
    private val speed = Extra(Icon.BOLT, isWanted) { Theme.text }
    private val riftTime = Extra(Icon.CLOCK, hasRiftTime) { Theme.purple }
    private val effective = Extra(Icon.HEART, { true }) { Theme.green }
    private val reduction = Extra(Icon.SHIELD, { true }) { Theme.green }
    private val trueDefense = Extra(Icon.SHIELD, { true }) { Theme.text }
    private val change = Extra(Icon.HEART, { true }) { if (isLess) Theme.red else Theme.green }
    private val bones = Extra(Icon.HEART, { true }) { Theme.text }
    private val bone by lazy { ItemStack(Items.BONE) }
    private var isLess = false
    private val numbers = MoreNumbers()

    /** Those of [MORE] that you want, in your order; each word is one. */
    var more = emptyList<String>()
        set(new) {
            field = new
            chosen = new.map {
                when (it) {
                    EFFECTIVE -> effective
                    REDUCTION -> reduction
                    TRUE_DEFENSE -> trueDefense
                    BONES -> bones
                    else -> change
                }
            }
            every = all + chosen
        }
    private var chosen = emptyList<Extra>()
    val hasTrueDefense get() = trueDefense in chosen
    private val all = listOf(riftTime, vitality, healing, air, pressure, speed)
    private var every = all
    private var shown = emptyList<Extra>()
    private var lastSpeed = -1

    override val title get() = "Extra stats"
    override val comes get() = TEXT + (Style.NUMBERS to "full")
    override val height get() = 9
    override val width get() = widest
    override val visible get() = shown.isNotEmpty()
    private var widest = 0

    fun leave() = numbers.leave()

    fun read(bar: ActionBar) {
        numbers.read(bar)
        bar.trueDefense?.let { trueDefense.show(look.number(it.toLong()), BAR_TICKS) }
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
        for (extra in every) if (extra.ticksLeft > 0) extra.ticksLeft--
        if (chosen.isNotEmpty()) health()?.let(::count)
        if (player == null) return
        if (bones in chosen && player.tickCount % BONE_TICKS == 0) {
            bones.pictures = Bones.count(player) ?: 0
            if (bones.pictures > 0) bones.show("", BONE_TICKS + 1)
        }
        if (player.airSupply < player.maxAirSupply) {
            air.show("${(player.airSupply / 20).coerceAtLeast(0)} s", 2)
        }
        // The base is what SkyBlock gives you; running adds to it.
        val now = (player.getAttributeBaseValue(Attributes.MOVEMENT_SPEED) * 1000).roundToInt()
        if (hasSpeed() && now != lastSpeed && lastSpeed >= 0) speed.show("$now", SPEED_TICKS)
        lastSpeed = now
        measure()
    }

    private fun count(health: NowAndMax) {
        numbers.effective(health)?.let { effective.show("${look.number(it)} EHP", 2) }
        numbers.reduction?.let { reduction.show("%.1f%%".format(Locale.ENGLISH, it), 2) }
        numbers.tick(health)?.let {
            isLess = it < 0
            change.show("${if (isLess) "-" else "+"}${look.number(abs(it.toLong()))}", CHANGE_TICKS)
        }
    }

    private fun measure() {
        shown = every.filter { it.ticksLeft > 0 && it.isWanted() }
        widest = shown.sumOf { room(it) + GAP } - GAP
    }

    private fun room(extra: Extra) = if (extra.pictures > 0) {
        extra.pictures * ICON
    } else {
        ICON + Minecraft.getInstance().font.width(extra.text) + barRoom(extra)
    }

    private fun barRoom(extra: Extra) = if (extra.share == null) 0 else NEAR + BAR

    override fun Canvas.draw() {
        var x = 0
        for (extra in shown) {
            repeat(extra.pictures) { at(x + it * ICON.toFloat(), 0f, HALF) { graphics.item(bone, 0, 0) } }
            if (extra.pictures > 0) {
                x += room(extra) + GAP
                continue
            }
            val color = extra.color()
            extra.icon.draw(this, x, 0, color)
            text(extra.text, x + ICON, 0, color)
            val end = x + ICON + font.width(extra.text)
            extra.share?.let { meter(end + NEAR, 3, BAR, it, color) }
            x = end + barRoom(extra) + GAP
        }
    }

    companion object {
        private const val EFFECTIVE = "effective health"
        private const val REDUCTION = "damage reduction"
        private const val TRUE_DEFENSE = "true defense"
        private const val BONES = "skeleton helmet bones"
        val MORE = listOf(EFFECTIVE, REDUCTION, TRUE_DEFENSE, "health change", BONES)
        private const val ICON = 9
        private const val GAP = 8
        private const val NEAR = 2
        private const val BAR = 40

        /** The action bar comes every half second or so, and sometimes without a piece. */
        private const val BAR_TICKS = 40
        private const val SPEED_TICKS = 60
        private const val CHANGE_TICKS = 60
        private const val BONE_TICKS = 10
        private const val HALF = 0.5f
    }
}
