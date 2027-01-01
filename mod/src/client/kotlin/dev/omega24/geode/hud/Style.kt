package dev.omega24.geode.hud

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Setting
import dev.omega24.geode.core.Settings
import dev.omega24.geode.core.grouped
import dev.omega24.geode.core.log
import dev.omega24.geode.game.Boards
import dev.omega24.geode.hud.Style.CARD
import dev.omega24.geode.hud.Style.CLOCK
import dev.omega24.geode.hud.Style.CORNERS
import dev.omega24.geode.hud.Style.EDGE
import dev.omega24.geode.hud.Style.FADE
import dev.omega24.geode.hud.Style.GROUND
import dev.omega24.geode.hud.Style.HAND
import dev.omega24.geode.hud.Style.INK
import dev.omega24.geode.hud.Style.MINUTES
import dev.omega24.geode.hud.Style.MOTION
import dev.omega24.geode.hud.Style.NUMBERS
import dev.omega24.geode.hud.Style.SHADOW
import dev.omega24.geode.hud.Style.SIZE
import dev.omega24.geode.hud.Style.SOLID
import dev.omega24.geode.hud.Style.TALL
import dev.omega24.geode.hud.Style.VALUES
import dev.omega24.geode.hud.Style.WIDE
import net.minecraft.util.ARGB
import java.util.Locale
import dev.omega24.geode.game.short as shortNumber

/** The three steps of space; no other gap is free to choose. */
object Space {
    /** Between fields and between rows. */
    const val NEAR = 2

    /** Between groups and between parts. */
    const val APART = 4

    /** From the edge of a card to what is in it. */
    const val EDGE = 7
}

/** One thing that belongs to the look of all that Geode draws. [shipped] is what it is when nobody says anything. */
class Trait<T : Any>(val id: String, val title: String, val kind: Kind<T>, val shipped: () -> T)

/** One step of the order: what it says about a [Trait] with this id, or null when it leaves that to the step below. */
fun interface StyleLevel {
    fun says(id: String): String?
}

/**
 * How everything looks, and who says so. The last one wins: as Geode comes, the theme, everywhere, the kind of part,
 * this part, this part on this island. Each keeps only what it has different.
 */
object Style {
    private const val ONE_COLOR = "one color"

    /** Where a value stands in a row of a card. */
    private const val EDGE_WORD = "at the edge"
    const val BESIDE = "behind the name"
    const val BEFORE = "before the name"

    val SIZE = Trait("size", "Size", Kind.Choice(listOf("small", "normal", "large"))) { "normal" }
    val CARD = Trait("card", "Card behind it", Kind.Switch) { true }
    val SOLID = Trait("solid", "How solid the card is", Kind.Number(0..100, 5, "%")) { 100 }
    val EDGE = Trait("edge", "Thin edge", Kind.Switch) { true }
    val FADE = Trait("fade", "Border fades to", Kind.Choice(listOf(ONE_COLOR) + Theme.names)) { ONE_COLOR }
    val CORNERS = Trait("corners", "Round corners", Kind.Number(0..3)) { 3 }
    val SHADOW = Trait("shadow", "Text shadow", Kind.Switch) { Theme.hasShadow }
    val NUMBERS = Trait("numbers", "Numbers", Kind.Choice(listOf("full", "short"))) { "full" }
    val CLOCK = Trait("hours", "Clock", Kind.Choice(listOf("24 h", "12 h"))) { "24 h" }
    val MINUTES = Trait("minutes", "SkyBlock minutes", Kind.Choice(listOf("every ten", "each"))) { "every ten" }
    val VALUES = Trait("values", "Values in lists", Kind.Choice(listOf(EDGE_WORD, BESIDE, BEFORE))) { EDGE_WORD }
    val MOTION = Trait("motion", "Movement", Kind.Choice(listOf("off", "fast", "normal", "slow"))) { "normal" }
    val GROUND =
        Trait("ground", "Card color", Kind.Tint(Theme.names) { ARGB.opaque(Theme.card) }) { Kind.Tint.OF_THEME }
    val INK = Trait("ink", "Text color", Kind.Tint(Theme.names) { Theme.text }) { Kind.Tint.OF_THEME }

    /** All lists have these two, and of the other kinds only some parts. */
    val WIDE = Trait("wide", "Width", Kind.Number(60..200, 10, "%")) { 100 }
    val TALL = Trait("tall", "Line height", Kind.Number(80..200, 10, "%")) { 100 }

