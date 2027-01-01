package dev.omega24.geode.hud

import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Settings
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.Weight
import dev.omega24.geode.mixin.MenuSizeAccessor
import dev.omega24.geode.ui.Clickable
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.util.ARGB
import net.minecraft.util.FormattedCharSequence
import net.minecraft.util.Util
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Fixed places on the screen. Parts in one zone stack and zones do not touch, so nothing can overlap. */
enum class Zone(val title: String) {
    /** Top to bottom in the top left corner, for things that come and go. There is room for three lines. */
    CORNER("top left corner"),

    /** Top to bottom at the left edge, below the corner. */
    LEFT("left column"),

    /** Bottom to top in the middle. */
    MIDDLE("middle, at the bottom"),

    /** Bottom to top at the right edge. */
    RIGHT("bottom right"),

    /** One line at the bottom left, under the chat. */
    LOW("bottom left"),

    /** Top to bottom at the right edge, down to what stands at the bottom right. */
    NOTES("right column"),

    /** Top to bottom in the middle, for boss bars. */
    TOP("top"),

    /** In the middle, well above the crosshair. */
    ALERT("middle"),

    /** One line over the full width, at the very bottom. */
    STRIP("bottom line"),

    /** The whole screen. While such a part shows, only it and the strip are drawn, unless it says otherwise. */
    OVER("whole screen"),
}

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

    /** How it looks as Geode comes, where that is not as everywhere. Numbers and a clock stand here when it has some. */
    open val comes: Map<Trait<*>, String> get() = if (hasCard) emptyMap() else TEXT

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

    /** Whether it stands on the status bar, so that nothing of that may show. */
    open val hidesStrip get() = false

    abstract fun Canvas.draw()

    protected companion object {
        val TEXT = mapOf<Trait<*>, String>(Style.CARD to "off")
    }
}

/** What a part draws with. */
class Canvas(
    val graphics: GuiGraphicsExtractor,
    val font: Font,
    val guiScale: Int,
    /** Time since the last frame. */
    val frameSeconds: Float,
) {
    /** Whatever is drawn without a word about its look has this one. */
    var look = Style.menu

    /** The same for all that moves: more when you want it fast, and enough for all of the way when it is off. */
    val seconds get() = frameSeconds * look.speed

    /** The part as it looks now, with its ground. */
    fun part(part: HudPart) {
        val before = look
        look = part.look
        val beyond = part.beyond
        if (beyond > 0) tile(part.fullWidth, part.fullHeight)
        at(beyond.toFloat(), beyond.toFloat()) { with(part) { draw() } }
        look = before
    }

    /** The made-up values of an empty part. */
    internal fun sample(part: HudPart, rows: CardRows) {
        val before = look
        look = part.look
        if (part.card) tile(rows.width + 2 * Space.EDGE, rows.height + 2 * Space.EDGE)
        rows.draw(this, Space.EDGE, Space.EDGE)
        look = before
    }

    fun fill(x: Int, y: Int, width: Int, height: Int, color: Int) = graphics.fill(x, y, x + width, y + height, color)

    fun text(text: Component, x: Int, y: Int, color: Int = look.ink) =
        Texts.draw(graphics, font, text, x, y, color, look.hasShadow)

    fun text(text: FormattedCharSequence, x: Int, y: Int, color: Int = look.ink) =
        Texts.draw(graphics, font, text, x, y, color, look.hasShadow)

    fun text(text: String, x: Int, y: Int, color: Int = look.ink) =
        Texts.draw(graphics, font, text, x, y, color, look.hasShadow)

    fun textRight(text: String, right: Int, y: Int, color: Int = look.ink) = text(
        text,
        right - font.width(text),
        y,
        color,
    )

    fun textRight(text: Component, right: Int, y: Int, color: Int = look.ink) = text(
        text,
        right - font.width(text),
        y,
        color,
    )

    inline fun at(x: Float, y: Float, scale: Float = 1f, draw: () -> Unit) {
        graphics.pose().pushMatrix()
        graphics.pose().translate(x, y)
        graphics.pose().scale(scale, scale)
        draw()
        graphics.pose().popMatrix()
    }

    /** A flat area with its corners taken off, such as a slot. */
    fun spot(x: Int, y: Int, width: Int, height: Int, color: Int) = graphics.spot(x, y, width, height, color)

    /** The one tile: flat, with a thin edge. Its corners are cut in [cut] steps. */
    fun tile(
        width: Int,
        height: Int,
        fill: Int = look.fill(look.ground),
        edge: Int = if (look.hasEdge) Theme.cardEdge else fill,
        lowEdge: Int = edge,
        cut: Int = look.corners,
    ) {
        val key = Tile(width, height, fill, edge, lowEdge, cut, look.fade.takeIf { edge == Theme.cardEdge })
        tiles.getOrPut(key) { key.shape() }.draw(graphics)
        // Tiles that grow or follow a theme leave many sizes behind.
        if (tiles.size > MOST_TILES) tiles.clear()
    }

    private data class Tile(
        val width: Int,
        val height: Int,
        val fill: Int,
        val edge: Int,
        val lowEdge: Int,
        val cut: Int,
        val fade: Int?,
    ) {
        private val most get() = 6 * cut + 7 + if (fade == null) 0 else 2 * (width + height) / FADE_STEP + 4

        /** A piece of the border. One that fades is made of short pieces, from the top left to the bottom right. */
        private fun Shape.border(x: Int, y: Int, width: Int, height: Int, color: Int) {
            if (fade == null) return fill(x, y, width, height, color)
            for (at in 0 until maxOf(width, height) step FADE_STEP) {
                val (right, down) = if (width > height) at to 0 else 0 to at
                val share = (x + right + y + down).toFloat() / (this@Tile.width + this@Tile.height)
                val mixed = ARGB.srgbLerp(share, Theme.accent, fade)
                fill(x + right, y + down, minOf(FADE_STEP, width - right), minOf(FADE_STEP, height - down), mixed)
            }
        }

        fun shape() = Shape(width, height, most).apply {
            for (y in 1 until cut) {
                val x = cut - y
                fill(x + 1, y, width - 2 * x - 2, 1, fill)
                fill(x + 1, height - 1 - y, width - 2 * x - 2, 1, fill)
                border(x, y, 1, 1, edge)
                border(width - 1 - x, y, 1, 1, edge)
                border(x, height - 1 - y, 1, 1, lowEdge)
                border(width - 1 - x, height - 1 - y, 1, 1, lowEdge)
            }
            val top = maxOf(cut, 1)
            fill(1, top, width - 2, height - 2 * top, fill)
            border(cut, 0, width - 2 * cut, 1, edge)
            border(cut, height - 1, width - 2 * cut, 1, lowEdge)
            val half = height / 2
            for (x in intArrayOf(0, width - 1)) {
                border(x, top, 1, half - top, edge)
                border(x, half, 1, height - half - top, lowEdge)
            }
        }
    }

    /** A line that is filled up to [share]. */
    fun meter(
        x: Int,
        y: Int,
        width: Int,
        share: Float,
        color: Int,
        hasGround: Boolean = true,
        thick: Int = 2,
    ) {
        // In screen pixels, so its ends are only a little round.
        at(x.toFloat(), y.toFloat(), 1f / guiScale) {
            if (hasGround) spot(0, 0, width * guiScale, thick * guiScale, Theme.meter)
            val full = (width * guiScale * share).toInt()
            if (full > 2) spot(0, 0, full, thick * guiScale, color)
        }
    }

    private companion object {
        const val MOST_TILES = 200

        /** How long a piece of a border is that fades. */
        private const val FADE_STEP = 4
        val tiles = HashMap<Tile, Shape>()
    }
}

