package dev.omega24.geode.module.alerts

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Alert
import dev.omega24.geode.game.Alerts
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Weight
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.WorldRenderTweaks.look
import dev.omega24.geode.game.fuel
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.CardRows
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Trait
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.approach
import dev.omega24.geode.hud.show
import dev.omega24.geode.mixin.MenuSizeAccessor
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import kotlin.math.ceil
import net.minecraft.network.chat.Style as TextStyle

/** The only place where alerts get their look and sound. */
class Main : Module() {
    override val title = "Alerts"
    override val help = "Big: title and sound. Small: card at the top right"

    override fun Scope.start() {
        val sound by switch("sound", "Sound")
        val seconds by setting("seconds", "Shown for", 3, Kind.Number(1..10, unit = " s"))
        val titles by setting("titles", "Hypixel titles", "small", TITLES)
        look(WorldRenderTweaks::titleSize) {
            if (titles == "normal") {
                1f
            } else if (titles == "small") {
                SMALL_TITLE
            } else {
                0f
            }
        }
        val fuel by setting("fuel", "Low drill fuel", Weight.SMALL.word, Weight.KIND)
        val again by setting("wormAgain", "Worms can spawn again", Weight.SMALL.word, Weight.KIND)
        var worm = 0L
        var ticks = 0
        var isLow = false
        GameEvents.tick.listen { game ->
            if (++ticks % 20 != 0) return@listen
            if (worm > 0 && Dates.now() - worm > WORMS) {
                worm = 0
                Alerts.raise("§eWorms can come again", Weight.of(again))
            }
            val left = game.player?.mainHandItem?.fuel ?: return@listen
            if (left < LOW_FUEL && !isLow) Alerts.raise("§eDrill fuel at §c${(left * 100).toInt()}%", Weight.of(fuel))
            isLow = left < LOW_FUEL
        }
        val bite by switch("bite", "Fish bite sound", false)
        bites { bite }
        val orb by setting("orb", "Power orb runs out", Weight.SMALL.word, Weight.KIND)
        orbs { Weight.of(orb) }
        // In the order of the patterns.
        val weights = Triggers.CHAT.associateWith { setting(it.key, it.title, it.weight.word, Weight.KIND) }
        val least by setting("rareFind", "Rare finds from rarity", "epic", RareFinds.LEAST)
        val drops = weights.entries.first { it.key.key == "rareDrop" }.value
        val finds = RareFinds()
        val banner = Banner { seconds * 1000L }
        val notes = Notes { seconds * 1000L }
        Alerts.raised.listen {
            if (it.weight != Weight.BIG) return@listen notes.add(it)
            if (banner.add(it) && sound) Alerts.ding()
        }
        Chats.heard.listen { message ->
            if (message.plain.startsWith("You hear the sound of something approaching")) {
                worm =
                    Dates.now()
            }
            finds.read(message, least).forEach { Alerts.raise(it, Weight.of(drops.value)) }
            for ((trigger, setting) in weights) {
                val weight = Weight.of(setting.value)
                if (weight != Weight.OFF) {
                    trigger.read(message.coded, message.plain)?.let { Alerts.raise(it, weight) }
                }
            }
        }
        show(banner)
        show(notes)
    }
}

private const val SMALL_TITLE = 0.4f

/** 30 seconds, and one until the worm is there. After ScathaMining of NoFrills (GPL-3.0). */
private const val WORMS = 31_000L
private const val LOW_FUEL = 0.1f
private val TITLES = Kind.Choice(listOf("normal", "small", "off"))

/** The big ones: in the middle, well above the crosshair. */
private class Banner(private val lifetime: () -> Long) : HudPart("alerts", Zone.ALERT, 0) {
    override val kind get() = PartKind.CALL
    override val title get() = "Big alerts"
    override val weight get() = Weight.BIG

    private val up = BigLines()
    private val lines get() = if (isLine) up.all.takeLast(1) else up.all

    /** Where an open menu leaves no room it is one line that takes the place of its headline. */
    override val forms get() = if (menu == null) 0 else 1
    private val menu get() = Minecraft.getInstance().gui.screen() as? MenuSizeAccessor
    private val isLine get() = form > 0

    override val width: Int get() {
        val text = ceil(widest * full).toInt()
        return if (isLine) maxOf(text, (menu?.`geode$width`() ?: 0) - 2 * Space.EDGE) else text
    }
    override val height get() = ceil(lines.size * LINE * full).toInt()
    private val widest get() = lines.maxOf { it.width }