    private val BEHIND_CHAT = Trait("behindChat", "Hide behind chat", Kind.Switch) { false }
    private val BEHIND_TAB = Trait("behindTab", "Hide behind tab list", Kind.Switch) { false }
    private val BEHIND_DEBUG = Trait("behindF3", "Hide behind F3", Kind.Switch) { false }

    /** What can be open in front of a part, each with its word in the Move HUD screen. */
    val BEHIND = mapOf(BEHIND_CHAT to "Chat", BEHIND_TAB to "Tab list", BEHIND_DEBUG to "F3")

    /** Names with commas between, or [Behind.ANY]. */
    val HAND = Trait("hand", "Only with item in hand", Kind.Text) { Behind.ANY }

    /** All that says when a part is away. */
    internal val AWAY = BEHIND.keys + HAND

    /** Only parts have these, and kinds of them. What counts for all of the HUD and for menus is the theme. */
    private val OWN = listOf(GROUND, INK, WIDE, TALL, HAND)
    val ALL = listOf(SIZE, CARD) + OWN +
        listOf(SOLID, EDGE, FADE, CORNERS, SHADOW, NUMBERS, CLOCK, MINUTES, VALUES, MOTION) + BEHIND.keys

    /** What only some parts have. One that has it says so in [HudPart.comes]. */
    private val SOME = listOf(NUMBERS, CLOCK, MINUTES, VALUES, WIDE, TALL)

    /** Those that make a difference for a part that [comes] this way. */
    fun of(comes: Map<Trait<*>, String>) = ALL.filter { it !in SOME || it in comes }

    /** Goes up when any step of the order says something new. */
    var version = 0
        private set

    private var everywhere: StyleLevel = NOTHING
    private val kinds = HashMap<PartKind, StyleLevel>()
    private val theme = StyleLevel { Theme.look(it) }

    /** Menus have a level of their own, as a kind of part has. */
    private var menus: StyleLevel = NOTHING
    private val menuLook = Looks(mapOf(SOLID to "65")) { listOf(menus, everywhere, theme) }
    val menu: PartStyle get() = menuLook.now()

    /** The steps below a part, the one that counts most first. */
    fun below(kind: PartKind) = listOf(kinds[kind] ?: NOTHING, everywhere, theme)

    /** The look has changed, so text that was made with it has to be made again. */
    fun changed() {
        version++
        Hud.changed()
        Theme.changed.send(Unit)
    }

    /** The other steps can change without a setting of ours: the theme, the file, and the island. */
    fun watch(core: Scope, settings: Settings) = with(core) {
        Theme.changed.listen { version++ }
        settings.loaded.listen { changed() }
        Boards.placeChanged.listen { if (settings.hasIslands) changed() }
    }

    /** What counts everywhere and for each kind of part. The rows stand on the page of the module that asks for it. */
    fun start(scope: Scope, settings: Settings) {
        val all = Looks(emptyMap()) { listOf(everywhere, theme) }
        val own = (ALL - OWN).map { it.setting(scope, settings, scope.name, "", all) }
        own.forEach { it.group = "Everywhere" }
        everywhere = level(own, "")
        for (kind in PartKind.entries) {
            val word = kind.name.lowercase()
            val looks = Looks(emptyMap()) { below(kind) }
            val rows = (if (kind == PartKind.LIST) ALL else ALL - WIDE - TALL)
                .map { it.setting(scope, settings, scope.name, word, looks) }
            kinds[kind] = level(rows, word)
            fold(scope, settings, "${scope.name}.${word}Looks", kind.title, rows).group = "By kind"
        }
        version++
        scope.onStop {
            everywhere = NOTHING
            kinds.clear()
            changed()
        }
    }

    /** What menus have different. */
    fun menus(scope: Scope, settings: Settings) {
        val rows =
            (of(emptyMap()) - SIZE - OWN - BEHIND.keys).map { it.setting(scope, settings, scope.name, "", menuLook) }
        menus = level(rows, "")
        fold(scope, settings, "${scope.name}.looks", "Look", rows)
        version++
        scope.onStop {
            menus = NOTHING
            changed()
        }
    }

    /** One row for [rows]. */
    internal fun fold(
        scope: Scope,
        settings: Settings,
        key: String,
        title: String,
        rows: List<Setting<*>>,
        on: ((String) -> List<Setting<*>>)? = null,
    ): Setting<String> {
        rows.forEach { it.isFolded = true }
        return settings.add(key, title, "", Kind.Fold(rows, on)).also { scope.onStop(it::forget) }
    }

    /** Says what [rows] have, which are named after [word] and the trait. */
    internal fun level(rows: List<Setting<String>>, word: String): StyleLevel {
        val byId = ALL.associate { one -> one.id to rows.firstOrNull { it.name == name(word, one.id) } }
        return StyleLevel { byId[it]?.value?.ifEmpty { null } }
    }