// One picture is one draw call; the three rectangles below made the item grid three times as slow.
private val SLOTS =
    mapOf(18 to "slot_18", 16 to "slot_16").mapValues { Identifier.fromNamespaceAndPath("geode", it.value) }

fun GuiGraphicsExtractor.spot(x: Int, y: Int, width: Int, height: Int, color: Int) {
    val picture = if (height == 16) SLOTS[width] else null
    if (picture != null) return blitSprite(RenderPipelines.GUI_TEXTURED, picture, x, y, width, height, color)
    val isThin = width == 1 || height == 1
    if (isThin) return fill(x, y, x + width, y + height, color)
    pose().pushMatrix()
    pose().translate(x.toFloat(), y.toFloat())
    Spots.draw(this, width, height, color)
    pose().popMatrix()
}

/** A line around an item and a breath of the same colour over it. */
fun GuiGraphicsExtractor.frame(x: Int, y: Int, size: Int, color: Int, fill: Int) {
    fill(x, y, x + size, y + size, ARGB.color(fill, color))
    fill(x, y, x + size, y + 1, color)
    fill(x, y + size - 1, x + size, y + size, color)
    fill(x, y + 1, x + 1, y + size - 1, color)
    fill(x + size - 1, y + 1, x + size, y + size - 1, color)
}

/**
 * A small sign on an item, from the 9x9 picture `textures/gui/sprites/<name>.png`. One dot of it is [share] of a
 * game pixel, in whole screen pixels, so it stays sharp.
 */
fun GuiGraphicsExtractor.mark(name: String, x: Int, y: Int, share: Float) {
    val scale = Minecraft.getInstance().window.guiScale
    pose().pushMatrix()
    pose().translate(x.toFloat(), y.toFloat())
    pose().scale((scale * share).toInt().coerceAtLeast(1).toFloat() / scale)
    blitSprite(RenderPipelines.GUI_TEXTURED, Identifier.fromNamespaceAndPath("geode", name), 0, 0, 9, 9)
    pose().popMatrix()
}

/** A screen that takes the place of the HUD; only the strip stays. */
interface CoversHud {
    /** Whether it shows the HUD as a picture of its own now, with [Hud.picture]. */
    val hasPicture get() = false
}

object Hud {
    const val STRIP_HEIGHT = 18
    internal const val MARGIN = Space.APART
    private const val GAP = HudPositions.GAP

    /** Where the left column ends, from the top. */
    var leftBottom = 0
        private set

    /** Where the lowest line of the bottom left ends, from the bottom. */
    var lowBottom = STRIP_HEIGHT
        private set

    /** Whether the chat has only the room that the parts at its side leave, and that may be none. */
    var isChatTight = false
        private set

    val hasStrip get() = Boards.place.inSkyBlock && Zone.STRIP in parts

    /** Whether the list of a recipe viewer stands at the right of the open menu, where our right column would be. */
    var hasList: () -> Boolean = { false }

    /** Whether the item list or your favourites are at this point. */
    var isOnList: (Int, Int) -> Boolean = { _, _ -> false }

    /** Tests hear here that a part was drawn. */
    var seen: ((HudPart) -> Unit)? = null