    /** Long texts get smaller, so they stay between the cards; all at once, or two drops would have two sizes. */
    private val full get() = minOf(if (isLine) 1f else 2f, Minecraft.getInstance().window.guiScaledWidth / 3f / widest)
    override val visible: Boolean get() {
        val now = Dates.now()
        up.expire(now)
        return up.all.isNotEmpty()
    }

    /** False when the same one is up already. */
    fun add(alert: Alert) = up.add(alert.text, Dates.now() + lifetime())

    override fun Canvas.draw() {
        val full = full
        val high = LINE * full
        if (isLine) spot(0, -2, width, height + 4, Theme.ground)
        // Two of the same kind start at the same place, so the names stand in a column.
        val isColumn = lines.size > 1 && lines.distinctBy { it.kind }.size == 1
        lines.forEachIndexed { i, line ->
            val size = line.size.step(1f, seconds) * full
            val x = if (isColumn) 0f else (width - line.width * size) / 2
            at(x, i * high + high / 2 - 4 * size, size) { text(line.text, 0, 0) }
        }
    }

    private companion object {
        const val LINE = 10
    }
}

/** The small ones: cards at the top right, as on the look board. They slide in and out and make no sound. */
private class Notes(private val lifetime: () -> Long) : HudPart("notes", Zone.NOTES, 2) {
    override val kind get() = PartKind.PASSING
    override val title get() = "Small alerts"
    override val hasCard get() = true
    override val slides get() = true

    /** Its time begins when you see it first: an open menu may leave no room for it. */
    private class Note(val about: String, val since: Long) {
        var end = 0L
        var slide = 1f
        var top = 0f
        var text: Component = Component.empty()
        var rows = emptyList<FormattedCharSequence>()
        val height get() = HEIGHT + maxOf(0, rows.size - 1) * CardRow.LINE
    }

    private val notes = mutableListOf<Note>()

    /** Where the last card ends, and the gap below it. It goes up softly, and with it what stands below this part. */
    private var bottom = 0f

    override val comes get() = mapOf<Trait<*>, String>(Style.WIDE to "100")
    override val width get() = wide(CardRows.CARD) + 12
    override val height get() = ceil(bottom).toInt() - GAP
    override val visible: Boolean get() {
        val now = Dates.now()
        notes.removeIf { if (it.end == 0L) now - it.since > OLD else it.end < now && it.slide > 0.98f }
        if (notes.isEmpty() && bottom < GAP + 1) bottom = 0f
        return bottom > 0
    }

    fun add(alert: Alert) {
        val text = Theme.paint(alert.text)
        // The same again keeps its card longer.
        val note = notes.firstOrNull { it.about == alert.about } ?: Note(alert.about, Dates.now()).also { notes += it }
        note.end = 0
        note.text = text
        note.rows = if (alert.isWhole) rows(text) else emptyList()
        if (notes.size > MOST) notes.removeFirst()
        bottom = maxOf(bottom, notes.sumOf { it.height + GAP }.toFloat())
    }

    /** Up it glides, but down it goes at once: there is a new card, which needs the room. */
    private fun Canvas.glide(from: Float, to: Int) = maxOf(to.toFloat(), approach(from, to.toFloat(), seconds, 12f))

    /** What has no room in the last row is cut there. */
    private fun rows(text: Component): List<FormattedCharSequence> {
        val font = Minecraft.getInstance().font
        val all = font.split(text, width - 12)
        if (all.size <= ROWS) return all
        val cut = FormattedCharSequence.composite(all[ROWS - 1], FormattedCharSequence.forward("..", TextStyle.EMPTY))
        return all.take(ROWS - 1) + cut
    }

    override fun Canvas.draw() {
        val now = Dates.now()
        var y = 0
        var free = 0f
        for (note in notes) {
            note.top = maxOf(free, glide(note.top, y))
            free = note.top + note.height + GAP
            if (note.end == 0L) note.end = now + lifetime()
            note.slide = approach(note.slide, if (note.end < now) 1f else 0f, seconds, 12f)
            at(note.slide * (width + 8), note.top) {
                if (card) tile(width, note.height)
                note.rows.forEachIndexed { i, row -> text(row, 6, (HEIGHT - 8) / 2 + i * CardRow.LINE) }
                val size = minOf(1f, (width - 12f) / font.width(note.text))
                if (note.rows.isEmpty()) at(6f, (HEIGHT - 8 * size) / 2, size) { text(note.text, 0, 0) }
            }
            y += note.height + GAP
        }
        bottom = maxOf(free, glide(bottom, y))
    }

    private companion object {
        const val HEIGHT = 18
        const val GAP = Space.NEAR + 1
        const val MOST = 4
        const val ROWS = 4

        /** After a minute in which it had no room it is no news any more. */
        const val OLD = 60_000L
    }
}
