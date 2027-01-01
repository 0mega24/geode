package dev.omega24.geode.module.strip

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.SidebarLine
import dev.omega24.geode.game.SidebarLine.SidebarLineKind
import dev.omega24.geode.game.Sidebars
import dev.omega24.geode.game.SkyClock
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Icon
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Trait
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.approach
import dev.omega24.geode.hud.clip
import dev.omega24.geode.hud.hide
import dev.omega24.geode.hud.short
import dev.omega24.geode.hud.show
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component

/** Purse, bits or gems, area, date and time along the bottom edge, with your experience on top of it. */
class Main : Module() {
    override val title = "Status bar"
    override val onByDefault = false

    override fun Scope.start() {
        Sidebars
            .own(
                this,
                SidebarLineKind.PURSE,
                SidebarLineKind.BITS,
                SidebarLineKind.AREA,
                SidebarLineKind.DATE,
                SidebarLineKind.TIME,
            )
        hide(
            VanillaHudElements.INFO_BAR,
            VanillaHudElements.INFO_BAR_FOREGROUND,
            VanillaHudElements.EXPERIENCE_LEVEL,
        )
        val strip = Strip()
        strip.read(ScreenTextReader.sidebar)
        ScreenTextReader.sidebarRead.listen(strip::read)
        Theme.changed.listen {
            strip.read(ScreenTextReader.sidebar)
            strip.gems = ScreenTextReader.tab.info("Gems")
        }
        // Searching the tab list takes too long for every frame.
        strip.gems = ScreenTextReader.tab.info("Gems")
        ScreenTextReader.tabRead.listen { strip.gems = ScreenTextReader.tab.info("Gems") }
        show(strip)
        show(Experience())
    }
}

/** In a narrow window the date gives way to the place, and a long place is cut. */
private class Strip : HudPart("strip", Zone.STRIP, 0) {
    override val kind get() = PartKind.VALUE
    override val width get() = 0
    override val height get() = Hud.STRIP_HEIGHT
    override val hasCard get() = true
    override val comes get() = mapOf<Trait<*>, String>(
        Style.NUMBERS to "full",
        Style.CLOCK to "12 h",
        Style.MINUTES to "every ten",
    )

    override val visible get() = purse.isNotEmpty() || time.isNotEmpty()

    override var gapStart = 0
        private set
    override var gapEnd = 0
        private set

    var gems = ""
        set(value) {
            field = look.numbers(value)
        }
    private var purse = ""
    private var bits = ""
    private var area: Component = Component.empty()
    private var date = ""
    private var time = ""
    private var clock = ""
    private var minute = -1
    private var experience = 0f

    fun read(lines: List<SidebarLine>) {
        fun value(kind: SidebarLineKind) = lines.firstOrNull { it.kind == kind }?.value.orEmpty()
        purse = look.numbers(ScreenTextReader.purse.orEmpty())
        bits = look.numbers(ScreenTextReader.bits.orEmpty())
        // The area keeps the colour that Hypixel gives it.
        area = Theme.paint(
            lines
                .firstOrNull { it.kind == SidebarLineKind.AREA }
                ?.text
                ?.trim()
                ?.replace(SIGN, "")
                .orEmpty(),
        )
        date = value(SidebarLineKind.DATE)
        time = value(SidebarLineKind.TIME)
        clock = look.clock(if (look.hasEachMinute) SkyClock.exact(time) else time)
    }

    override fun Canvas.draw() {
        val right = graphics.guiWidth()
        if (card) fill(0, 0, right, height, look.fill(Theme.strip))
        if (!Hud.hasLevel) experience(right)
        var x = SIDE
        if (purse.isNotEmpty()) {
            Icon.COIN.draw(this, x, TOP, Theme.coins)
            text(purse, x + ICON, TOP, Theme.coins)
            x += ICON + room(purse, MOST_COINS) + APART
        }
        x += currency(x)
        val end = time(right)
        val place = font.short(area, end - x)
        text(place, x, TOP)
        gapStart = x + font.width(place) + APART
        val hasDate = date.isNotEmpty() && gapStart + font.width(date) <= end - 4
        if (hasDate) textRight(date, end, TOP)
        gapEnd = if (hasDate) end - font.width(date) - APART else end
    }