    /** Where each part of the last frame stands. */
    val drawn = HashMap<HudPart, ScreenRectangle>()

    /** What you drag in the Move HUD screen; [drawn] still has the places it came from. */
    class Lifted(val parts: List<HudPart>, val x: Int, val y: Int)

    var lifted: Lifted? = null

    /** Where the panel of the Move HUD screen is, and the part that it is about. No other part shows under it. */
    var panel: Pair<ScreenRectangle, HudPart?>? = null

    /** Where the parts of the lower right start, from the top. */
    private var rightTop = 0

    /** Where the parts of the middle start, from the left: the chat and the line below it end before that. */
    private var middleLeft = 0

    /** How far the bottom left has to stand above the bottom, where the middle leaves it no width. */
    private var lowFloor = 0

    /** Where the chat has to end, from the left edge of the screen. */
    var chatRight = Int.MAX_VALUE
        private set

    /** The room in the strip; it only gets smaller, so a longer number does not move the bars out and in again. */
    private var gapStart = 0
    private var gapEnd = 0

    private val laid = HashMap<Zone, Column>()

    private var isStripHidden = false

    /** Whether something in this frame does not stand where it stood in the last one. */
    private var isMoved = true

    /** What is open, as far as it says which parts show. */
    private var open = 0

    /** The part that the Move HUD screen shows the place of, although it is empty now. */
    var sample: (HudPart) -> Boolean = { false }

    /** The one kind of part that shows in the Move HUD screen; null for all. The others keep their room. */
    var only: PartKind? = null

    /**
     * What each part of the last frame takes, but for those in the strip. One that you placed also keeps the room that
     * it needs when it is at its largest, so it and its neighbours do not jump when it is empty.
     */
    val taken = LinkedHashMap<HudPart, ScreenRectangle>()

    private var parts = emptyMap<Zone, List<PlacedPart>>()

    /** Those that you placed, and the zones without them. */
    private var placed = emptyList<PlacedPart>()
    private var columns = emptyMap<Zone, List<PlacedPart>>()

    /** Those of the two that count in this frame. */
    private var zones = emptyMap<Zone, List<PlacedPart>>()

    /** For what the parts were arranged. In another window or on another island all of them start anew. */
    private class ArrangedFor(
        val width: Int,
        val height: Int,
        val guiScale: Int,
        val hasFloor: Boolean,
        val island: String,
    )

    private var ground = ArrangedFor(0, 0, 0, false, "")
    private var isStale = true
    private val hidden = HashMap<Identifier, Int>()
    private lateinit var settings: Settings

    /** Everything that the Move HUD screen can change. */
    val movable get() = parts.values
        .flatten()
        .map { it.part }
        .filter { it.zone != Zone.STRIP && it.zone != Zone.OVER }

    /** The parts of the module with this id. */
    fun of(id: String) = parts.values
        .flatten()
        .filter { it.scope.name == id }
        .map { it.part }

    /** The id of the module that shows [part]. */
    fun owner(part: HudPart) = parts.values
        .flatten()
        .firstOrNull { it.part === part }
        ?.scope
        ?.name

    private var lastFrame = 0L

    internal fun start(core: Scope, settings: Settings) {
        this.settings = settings
        Style.watch(core, settings)
    }

    fun covers(vanilla: Identifier) = Boards.place.inSkyBlock &&
        ((vanilla in hidden && !isOnHotbar(vanilla)) || (vanilla == VanillaHudElements.CROSSHAIR && isCovered()))

    /** The XP bar of the game stays with its hotbar, but for when the strip has one. */
    private fun isOnHotbar(vanilla: Identifier) = vanilla in EXPERIENCE && hasHotbar && !hasStrip

    /** Whether the hotbar of the game is there. */
    val hasHotbar get() = VanillaHudElements.HOTBAR !in hidden

    /** How much of the bottom is not for our parts: the strip, or the hotbar of the game in the middle. */
    private fun floor(zone: Zone): Int {
        val strip = if (hasFloor) STRIP_HEIGHT else 0
        if (zone == Zone.MIDDLE && hasHotbar) {
            return strip + if (covers(VanillaHudElements.INFO_BAR)) HOTBAR + 3 else HOTBAR + LEVEL
        }
        return if (hasFloor) STRIP_HEIGHT + 3 else MARGIN
    }

    /** Whether something of ours takes the middle of the screen. */
    private fun isCovered() =
        isUnder(Minecraft.getInstance().gui.screen()) || parts[Zone.OVER]?.any { it.part.visible } == true

    /** Whether a screen is open that is no menu of the server, no chat and not ours, such as the list of mods. */
    private fun isForeign(screen: Screen?) = screen != null &&
        screen !is AbstractContainerScreen<*> &&
        screen !is ChatScreen &&
        screen !is Clickable

    /** Shows [part] while the module runs, in SkyBlock only. */
    fun show(scope: Scope, part: HudPart) {
        val entry = PlacedPart(part, scope)
        if (part.name == scope.name) part.main = settings.title(scope.name)
        part.layout = Layout(settings, scope, part)
        val all = parts.values.flatten()

        put(all + entry)
        scope.onStop { put(parts.values.flatten() - entry) }
    }