    internal fun name(word: String, id: String) =
        if (word.isEmpty()) id else word + id.replaceFirstChar(Char::uppercase)

    private val NOTHING get() = StyleLevel { null }
}

/** The setting of one step of the order; empty for as below. */
internal fun <T : Any> Trait<T>.setting(
    scope: Scope,
    settings: Settings,
    module: String,
    word: String,
    looks: Looks,
    changed: () -> Unit = Style::changed,
): Setting<String> {
    val now = { kind.show(looks.of(this)) }
    return settings.add("$module.${Style.name(word, id)}", title, "", Kind.Own(kind, now)) { changed() }.also {
        scope.onStop(it::forget)
    }
}

/** Works out what counts for one thing. [levels] has the step that counts most first. */
class Looks(private val comes: Map<Trait<*>, String>, private val levels: () -> List<StyleLevel>) {
    private var version = -1
    private var look: PartStyle? = null

    /** The same one until something changes, since each part asks for it in each frame. */
    fun now(): PartStyle {
        look?.takeIf { version == Style.version }?.let { return it }
        version = Style.version
        return PartStyle(this).also { look = it }
    }

    fun <T : Any> of(trait: Trait<T>): T {
        for (said in levels().map { it.says(trait.id) } + comes[trait]) {
            if (said == null) continue
            trait.kind.parse(said)?.let { return it }
            log.warn("{} does not fit the look {}", said, trait.id)
        }
        return trait.shipped()
    }
}

/** All that counts for one thing, ready to draw with. */
class PartStyle(looks: Looks) {
    val size = looks.of(SIZE)
    val hasCard = looks.of(CARD)
    val solid = looks.of(SOLID) / 100f
    val hasEdge = looks.of(EDGE)

    /** The border goes from the accent color to this one; null when it has one color. */
    val fade = Theme.named(looks.of(FADE)).takeIf { hasEdge }
    val corners = looks.of(CORNERS)
    val hasShadow = looks.of(SHADOW)
    val isShort = looks.of(NUMBERS) == "short"
    val isHalfDay = looks.of(CLOCK) == "12 h"
    val hasEachMinute = looks.of(MINUTES) == "each"
    val values = looks.of(VALUES)

    /** What a card is filled with, and letters that have no color of their own. */
    val ground = Theme.named(looks.of(GROUND))?.let { ARGB.color(ARGB.alpha(Theme.card), it) } ?: Theme.card
    val ink = Theme.named(looks.of(INK)) ?: Theme.text
    val wide = looks.of(WIDE) / 100f
    val tall = looks.of(TALL) / 100f
    val speed = SPEEDS.getValue(looks.of(MOTION))

    /** What takes it away while that is open, and with which items it shows; none for all. */
    internal val behind = Style.BEHIND.keys.foldIndexed(0) { i, all, one -> all + if (looks.of(one)) 1 shl i else 0 }
    internal val held = looks
        .of(HAND)
        .takeIf { it != Behind.ANY }
        .orEmpty()
        .split(',')
        .map(String::trim)
        .filter(String::isNotEmpty)

    /** [color] as the ground of a card. */
    fun fill(color: Int) = ARGB.color((ARGB.alpha(color) * solid).toInt(), color)

    fun number(value: Double) = if (isShort) shortNumber(value) else grouped(Math.round(value))

    fun number(value: Long) = number(value.toDouble())

    /** The numbers in a text of Hypixel, which writes them in full. */
    fun numbers(text: String) = if (isShort) CardRows.brief(text, CardRows.EVERY) else text

    /** `7:40pm` or `19:40`, whichever of them [text] is; anything else stays. */
    fun clock(text: String): String {
        val (hour, minute, half) = TIME.find(text)?.destructured ?: return text
        val now = if (half.isEmpty()) hour.toInt() else hour.toInt() % 12 + if (half == "pm") 12 else 0
        if (!isHalfDay) return "%02d:%s".format(Locale.ROOT, now, minute)
        return "${(now + 11) % 12 + 1}:$minute${if (now < 12) "am" else "pm"}"
    }

    val moves get() = speed < OFF

    companion object {
        private const val OFF = 1000f

        /** How many seconds go by in one; off is all of the way at once. */
        val SPEEDS = mapOf("off" to OFF, "fast" to 2f, "normal" to 1f, "slow" to 0.5f)
        private val TIME = Regex("""^(\d{1,2}):(\d\d)(am|pm|)$""")
    }
}