    /** As much as the largest usual number needs, so what stands behind it stays where it is while it grows. */
    private fun Canvas.room(value: String, most: String) = maxOf(font.width(value), font.width(look.numbers(most)))

    /** Sun or moon and the clock at the right end; returns where the rest has to end. */
    private fun Canvas.time(right: Int): Int {
        if (time.isEmpty()) return right - SIDE
        if (look.hasEachMinute && SkyClock.minute() != minute) {
            minute = SkyClock.minute()
            clock = look.clock(SkyClock.exact(time, minute))
        }
        val night = if (time.endsWith("pm")) hour() in 7..11 else hour() < 6 || hour() == 12
        val sign = if (night) Icon.MOON else Icon.SUN
        sign.draw(this, right - SIDE - 8, TOP, if (night) Theme.aqua else Theme.title)
        val timeX = right - SIDE - 12 - font.width(clock)
        text(clock, timeX, TOP, Theme.quiet)
        return timeX - 4
    }

    /** Bits for three quarters of the time and gems for the rest, one rolls the other away. Returns the width. */
    private fun Canvas.currency(x: Int): Int {
        if (bits.isEmpty() && gems.isEmpty()) return 0
        // Both get the room of the wider one, so the area behind them stays where it is.
        val room = ICON + maxOf(room(bits, MOST_BITS), font.width(gems))
        val now = Dates.now() % CYCLE
        val roll = when {
            gems.isEmpty() -> 0f
            bits.isEmpty() -> 1f
            now < BITS_TIME -> 1 - ease(now / ROLL * look.speed)
            else -> ease((now - BITS_TIME) / ROLL * look.speed)
        }
        // It ends in the gap: in a smaller picture of the HUD the edge is rounded down, and would cut the last digit.
        val step = height - LINE_HEIGHT
        graphics.clip(ScreenRectangle(x, LINE_HEIGHT, room + APART, step)) {
            if (roll < 1) currency(Icon.BITS, bits, Theme.aqua, x, TOP - (step * roll).toInt())
            if (roll > 0) currency(Icon.GEM, gems, Theme.green, x, TOP + (step * (1 - roll)).toInt())
        }
        return room + APART
    }

    private fun Canvas.currency(icon: Icon, value: String, color: Int, x: Int, y: Int) {
        icon.draw(this, x, y, color)
        text(value, x + ICON, y, color)
    }

    private fun ease(share: Float): Float {
        val left = 1 - share.coerceIn(0f, 1f)
        return 1 - left * left * left
    }

    private fun Canvas.experience(width: Int) {
        val player = Minecraft.getInstance().player ?: return
        experience = approach(experience, player.experienceProgress, seconds, 6f)
        fill(0, 0, width, LINE_HEIGHT, Theme.meter)
        at(0f, 0f, 1f / guiScale) {
            fill(0, 0, (width * guiScale * experience).toInt(), LINE_HEIGHT * guiScale, Theme.experience)
        }
    }

    private fun hour() = time.substringBefore(':').toIntOrNull() ?: 0

    private companion object {
        const val MOST_COINS = "999,999,999"
        const val MOST_BITS = "999,999"
        const val SIDE = 7
        const val TOP = 6
        const val APART = 10

        /** A sign is 7 wide. */
        const val ICON = 7 + Space.APART
        const val LINE_HEIGHT = 2
        const val CYCLE = 12_000L
        const val BITS_TIME = 9_000L
        const val ROLL = 450f
        val SIGN = Regex("""(?:§.)*[\uE067\uE020⏣ф] ?""")
    }
}

/** The level number, in the middle just above its line. */
private class Experience : HudPart("experience", Zone.MIDDLE, 1) {
    override val kind get() = PartKind.VALUE
    private val level get() = Minecraft.getInstance().player?.experienceLevel ?: 0
    override val visible get() = level > 0 && !Hud.hasLevel
    override val width get() = 60
    override val height get() = 8

    override fun Canvas.draw() {
        val text = level.toString()
        text(text, (width - font.width(text)) / 2, 0, Theme.experience)
    }
}