    private fun put(entries: List<PlacedPart>) {
        isStale = true
        laid.clear()
        parts =
            entries
                .sortedBy {
                    it.part.layout.row.value
                        .takeIf { row -> row >= 0 } ?: it.part.order
                }.groupBy { it.part.zone }
        placed = parts.values.flatten().filter { it.part.layout.free != null }
        columns = if (placed.isEmpty()) parts else (parts.values.flatten() - placed.toSet()).groupBy { it.part.zone }
    }

    internal fun changed(part: HudPart) {
        parts.values
            .flatten()
            .firstOrNull { it.part === part }
            ?.forget()
        put(parts.values.flatten())
    }

    /** The look of all of them may be another one. */
    internal fun changed() {
        parts.values.flatten().forEach {
            it.forget()
            it.part.layout.forget()
        }
        put(parts.values.flatten())
    }

    /** Whether the strip, or the line that you write, takes the bottom of the screen. */
    private val hasFloor get() = hasStrip || ChatBox.isOpen

    /** Where a part may be: not outside of the screen and not under the strip. */
    fun limit(width: Int, height: Int) =
        ScreenRectangle(0, 0, width, height - if (hasFloor) STRIP_HEIGHT else 0)

    /** The same without the margin that the parts of Geode keep. */
    fun area(width: Int, height: Int): ScreenRectangle {
        val low = if (hasFloor) STRIP_HEIGHT + 3 else MARGIN
        return ScreenRectangle(MARGIN, MARGIN, width - 2 * MARGIN, height - MARGIN - low)
    }

    /** Takes a vanilla part off the screen while the module runs. */
    fun hide(scope: Scope, vararg vanilla: Identifier) {
        vanilla.forEach { hidden.merge(it, 1, Int::plus) }
        scope.onStop { vanilla.forEach { hidden.computeIfPresent(it) { _, n -> if (n == 1) null else n - 1 } } }
    }

    private var isDrawn = false

    /**
     * With a screen open the game draws its last HUD part after the tooltip, so ours would lie on that. REI asks a
     * second time in the same frame, when its tooltip is there already.
     */
    fun drawUnderTooltip(graphics: GuiGraphicsExtractor) {
        if (isDrawn || isElsewhere() || Minecraft.getInstance().level == null) return
        draw(graphics)
        isDrawn = true
    }

    /** All of it as it stands on the screen, for a screen that shows it smaller. */
    fun picture(graphics: GuiGraphicsExtractor) = draw(graphics)

    private fun isUnder(screen: Screen?) = screen is CoversHud && !screen.hasPicture

    private fun isElsewhere() = (Minecraft.getInstance().gui.screen() as? CoversHud)?.hasPicture == true

    internal fun drawLast(graphics: GuiGraphicsExtractor) {
        if (!isDrawn && !isElsewhere()) draw(graphics)
        isDrawn = false
    }

    private fun draw(graphics: GuiGraphicsExtractor) {
        GameEvents.hud.send(graphics)
        ChatBox.wrap()
        val now = Util.getNanos()
        val seconds = ((now - lastFrame) / 1e9f).coerceIn(0f, LONGEST_FRAME)
        lastFrame = now
        leftBottom = 0
        lowBottom = if (hasFloor) STRIP_HEIGHT else MARGIN
        rightTop = graphics.guiHeight() - STRIP_HEIGHT
        drawn.clear()
        taken.clear()
        if (!Boards.place.inSkyBlock || parts.isEmpty()) return
        val game = Minecraft.getInstance()
        if (isForeign(game.gui.screen())) return
        val canvas = Canvas(graphics, game.font, game.window.guiScale, seconds)
        val inMenu = game.gui.screen() is AbstractContainerScreen<*>
        val covered =
            isUnder(game.gui.screen()) || parts[Zone.OVER]?.any { it.part.visible && it.part.isAlone } == true
        // In a menu the middle is not ours, so all parts are in their columns then.
        zones = if (inMenu) parts else columns
        isMoved = laid.isEmpty()
        menu(game.gui.screen() as? MenuSizeAccessor)
        stand(canvas, inMenu, covered)
        Behind.read(game)
        if (!inMenu && !covered) placed(canvas)
        isStripHidden = parts[Zone.OVER]?.any { it.part.hidesStrip && it.part.visible } == true
        // The strip comes first, because others ask it for room.
        val hasList = inMenu && hasList()
        for (zone in DRAW_ORDER) {
            if (hasList && (zone == Zone.NOTES || zone == Zone.RIGHT)) continue
            // You need the left side for the chat while you write, and the line that you write is on the strip.
            if (ChatBox.isOpen && (zone == Zone.STRIP || (ChatBox.isOurs && zone == Zone.LOW))) continue
            if (ChatBox.isOurs && ChatBox.isTall && zone == Zone.LEFT) continue
            zones[zone]?.let { stack(canvas, zone, it, inMenu, covered) }
            if (zone != Zone.MIDDLE) continue
            if (isMoved) beside(canvas, zones[zone].orEmpty(), covered)
            lowBottom = maxOf(lowBottom, lowFloor)
        }
        chat(graphics.guiHeight())
    }

    /** Notices go around the open menu, so they are worked out again when it has another place or size. */
    private fun menu(screen: MenuSizeAccessor?) {
        val now = screen?.run { ScreenRectangle(`geode$left`(), `geode$top`(), `geode$width`(), `geode$height`()) }
        if (now != menu) isMoved = true
        menu = now
    }

    /** Where a call goes for which there is no room: into the headline of the open menu. */
    internal fun headline(part: ScreenRectangle) = menu?.run {
        ScreenRectangle(left() + (width() - part.width()) / 2, top() + Space.EDGE, part.width(), part.height())
    } ?: part

