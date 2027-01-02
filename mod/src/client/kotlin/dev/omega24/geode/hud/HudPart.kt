package dev.omega24.geode.hud

import dev.omega24.geode.game.Weight
import kotlin.math.roundToInt

/**
 * One thing on the HUD. It says how big it is and draws itself from 0,0; the zone decides where that is.
 * Text and widths belong in fields that change when the data does, not in [draw].
 */
abstract class HudPart(val name: String, internal val home: Zone, val order: Int) {
    /** What you chose for it in the Move HUD screen; there from the moment that the part shows. */
    lateinit var layout: Layout
        internal set
    val zone: Zone get() = if (::layout.isInitialized) layout.zone(home) else home

    /** The name of its module, when that is about this part. */
    internal var main: String? = null

    /** Its name in the Move HUD screen and in the settings. */
    open val title get() = main ?: name.replaceFirstChar(Char::uppercase)

    abstract val width: Int
    abstract val height: Int
    open val visible get() = true

    /** Whether it draws its own ground. All others have none as Geode comes, and get one from the HUD when you want. */
    open val hasCard get() = false

    /** How it looks as Geode comes, where that is not the shared look. Numbers and a clock stand here when it has some. */
    open val comes: Map<Trait<*>, String> get() = if (hasCard) emptyMap() else TEXT

    /** What its module offers for it over a menu, and for the line that you point at. */
    var offers: (CardRow?) -> List<PartAction> = { emptyList() }

    /** What a click on it does while the mouse is free. */
    open val click: (() -> Unit)? get() = null

    /** What of the look you can choose for it. */
    internal open val traits get() = Style.of(comes)

    /** How it looks now. */
    val look: PartStyle get() = if (::layout.isInitialized) layout.look else first
    private val first by lazy { Looks(comes) { Style.below(kind) }.now() }
    val card: Boolean get() = look.hasCard && (isPlaced || !inStrip)

    /** So many [pixels], or more or less when you want it wider or narrower. Only for a part that has [Style.WIDE]. */
    protected fun wide(pixels: Int) = (pixels * look.wide).roundToInt()

    /** How far the ground that the HUD draws goes beyond what the part draws; 0 for none. */
    internal val beyond get() = if (!hasCard && card && zone != Zone.STRIP && zone != Zone.OVER) Space.EDGE else 0
    internal val fullWidth get() = width + 2 * beyond
    internal val fullHeight get() = height + 2 * beyond

    /** Whether it stands where you put it. A part of the strip has the ground of that until then. */
    var isPlaced = false
        internal set

    /** Whether the game draws it where it always is. */
    open val isOfGame get() = false

    /** Whether the part stays while a menu with items is open, as long as you did not choose. */
    open val inMenus get() = true

    /** Whether you can choose that. */
    open val hasMenuChoice get() = false

    /** Whether a part of the middle moves into the strip when there is room. */
    open val inStrip get() = false

    /** Where the strip has room, from the left to the right end. */
    open val gapStart get() = 0
    open val gapEnd get() = 0

    /** Whether a part for the whole screen takes the place of the others. */
    open val isAlone get() = true

    /** What it is, which says how it gives way when there is no room. */
    abstract val kind: PartKind

    /** Whether it can say the same with less. */
    open val hasForms get() = false

    /** How many shorter forms it has now, each with less than the one before. */
    open val forms get() = 0

    /** The form that it has now; its size and what it draws go by this. */
    var form = 0
        internal set

    /** How wide it may be now, in its own pixels, for a text that ends early in its last form. */
    var across = Int.MAX_VALUE
        internal set

    /** How much it matters when two parts that you placed want the same room. */
    open val weight get() = Weight.SMALL

    /** How high it is with only its first lines; null for a part that cannot be made shorter. */
    open val least: Int? get() = null

    /** How high it may be now, in its own pixels. Only a part with a [least] ever gets less than its height. */
    var room = Int.MAX_VALUE
        internal set

    /** In the top left corner: the height that the column below leaves free, so it does not jump. */
    open val reserved get() = 0

    /** Whether something of it comes in from outside of its room. Beside other parts that end must not show. */
    open val slides get() = false

    /** Whether it shows what you hold. The game writes the name of that above it. */
    open val holdsItems get() = false

    /** Whether the chat may take its room while it has lines there. */
    open val givesWayToChat get() = kind == PartKind.PASSING

    /** Whether it says your level and its XP. While it shows, nothing else of the HUD does. */
    open val saysLevel get() = false

    /** Whether it stands on the status bar, so that nothing of that may show. */
    open val hidesStrip get() = false

    abstract fun Canvas.draw()

    protected companion object {
        val TEXT = mapOf<Trait<*>, String>(Style.CARD to "off")
    }
}
