package dev.omega24.geode.hud

import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Settings
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Incoming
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

    /** Its name in the Move HUD screen. */
    open val title get() = name.replaceFirstChar(Char::uppercase)

    abstract val width: Int
    abstract val height: Int
    open val visible get() = true

    /** Whether "text only" makes sense for this part. */
    open val hasCard get() = false
    val card: Boolean get() = layout.card?.value != false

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
    private const val GAP = 4

    // The pickups stand above the left column.
    internal const val LEFT_TOP = 42

    /** Where the left column ends, from the top. */
    var leftBottom = 0
        private set

    /** Where the lowest line of the bottom left ends, from the bottom. */
    var lowBottom = STRIP_HEIGHT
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

    private class Entry(val part: HudPart, val scope: Scope)

    private var parts = emptyMap<Zone, List<Entry>>()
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
        part.layout = Layout(settings, scope, part)
        val all = parts.values.flatten()

        put(all + entry)
        scope.onStop { put(parts.values.flatten() - entry) }
    }

    private fun put(entries: List<Entry>) {
        parts =
            entries
                .sortedBy {
                    it.part.layout.row.value
                        .takeIf { row -> row >= 0 } ?: it.part.order
                }.groupBy { it.part.zone }
    }

    internal fun sort() = put(parts.values.flatten())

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
        val now = System.nanoTime()
        val seconds = ((now - lastFrame) / 1e9f).coerceIn(0f, LONGEST_FRAME)
        lastFrame = now
        leftBottom = 0
        lowBottom = STRIP_HEIGHT
        rightTop = graphics.guiHeight() - STRIP_HEIGHT
        drawn.clear()
        if (!Boards.place.inSkyBlock || parts.isEmpty()) return
        val game = Minecraft.getInstance()
        if (isForeign(game.gui.screen())) return
        val canvas = Canvas(graphics, game.font, game.window.guiScale, seconds)
        val inMenu = game.gui.screen() is AbstractContainerScreen<*>
        val covered =
            game.gui.screen() is CoversHud || parts[Zone.OVER]?.any { it.part.visible && it.part.isAlone } == true
        // The strip comes first, because others ask it for room.
        val hasList = inMenu && hasList()
        for (zone in DRAW_ORDER) {
            if (hasList && (zone == Zone.NOTES || zone == Zone.RIGHT)) continue
            // You need the left side for the chat while you write, and the line that you write is on the strip.
            if (ChatBox.isOpen && (zone == Zone.STRIP || (ChatBox.isOurs && zone == Zone.LOW))) continue
            if (ChatBox.isOurs && ChatBox.isTall && zone == Zone.LEFT) continue
            parts[zone]?.let { stack(canvas, zone, it, inMenu, covered) }
        }
    }

    private fun stack(canvas: Canvas, zone: Zone, entries: List<Entry>, inMenu: Boolean, covered: Boolean) {
        val width = canvas.graphics.guiWidth()
        val screenBottom = canvas.graphics.guiHeight()
        val hasStrip = Zone.STRIP in parts
        val strip = if (ChatBox.isOpen) null else parts[Zone.STRIP]?.firstOrNull()?.part
        val right = width - MARGIN - (parts[Zone.RIGHT]?.maxOf { size(it.part, it.part.width, canvas) + GAP } ?: 0)
        var y = when (zone) {
            Zone.LEFT -> LEFT_TOP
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
                val shown = !(covered && !nested && zone != Zone.OVER && zone != Zone.STRIP) &&
                    !(inMenu && !(part.layout.menus?.value ?: part.inMenus)) && part.layout.isHere && part.visible
                val height = if (shown) ceil(part.height * scale).toInt() else 0
                if (shown && (y == top0 || y + height <= end)) {
                    val partWidth = ceil(part.width * scale).toInt()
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
                                middle.coerceIn(strip.gapStart, strip.gapEnd - partWidth)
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
                    drawn[part] = ScreenRectangle(x, top, partWidth, height)
                    if (zone == Zone.LEFT) leftBottom = top + height
                    if (zone == Zone.LOW) lowBottom = screenBottom - top + 3
                    if (zone == Zone.RIGHT) rightTop = top - GAP
                    val (byX, byY) = lifted?.takeIf { it.first === part }?.let { it.second to it.third } ?: (0 to 0)
                    val isUnder =
                        panel?.let { (at, about) -> about !== part && at.overlaps(drawn.getValue(part)) } == true
                    if (!isUnder) {
                        canvas.at((x + byX).toFloat(), (top + byY).toFloat(), scale) { with(part) { canvas.draw() } }
                    }
                    seen?.invoke(part)
                    if (!nested) y += if (zone in UPWARD) -height - GAP else height + GAP
                }
            }
        }
    }

    private fun size(part: HudPart, length: Int, canvas: Canvas) =
        ceil(length * part.layout.scale(canvas.guiScale)).toInt()

    // Four lines of chat, the goal line and the strip.
    private const val LEAST_CHAT = 74
    private const val LONGEST_FRAME = 0.1f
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