    /** Whether all still stands where it stood; asked for in each frame, so nothing new is made while it does. */
    private fun stand(canvas: Canvas, inMenu: Boolean, covered: Boolean) {
        val now = (if (inMenu) 1 else 0) + (if (covered) 2 else 0) + (if (ChatBox.isOpen) 4 else 0) +
            (if (ChatBox.isTall) 8 else 0) + (if (ChatBox.isOurs) 16 else 0) + (if (hasHotbar) 32 else 0)
        if (now != open) isMoved = true
        open = now
        val (width, height) = canvas.graphics.guiWidth() to canvas.graphics.guiHeight()
        val isSame = ground.width == width && ground.height == height && ground.guiScale == canvas.guiScale &&
            ground.hasFloor == hasFloor && ground.island == Boards.place.island
        if (isSame) return
        ground = ArrangedFor(width, height, canvas.guiScale, hasFloor, Boards.place.island)
        isStale = true
        parts.values.flatten().forEach { it.forget() }
        gapStart = 0
        gapEnd = width
        laid.clear()
        isMoved = true
    }

    /** Draws the parts that you placed. Where they go is worked out only when one of them or the screen has changed. */
    private fun placed(canvas: Canvas) {
        if (placed.isEmpty()) return
        val width = canvas.graphics.guiWidth()
        val height = canvas.graphics.guiHeight()
        for (entry in placed) {
            Perf.run(entry.scope, Cost.FRAME) {
                entry.part.isPlaced = true
                entry.look(entry.part.layout.isHere, canvas.guiScale)
                isStale = wish(entry) || isStale
            }
        }
        if (isStale) {
            isStale = false
            isMoved = true
            placed.forEach { it.room = null }
            val asking = placed.filter { it.wish != null }

            fun arrange() = HudPositions.arrange(asking.map { it.wish!! }, area(width, height), limit(width, height))
            var rooms = arrange()
            HudSpace.choose(asking.map { if (it.isShown) it.last else 0 }) { steps ->
                asking.zip(steps).filter { (entry, step) -> entry.step != step }.forEach { (entry, step) ->
                    entry.step = step
                    entry.mostWidth = 0
                    entry.mostHeight = 0
                    entry.measure(canvas.guiScale)
                    wish(entry)
                }
                rooms = arrange()
                asking.indices.all { rooms[it]?.height() == asking[it].wish?.height }
            }
            rooms.forEachIndexed { i, room -> asking[i].room = room }
        }
        for (entry in placed) {
            val room = entry.room ?: continue
            // The open chat needs its side, as it does without a placed part.
            if (ChatBox.isOurs && ChatBox.isTall && room.left() < ChatBox.right) continue
            taken[entry.part] = room
            if (!entry.isShown && !entry.isSample) continue
            val place = entry.wish!!.place
            val height = minOf(entry.height, room.height())
            val at = ScreenRectangle(
                room.left() + place.side.start(room.width(), entry.width),
                if (place.level == HudPosition.Side.END) room.bottom() - height else room.top(),
                entry.width,
                height,
            )
            Perf.run(entry.scope, Cost.FRAME) {
                val scale = entry.scale
                if (!entry.part.slides) return@run draw(canvas, entry, at, scale)
                val byX = lifted?.takeIf { entry.part in it.parts }?.x ?: 0
                val byY = lifted?.takeIf { entry.part in it.parts }?.y ?: 0
                val area = ScreenRectangle(
                    at.left() + byX - MARGIN,
                    at.top() + byY - MARGIN,
                    at.width() + 2 * MARGIN,
                    at.height() + 2 * MARGIN,
                )
                canvas.graphics.clip(area) { draw(canvas, entry, at, scale) }
            }
        }
    }

    /** Notes what a part that you placed would like to have; true when that is new. */
    private fun wish(entry: PlacedPart): Boolean {
        val part = entry.part
        if (entry.isShown) {
            entry.mostWidth = maxOf(entry.mostWidth, entry.width)
            entry.mostHeight = maxOf(entry.mostHeight, entry.height)
        }
        val width = maxOf(entry.mostWidth, if (entry.isSample) entry.width else 0)
        val height = maxOf(entry.mostHeight, if (entry.isSample) entry.height else 0)
        val least = part.least?.let { minOf(height, ceil(it * entry.scale).toInt()) } ?: height
        val place = part.layout.free?.takeIf { part.layout.isHere && width > 0 && height > 0 }
        val was = entry.wish
        if (was?.place == place &&
            (was == null || (was.width == width && was.height == height && was.least == least))
        ) {
            return false
        }
        entry.wish = place?.let { HudPositions.Wish(it, width, height, least, part.weight) }
        return true
    }

    /** In the Move HUD screen an empty part may have nothing to draw, or be of a kind that you do not look at. */
    private fun shows(entry: PlacedPart) =
        (!entry.isSample || entry.sample != null) && (only == null || only == entry.part.kind)

