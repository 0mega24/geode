package dev.omega24.geode.hud

import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Settings
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Stats
import dev.omega24.geode.game.Weight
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

    /** Whether "text only" makes sense for this part. */
    open val hasCard get() = false
    val card: Boolean get() = layout.card?.value != false && (isPlaced || !inStrip)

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

    abstract fun Canvas.draw()
}

/** What a part draws with. */
class Canvas(
    val graphics: GuiGraphicsExtractor,
    val font: Font,
    val guiScale: Int,
    /** Time since the last frame. */
    val seconds: Float,
) {
    fun fill(x: Int, y: Int, width: Int, height: Int, color: Int) = graphics.fill(x, y, x + width, y + height, color)

    fun text(text: Component, x: Int, y: Int, color: Int = Theme.text) = Texts.draw(graphics, font, text, x, y, color)

    fun text(text: FormattedCharSequence, x: Int, y: Int, color: Int = Theme.text) =
        Texts.draw(graphics, font, text, x, y, color)

    fun text(text: String, x: Int, y: Int, color: Int = Theme.text) = Texts.draw(graphics, font, text, x, y, color)

    fun textRight(text: String, right: Int, y: Int, color: Int = Theme.text) = text(
        text,
        right - font.width(text),
        y,
        color,
    )

    fun textRight(text: Component, right: Int, y: Int, color: Int = Theme.text) = text(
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
        fill: Int = Theme.card,
        edge: Int = Theme.cardEdge,
        lowEdge: Int = edge,
        cut: Int = 3,
    ) {
        val key = Tile(width, height, fill, edge, lowEdge, cut)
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
    ) {
        fun shape() = Shape(width, height, 6 * cut + 7).apply {
            for (y in 1 until cut) {
                val x = cut - y
                fill(x + 1, y, width - 2 * x - 2, 1, fill)
                fill(x + 1, height - 1 - y, width - 2 * x - 2, 1, fill)
                fill(x, y, 1, 1, edge)
                fill(width - 1 - x, y, 1, 1, edge)
                fill(x, height - 1 - y, 1, 1, lowEdge)
                fill(width - 1 - x, height - 1 - y, 1, 1, lowEdge)
            }
            fill(1, cut, width - 2, height - 2 * cut, fill)
            fill(cut, 0, width - 2 * cut, 1, edge)
            fill(cut, height - 1, width - 2 * cut, 1, lowEdge)
            val half = height / 2
            for (x in intArrayOf(0, width - 1)) {
                fill(x, cut, 1, half - cut, edge)
                fill(x, half, 1, height - half - cut, lowEdge)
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
        val tiles = HashMap<Tile, Shape>()
    }
}

// One picture is one draw call; the three rectangles below made the item grid three times as slow.
private val SLOTS =
    mapOf(18 to "slot_18", 16 to "slot_16").mapValues { Identifier.fromNamespaceAndPath("geode", it.value) }

fun GuiGraphicsExtractor.spot(x: Int, y: Int, width: Int, height: Int, color: Int) {
    val picture = if (height == 16) SLOTS[width] else null
    if (picture != null) return blitSprite(RenderPipelines.GUI_TEXTURED, picture, x, y, width, height, color)
    fill(x + 1, y, x + width - 1, y + 1, color)
    fill(x, y + 1, x + width, y + height - 1, color)
    fill(x + 1, y + height - 1, x + width - 1, y + height, color)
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
interface CoversHud

object Hud {
    const val STRIP_HEIGHT = 18
    internal const val MARGIN = 4
    private const val GAP = Places.GAP

    // Three lines of pickups stand above the left column.
    internal const val LEFT_TOP = 42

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

    /** Tests hear here that a part was drawn. */
    var seen: ((HudPart) -> Unit)? = null

    /** Where each part of the last frame stands. */
    val drawn = HashMap<HudPart, ScreenRectangle>()

    /** The part that you drag in the Move HUD screen and how far; [drawn] still has the place it came from. */
    var lifted: Triple<HudPart, Int, Int>? = null

    /** Where the panel of the Move HUD screen is, and the part that it is about. No other part shows under it. */
    var panel: Pair<ScreenRectangle, HudPart?>? = null

    /** Where the parts of the lower right start, from the top. */
    private var rightTop = 0

    /** The part that the Move HUD screen shows the place of, although it is empty now. */
    var sample: (HudPart) -> Boolean = { false }

    /**
     * What each part of the last frame takes, but for those in the strip. One that you placed also keeps the room that
     * it needs when it is at its largest, so it and its neighbours do not jump when it is empty.
     */
    val taken = LinkedHashMap<HudPart, ScreenRectangle>()

    private class Entry(val part: HudPart, val scope: Scope) {
        var isShown = false
        var isSample = false

        /** In screen units, as all that follows. */
        var width = 0
        var height = 0

        /** The largest that it was in its place. */
        var mostWidth = 0
        var mostHeight = 0
        var wish: Places.Wish? = null
        var room: ScreenRectangle? = null

        fun look(canShow: Boolean, scale: Float) {
            isShown = canShow && part.visible
            isSample = canShow && !isShown && sample(part)
            if (isShown) {
                width = ceil(part.width * scale).toInt()
                height = ceil(part.height * scale).toInt()
                mostWidth = maxOf(mostWidth, width)
                mostHeight = maxOf(mostHeight, height)
            } else if (isSample) {
                // One that ran out while you drag it stays as large as you saw it last.
                if (width == 0) width = SAMPLE_WIDTH
                if (height == 0) height = SAMPLE_HEIGHT
            }
        }

        fun forget() {
            mostWidth = 0
            mostHeight = 0
        }
    }

    private var parts = emptyMap<Zone, List<Entry>>()

    /** Those that you placed, and the zones without them. */
    private var placed = emptyList<Entry>()
    private var columns = emptyMap<Zone, List<Entry>>()

    /** For what the placed parts were arranged. */
    private class Ground(
        val width: Int,
        val height: Int,
        val guiScale: Int,
        val hasFloor: Boolean,
        val island: String,
    )

    private var arrangedFor = Ground(0, 0, 0, false, "")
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

    internal fun start(settings: Settings) {
        this.settings = settings
    }

    fun covers(vanilla: Identifier) = Boards.place.inSkyBlock &&
        (vanilla in hidden || (vanilla == VanillaHudElements.CROSSHAIR && isCovered()))

    /** Whether something of ours takes the middle of the screen. */
    private fun isCovered() =
        Minecraft.getInstance().gui.screen() is CoversHud || parts[Zone.OVER]?.any { it.part.visible } == true

    /** Whether a screen is open that is no menu of the server, no chat and not ours, such as the list of mods. */
    private fun isForeign(screen: Screen?) = screen != null &&
        screen !is AbstractContainerScreen<*> &&
        screen !is ChatScreen &&
        screen !is Clickable

    /** Shows [part] while the module runs, in SkyBlock only. */
    fun show(scope: Scope, part: HudPart) {
        val entry = Entry(part, scope)
        if (part.name == scope.name) part.main = settings.title(scope.name)
        part.layout = Layout(settings, scope, part)
        val all = parts.values.flatten()

        put(all + entry)
        scope.onStop { put(parts.values.flatten() - entry) }
    }

    private fun put(entries: List<Entry>) {
        isStale = true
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
        if (isDrawn || Minecraft.getInstance().level == null) return
        draw(graphics)
        isDrawn = true
    }

    internal fun drawLast(graphics: GuiGraphicsExtractor) {
        if (!isDrawn) draw(graphics)
        isDrawn = false
    }

    private fun draw(graphics: GuiGraphicsExtractor) {
        Incoming.hud.send(graphics)
        ChatBox.wrap()
        val now = Util.getNanos()
        val seconds = ((now - lastFrame) / 1e9f).coerceIn(0f, LONGEST_FRAME)
        lastFrame = now
        leftBottom = 0
        lowBottom = STRIP_HEIGHT
        rightTop = graphics.guiHeight() - STRIP_HEIGHT
        drawn.clear()
        taken.clear()
        if (!Boards.place.inSkyBlock || parts.isEmpty()) return
        val game = Minecraft.getInstance()
        if (isForeign(game.gui.screen())) return
        val canvas = Canvas(graphics, game.font, game.window.guiScale, seconds)
        val inMenu = game.gui.screen() is AbstractContainerScreen<*>
        val covered =
            game.gui.screen() is CoversHud || parts[Zone.OVER]?.any { it.part.visible && it.part.isAlone } == true
        // In a menu the middle is not ours, so all parts are in their columns then.
        val zones = if (inMenu) parts else columns
        if (!inMenu && !covered) placed(canvas)
        // The strip comes first, because others ask it for room.
        val hasList = inMenu && hasList()
        for (zone in DRAW_ORDER) {
            if (hasList && (zone == Zone.NOTES || zone == Zone.RIGHT)) continue
            // You need the left side for the chat while you write, and the line that you write is on the strip.
            if (ChatBox.isOpen && (zone == Zone.STRIP || (ChatBox.isOurs && zone == Zone.LOW))) continue
            if (ChatBox.isOurs && ChatBox.isTall && zone == Zone.LEFT) continue
            zones[zone]?.let { stack(canvas, zone, it, zones, inMenu, covered) }
        }
        chat(graphics.guiHeight())
    }

    /** Draws the parts that you placed. Where they go is worked out only when one of them or the screen has changed. */
    private fun placed(canvas: Canvas) {
        if (placed.isEmpty()) return
        val width = canvas.graphics.guiWidth()
        val height = canvas.graphics.guiHeight()
        val old = arrangedFor
        // Asked for in each frame, so nothing new is made while all is the same.
        val isSame = old.width == width && old.height == height && old.guiScale == canvas.guiScale &&
            old.hasFloor == hasFloor && old.island == Boards.place.island
        if (!isSame) {
            arrangedFor = Ground(width, height, canvas.guiScale, hasFloor, Boards.place.island)
            isStale = true
            placed.forEach { it.forget() }
        }
        for (entry in placed) {
            Perf.run(entry.scope, Cost.FRAME) {
                val part = entry.part
                part.isPlaced = true
                val scale = part.layout.scale(canvas.guiScale)
                entry.look(part.layout.isHere, scale)
                val width = maxOf(entry.mostWidth, if (entry.isSample) entry.width else 0)
                val height = maxOf(entry.mostHeight, if (entry.isSample) entry.height else 0)
                val least = part.least?.let { minOf(height, ceil(it * scale).toInt()) } ?: height
                val place = part.layout.free?.takeIf { part.layout.isHere && width > 0 && height > 0 }
                val was = entry.wish
                val isOld = was?.place == place &&
                    (was == null || (was.width == width && was.height == height && was.least == least))
                if (!isOld) {
                    isStale = true
                    entry.wish = place?.let { Places.Wish(it, width, height, least, part.weight) }
                }
            }
        }
        if (isStale) {
            isStale = false
            placed.forEach { it.room = null }
            val asking = placed.filter { it.wish != null }
            Places
                .arrange(asking.map { it.wish!! }, area(width, height), limit(width, height))
                .forEachIndexed { i, room -> asking[i].room = room }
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
                if (place.level == Place.Side.END) room.bottom() - height else room.top(),
                entry.width,
                height,
            )
            Perf.run(entry.scope, Cost.FRAME) {
                val scale = entry.part.layout.scale(canvas.guiScale)
                if (!entry.part.slides) return@run draw(canvas, entry, at, scale)
                val byX = lifted?.takeIf { it.first === entry.part }?.second ?: 0
                val byY = lifted?.takeIf { it.first === entry.part }?.third ?: 0
                canvas.graphics.enableScissor(
                    at.left() + byX - MARGIN,
                    at.top() + byY - MARGIN,
                    at.right() + byX + MARGIN,
                    at.bottom() + byY + MARGIN,
                )
                try {
                    draw(canvas, entry, at, scale)
                } finally {
                    canvas.graphics.disableScissor()
                }
            }
        }
    }

    private fun draw(canvas: Canvas, entry: Entry, at: ScreenRectangle, scale: Float) {
        val part = entry.part
        drawn[part] = at
        part.room = if (at.height() < entry.height) (at.height() / scale).toInt() else Int.MAX_VALUE
        if (entry.isSample) return
        val (byX, byY) = lifted?.takeIf { it.first === part }?.let { it.second to it.third } ?: (0 to 0)
        val isUnder = panel?.let { (panel, about) -> about !== part && panel.overlaps(at) } == true
        if (!isUnder) {
            // The panel stands at one side of the screen and hides that end of the part that it is about.
            val over = panel?.first?.takeIf { it.overlaps(at) }
            if (over != null) {
                val isLeft = over.left() <= at.left()
                canvas.graphics.enableScissor(
                    if (isLeft) over.right() else at.left(),
                    at.top(),
                    if (isLeft) maxOf(over.right(), at.right()) else over.left(),
                    at.bottom(),
                )
            }
            canvas.at((at.left() + byX).toFloat(), (at.top() + byY).toFloat(), scale) { with(part) { canvas.draw() } }
            if (over != null) canvas.graphics.disableScissor()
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
        val (top, end) = Places.room(leftBottom, bottom, ENOUGH_CHAT, there)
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
        if (text == null) return draw.run()
        if (placed.isEmpty() || taken.isEmpty() || player == null) {
            text.at = null
            return draw.run()
        }
        val isName = vanilla == VanillaHudElements.HELD_ITEM_TOOLTIP
        val of = if (isName) player.mainHandItem else Stats.left
        if (of !== text.of) {
            text.of = of
            text.width = if (isName) {
                game.font.width(player.mainHandItem.hoverName)
            } else {
                Stats.left?.let(game.font::width) ?: 0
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
            text.at = Places.beside(want, around, limit(graphics.guiWidth(), graphics.guiHeight()))
        }
        // Without any room it is better not there than on something else.
        val at = text.at ?: return
        graphics.pose().pushMatrix()
        graphics.pose().translate((at.left() - x).toFloat(), (at.top() - y).toFloat())
        draw.run()
        graphics.pose().popMatrix()
    }

    private fun stack(
        canvas: Canvas,
        zone: Zone,
        entries: List<Entry>,
        zones: Map<Zone, List<Entry>>,
        inMenu: Boolean,
        covered: Boolean,
    ) {
        // A menu has all parts in their columns, also those that you placed.
        entries.forEach { it.part.isPlaced = false }
        val width = canvas.graphics.guiWidth()
        val screenBottom = canvas.graphics.guiHeight()
        val hasStrip = Zone.STRIP in parts
        val strip = if (ChatBox.isOpen) null else parts[Zone.STRIP]?.firstOrNull()?.part
        val right = width - MARGIN - (zones[Zone.RIGHT]?.maxOf { size(it.part, it.part.width, canvas) + GAP } ?: 0)
        var y = when (zone) {
            Zone.LEFT -> maxOf(LEFT_TOP, zones[Zone.CORNER]?.maxOf { below(it.part, canvas) } ?: 0)
            Zone.CORNER, Zone.NOTES, Zone.TOP -> MARGIN
            Zone.ALERT -> screenBottom / 4
            Zone.OVER -> 0
            Zone.STRIP -> screenBottom - STRIP_HEIGHT
            else -> screenBottom - if (hasStrip || ChatBox.isOpen) STRIP_HEIGHT + 3 else MARGIN
        }
        // The first of a column always shows; the others only while there is room for them.
        val end = when (zone) {
            Zone.LEFT -> screenBottom - LEAST_CHAT
            Zone.NOTES -> rightTop
            else -> Int.MAX_VALUE
        }
        val top0 = y
        for (entry in entries) {
            Perf.run(entry.scope, Cost.FRAME) {
                val part = entry.part
                val nested = strip != null && part.inStrip && strip.gapEnd - strip.gapStart >= part.width
                val scale = if (nested) 1f else part.layout.scale(canvas.guiScale)
                // Without room in the strip it would lie on the menu.
                val staysInMenu = (part.layout.menus?.value ?: part.inMenus) &&
                    (nested || strip == null || !part.inStrip)
                val canShow = !(covered && !nested && zone != Zone.OVER && zone != Zone.STRIP) &&
                    (!inMenu || staysInMenu) && part.layout.isHere
                entry.look(canShow, scale)
                if (!entry.isShown && !entry.isSample) return@run
                val height = entry.height
                val partWidth = entry.width
                val middle = (width - partWidth) / 2
                val x = when (zone) {
                    Zone.LEFT, Zone.CORNER, Zone.LOW -> {
                        MARGIN
                    }

                    Zone.ALERT, Zone.TOP -> {
                        middle
                    }

                    // On a narrow screen the middle gives way to the others.
                    Zone.MIDDLE -> {
                        if (nested) {
                            middle.coerceAtMost(strip.gapEnd - partWidth).coerceAtLeast(strip.gapStart)
                        } else {
                            minOf(middle, right - partWidth)
                        }
                    }

                    Zone.RIGHT, Zone.NOTES -> {
                        width - partWidth - MARGIN
                    }

                    else -> {
                        0
                    }
                }
                val top = when {
                    nested -> screenBottom - STRIP_HEIGHT + (STRIP_HEIGHT + 2 - height) / 2
                    zone in UPWARD -> y - height
                    else -> y
                }
                val want = ScreenRectangle(x, top, partWidth, height)
                val isFixed = nested || zone == Zone.STRIP || zone == Zone.OVER
                val at = if (isFixed || placed.isEmpty() || inMenu) {
                    want.takeIf { y == top0 || y + height <= end }
                } else {
                    around(entry, want, zone, y, if (y == top0) Int.MAX_VALUE else end, canvas, scale)
                }
                if (at != null) {
                    if (zone == Zone.LEFT) leftBottom = at.bottom()
                    if (zone == Zone.LOW) lowBottom = screenBottom - at.top() + 3
                    if (zone == Zone.RIGHT) rightTop = at.top() - GAP
                    if (!isFixed) taken[part] = at
                    draw(canvas, entry, at, scale)
                    if (!nested) y = if (zone in UPWARD) at.top() - GAP else at.bottom() + GAP
                }
            }
        }
    }

    /** Where a part of a column goes when parts that you placed stand in its way. */
    private fun around(
        entry: Entry,
        want: ScreenRectangle,
        zone: Zone,
        y: Int,
        end: Int,
        canvas: Canvas,
        scale: Float,
    ): ScreenRectangle? {
        val limit = limit(canvas.graphics.guiWidth(), canvas.graphics.guiHeight())
        // Nearly always nothing is in its way.
        val isInside = want.top() >= limit.top() && want.bottom() <= minOf(end, limit.bottom())
        if (isInside && taken.values.none(want::overlaps)) return want
        val least = entry.part.least?.let { minOf(want.height(), ceil(it * scale).toInt()) } ?: want.height()
        val others = taken.values.toList()
        if (zone in UPWARD) return Places.clear(want, true, limit.top(), y, least, others)
        return Places.clear(want, false, y, minOf(end, limit.bottom()), least, others)
            // The middle of the screen has room on both sides.
            ?: if (zone == Zone.ALERT) Places.clear(want, true, limit.top(), y, least, others) else null
    }

    /** Where the left column can start under a part in the corner. */
    private fun below(part: HudPart, canvas: Canvas) =
        if (part.layout.isHere && part.reserved > 0) MARGIN + size(part, part.reserved, canvas) + GAP else 0

    private fun size(part: HudPart, length: Int, canvas: Canvas) =
        ceil(length * part.layout.scale(canvas.guiScale)).toInt()

    // Four lines of chat, the goal line and the strip.
    private const val LEAST_CHAT = 74

    // Both boxes of the chat, with their names.
    private const val ENOUGH_CHAT = 62
    private const val LONGEST_FRAME = 0.1f

    /** The frame of a part that was never seen. */
    private const val SAMPLE_WIDTH = 120
    private const val SAMPLE_HEIGHT = 18
    private const val TEXT_HEIGHT = 9
    private val DRAW_ORDER = listOf(
        Zone.STRIP,
        Zone.CORNER,
        Zone.LEFT,
        Zone.LOW,
        Zone.MIDDLE,
        Zone.RIGHT,
        Zone.NOTES,
        Zone.TOP,
        Zone.ALERT,
        Zone.OVER,
    )
    private val UPWARD = setOf(Zone.LOW, Zone.MIDDLE, Zone.RIGHT)
}

fun Scope.show(part: HudPart) = Hud.show(this, part)

fun Scope.hide(vararg vanilla: Identifier) = Hud.hide(this, *vanilla)