    private fun draw(canvas: Canvas, entry: PlacedPart, at: ScreenRectangle, scale: Float) {
        val part = entry.part
        drawn[part] = at
        part.room = if (at.height() < entry.height) (at.height() / scale).toInt() else Int.MAX_VALUE
        if (!shows(entry)) return
        val (byX, byY) = lifted?.takeIf { part in it.parts }?.let { it.x to it.y } ?: (0 to 0)
        val isUnder = panel?.let { (panel, about) -> about !== part && panel.overlaps(at) } == true
        if (!isUnder) {
            // The panel stands at one side of the screen and hides that end of the part that it is about.
            val free = panel?.first?.takeIf { it.overlaps(at) }?.let { over ->
                val isLeft = over.left() <= at.left()
                val from = if (isLeft) over.right() else at.left()
                val end = if (isLeft) maxOf(from, at.right()) else over.left()
                ScreenRectangle(from, at.top(), end - from, at.height())
            }
            canvas.graphics.clip(free) {
                canvas.at((at.left() + byX).toFloat(), (at.top() + byY).toFloat(), scale) {
                    entry.sample?.let { canvas.sample(part, it) } ?: canvas.part(part)
                }
            }
        }
        seen?.invoke(part)
    }

    /** The chat stands between the parts that you put at its side, as low as it can. */
    private fun chat(screenBottom: Int) {
        isChatTight = false
        if (placed.isEmpty() || !ChatBox.isOurs || ChatBox.isTall) return
        val right = ChatBox.right
        if (placed.none { entry -> taken[entry.part].let { it != null && it.left() < right } }) return
        val bottom = screenBottom - lowBottom
        val there = placed
            .mapNotNull { entry ->
                val at = taken[entry.part]?.takeIf { it.left() < right } ?: return@mapNotNull null
                // The name of the item in your hand stands above the grid.
                (at.top() - if (entry.part.holdsItems) GAP + TEXT_HEIGHT else 0) - 3 to at.bottom()
            }.filter { (top, end) -> end > leftBottom && top < bottom }
        if (there.isEmpty()) return
        isChatTight = true
        val (top, end) = HudPositions.room(leftBottom, bottom, ENOUGH_CHAT, there)
        leftBottom = top
        lowBottom = screenBottom - end
    }

    /** A text of the game at the bottom, and where it was put for what it had to go around. */
    private class GameText(val top: Int) {
        /** What it says, and how wide that is: the item, or the rest of the action bar. */
        var of: Any? = null
        var width = 0
        var want: ScreenRectangle? = null
        var around = emptyList<ScreenRectangle>()
        var at: ScreenRectangle? = null
    }

    private val texts = mapOf(
        VanillaHudElements.HELD_ITEM_TOOLTIP to GameText(59),
        VanillaHudElements.OVERLAY_MESSAGE to GameText(72),
    )

    /**
     * The game draws the name of a new item in your hand and what is left of the action bar by itself, in the middle.
     * They go out of the way of what you placed, and the name goes along with the item grid.
     */
    fun drawVanilla(vanilla: Identifier, graphics: GuiGraphicsExtractor, draw: Runnable) {
        val text = texts[vanilla]
        val game = Minecraft.getInstance()
        val player = game.player
        if (vanilla == VanillaHudElements.HOTBAR && hasStrip) {
            graphics.pose().pushMatrix()
            graphics.pose().translate(0f, -STRIP_HEIGHT.toFloat())
            draw.run()
            graphics.pose().popMatrix()
            return
        }
        if (text == null) return draw.run()
        if (taken.isEmpty() || player == null) {
            text.at = null
            return draw.run()
        }
        val isName = vanilla == VanillaHudElements.HELD_ITEM_TOOLTIP
        val of = if (isName) player.mainHandItem else ScreenTextReader.left
        if (of !== text.of) {
            text.of = of
            text.width = if (isName) {
                game.font.width(player.mainHandItem.hoverName)
            } else {
                ScreenTextReader.left?.let(game.font::width) ?: 0
            }
        }
        val width = text.width
        val x = (graphics.guiWidth() - width) / 2
        // Without hearts the game puts the name lower.
        val y = graphics.guiHeight() - text.top + if (isName && game.gameMode?.canHurtPlayer() == false) 14 else 0
        val grid = placed.firstOrNull { isName && it.part.holdsItems }?.let { drawn[it.part] }
        val want = if (grid == null) {
            ScreenRectangle(x, y, width, TEXT_HEIGHT)
        } else {
            val left = (grid.left() + grid.right() - width) / 2
            val most = maxOf(MARGIN, graphics.guiWidth() - width - MARGIN)
            ScreenRectangle(left.coerceIn(MARGIN, most), grid.top() - GAP - TEXT_HEIGHT, width, TEXT_HEIGHT)
        }
        val name = texts.getValue(VanillaHudElements.HELD_ITEM_TOOLTIP).at
        val around = taken.values + listOfNotNull(name.takeIf { !isName })
        if (want != text.want || around != text.around) {
            text.want = want
            text.around = around
            text.at = HudPositions.beside(want, around, limit(graphics.guiWidth(), graphics.guiHeight()))
        }
        // Without any room it is better not there than on something else.
        val at = text.at ?: return
        graphics.pose().pushMatrix()
        graphics.pose().translate((at.left() - x).toFloat(), (at.top() - y).toFloat())
        draw.run()
        graphics.pose().popMatrix()
    }

    /** From where to where a zone goes, from the top. */
    private fun span(zone: Zone, canvas: Canvas): IntRange {
        val bottom = canvas.graphics.guiHeight()
        val low = bottom - floor(zone)
        return when (zone) {
            Zone.LEFT -> {
                val corner = zones[Zone.CORNER]?.maxOf { below(it, canvas) } ?: MARGIN
                corner..bottom - lowBottom - LEAST_CHAT
            }

            Zone.NOTES -> {
                MARGIN..rightTop
            }

            Zone.ALERT -> {
                bottom / 4..low
            }

            Zone.MIDDLE -> {
                bottom / 2 + CROSSHAIR..low
            }

            Zone.LOW -> {
                MARGIN..minOf(low, bottom - lowFloor)
            }

            Zone.CORNER, Zone.TOP, Zone.RIGHT, Zone.STRIP, Zone.OVER -> {
                MARGIN..low
            }
        }
    }

    /** Where a part of this [width] stands from the left. */
    private fun across(zone: Zone, width: Int, canvas: Canvas): Int {
        val all = canvas.graphics.guiWidth()
        val middle = (all - width) / 2
        return when (zone) {
            Zone.LEFT, Zone.CORNER, Zone.LOW -> MARGIN

            Zone.ALERT, Zone.TOP -> middle

            // On a narrow screen the middle gives way to the others.
            Zone.MIDDLE -> minOf(middle, right - width)

            Zone.RIGHT, Zone.NOTES -> all - width - MARGIN

            else -> 0
        }
    }

    /** Where the open menu stands. */
    private var menu: ScreenRectangle? = null

    /** How far to the right the middle may go. */
    private var right = 0

    private fun stack(canvas: Canvas, zone: Zone, entries: List<PlacedPart>, inMenu: Boolean, covered: Boolean) {
        // A menu has all parts in their columns, also those that you placed.
        for (entry in entries) entry.part.isPlaced = false
        if (zone == Zone.STRIP || zone == Zone.OVER) return whole(canvas, zone, entries, inMenu)
        val column = laid.getOrPut(zone) { Column(zone) }
        val isSame = look(canvas, zone, entries, column, inMenu, covered)
        if (isMoved || !isSame || column.waits(Util.getMillis())) work(canvas, zone, entries, column)
        for (i in column.entries.indices) {
            val entry = column.entries[i]
            val at = column.rooms[i] ?: continue
            if (zone == Zone.LEFT) leftBottom = at.bottom()
            if (zone == Zone.LOW) lowBottom = canvas.graphics.guiHeight() - at.top() + 3
            if (zone == Zone.RIGHT) rightTop = at.top() - GAP
            taken[entry.part] = at
            Perf.run(entry.scope, Cost.FRAME) { draw(canvas, entry, at, entry.scale) }
        }
    }

    /** Looks at all of a column, and draws what stands in the strip. True when all of them have the size of before. */
    private fun look(
        canvas: Canvas,
        zone: Zone,
        entries: List<PlacedPart>,
        column: Column,
        inMenu: Boolean,
        covered: Boolean,
    ): Boolean {
        var isSame = true
        var count = 0
        for (entry in entries) {
            Perf.run(entry.scope, Cost.FRAME) {
                val isNested = zone == Zone.MIDDLE && nest(canvas, entry, inMenu)
                if (isNested != entry.isNested) isSame = false
                entry.isNested = isNested
                // Outside of the strip it would lie on the menu.
                if (!isNested) entry.look(!covered && isHere(entry.part, inMenu, false), canvas.guiScale)
                if (isNested || (!entry.isShown && !entry.isSample)) return@run
                if (column.entries.getOrNull(count) !== entry || entry.isResized) isSame = false
                count++
            }
        }
        return isSame && count == column.entries.size
    }

    private fun isHere(part: HudPart, inMenu: Boolean, isNested: Boolean) = part.layout.isHere &&
        (!inMenu || (stays(part) && (isNested || !part.inStrip)))

    private fun stays(part: HudPart) = part.layout.menus?.value ?: part.inMenus

    /** Works out where a column stands. */
    private fun work(canvas: Canvas, zone: Zone, entries: List<PlacedPart>, column: Column) {
        if (zone == Zone.MIDDLE) right = rightEdge(canvas)
        val menu = menu.takeIf { zone in AROUND_MENU }
        val around = Around(
            canvas.guiScale,
            span(zone, canvas),
            if (zone == Zone.LOW) middleLeft - GAP - MARGIN else Int.MAX_VALUE,
            if (menu == null) taken.values else taken.values + menu,
            { width -> across(zone, width, canvas) },
            { zone != Zone.MIDDLE || it.part.kind == PartKind.PASSING || leavesChat(canvas, it) },
        )
        val shown = entries.filter { !it.isNested && (it.isShown || it.isSample) }
        // The chat goes by the middle, also when only a part of the strip has changed.
        if (column.work(shown, around) || zone == Zone.MIDDLE) isMoved = true
    }

    /** The strip, and what takes the whole screen. */
    private fun whole(canvas: Canvas, zone: Zone, entries: List<PlacedPart>, inMenu: Boolean) {
        val bottom = canvas.graphics.guiHeight()
        for (entry in entries) {
            Perf.run(entry.scope, Cost.FRAME) {
                entry.look((!inMenu || entry.part.inMenus) && entry.part.layout.isHere, canvas.guiScale)
                if (!entry.isShown) return@run
                val top = if (zone == Zone.STRIP) bottom - STRIP_HEIGHT else 0
                if (zone == Zone.STRIP && isStripHidden) return@run
                draw(canvas, entry, ScreenRectangle(0, top, entry.width, entry.height), entry.scale)
                if (zone != Zone.STRIP) return@run
                gapStart = maxOf(gapStart, entry.part.gapStart)
                gapEnd = minOf(gapEnd, entry.part.gapEnd)
            }
        }
    }

    /** Draws a part inside the strip when there is room for it, else false. */
    private fun nest(canvas: Canvas, entry: PlacedPart, inMenu: Boolean): Boolean {
        val part = entry.part
        if (!part.inStrip || ChatBox.isOpen || !hasStrip) return false
        entry.look(isHere(part, inMenu, true), canvas.guiScale)
        if (!entry.isShown) return false
        val small = if (part.layout.canShrink) MenuTheme.small(canvas.guiScale) else 1f
        val room = gapEnd - gapStart
        val scale = if (entry.own() <= room) 1f else small
        val width = ceil(entry.own() * scale).toInt()
        if (width > room) return false
        val height = ceil(part.height * scale).toInt()
        val x = ((canvas.graphics.guiWidth() - width) / 2).coerceAtMost(gapEnd - width).coerceAtLeast(gapStart)
        val y = canvas.graphics.guiHeight() - STRIP_HEIGHT + (STRIP_HEIGHT + 2 - height) / 2
        entry.height = height
        if (!isStripHidden) draw(canvas, entry, ScreenRectangle(x, y, width, height), scale)
        return true
    }

    private fun leavesChat(canvas: Canvas, entry: PlacedPart) =
        across(Zone.MIDDLE, entry.width, canvas) >= if (ChatBox.isOurs) ENOUGH_WIDE + GAP else MARGIN

    /** How far the middle may go: to the parts at the lower right, also to those that are not there now. */
    private fun rightEdge(canvas: Canvas): Int {
        val width = canvas.graphics.guiWidth()
        val most = zones[Zone.RIGHT]?.maxOf {
            if (it.isShown) it.width else size(it.part, it.part.fullWidth, canvas)
        } ?: return width - MARGIN
        return width - MARGIN - most - GAP
    }

    /** What the middle, and the hotbar of the game, leave for the chat: all that is beside them, else what is above. */
    private fun beside(canvas: Canvas, entries: List<PlacedPart>, covered: Boolean) {
        val (width, bottom) = canvas.graphics.guiWidth() to canvas.graphics.guiHeight()
        val strip = if (hasFloor) STRIP_HEIGHT else 0
        val blocks = ArrayList<ScreenRectangle>()
        if (hasHotbar) {
            blocks +=
                ScreenRectangle((width - HOTBAR_WIDTH) / 2, bottom - strip - HOTBAR, HOTBAR_WIDTH, HOTBAR)
        }
        for (entry in entries) {
            // What stands in the strip takes nothing here.
            if (entry.isNested || covered || !entry.part.layout.isHere) continue
            taken[entry.part]?.let { blocks += it } ?: run {
                // One that comes and goes keeps its side free.
                val own = size(entry.part, entry.part.fullWidth, canvas)
                if (own > 0 && entry.part.kind == PartKind.PASSING) {
                    blocks += ScreenRectangle(across(Zone.MIDDLE, own, canvas), bottom, own, 0)
                }
            }
        }
        val (low, others) = blocks.partition { it.left() - GAP < ENOUGH_WIDE }
        lowFloor = low.maxOfOrNull { bottom - it.top() + GAP } ?: 0
        middleLeft = others.minOfOrNull { it.left() } ?: width
        chatRight = middleLeft - GAP
    }

    /** Where the left column can start under a part in the corner. */
    private fun below(entry: PlacedPart, canvas: Canvas): Int {
        val part = entry.part
        if (!part.layout.isHere || part.reserved <= 0) return MARGIN
        return MARGIN + size(part, part.reserved + 2 * part.beyond, canvas) + GAP
    }

    private fun size(part: HudPart, length: Int, canvas: Canvas) =
        ceil(length * part.layout.scale(canvas.guiScale)).toInt()

    // Four lines of chat, and what stands between them and the column.
    private const val LEAST_CHAT = 42

    /** With less the chat stands above the parts of the middle and not beside them. */
    private const val ENOUGH_WIDE = 130

    /** The hotbar of the game, and its XP bar with the level on it. */
    private const val HOTBAR = 22
    private const val HOTBAR_WIDTH = 182
    private const val LEVEL = 14
    private const val CROSSHAIR = 8
    private val EXPERIENCE = setOf(
        VanillaHudElements.INFO_BAR,
        VanillaHudElements.INFO_BAR_FOREGROUND,
        VanillaHudElements.EXPERIENCE_LEVEL,
    )

    // Both boxes of the chat, with their names.
    private const val ENOUGH_CHAT = 62
    private const val LONGEST_FRAME = 0.1f

    private const val TEXT_HEIGHT = 9

    /** What comes at any time or stands where a tall menu reaches, and so must not lie on an open menu. */
    private val AROUND_MENU = setOf(Zone.RIGHT, Zone.NOTES, Zone.ALERT, Zone.MIDDLE)

    /** What matters more comes first, and the others go around it. */
    private val DRAW_ORDER = listOf(
        Zone.STRIP,
        Zone.TOP,
        Zone.RIGHT,
        Zone.MIDDLE,
        Zone.LOW,
        Zone.CORNER,
        Zone.LEFT,
        Zone.NOTES,
        Zone.ALERT,
        Zone.OVER,
    )
}

fun Scope.show(part: HudPart) = Hud.show(this, part)

fun Scope.hide(vararg vanilla: Identifier) = Hud.hide(this, *vanilla)
