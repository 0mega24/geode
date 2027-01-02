package dev.omega24.geode.hud

import dev.omega24.geode.game.ScreenTextReader
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStack
import kotlin.math.ceil

/** A part of the HUD that the game draws. In the Move HUD screen it is as ours are: you say where and how large. */
class GamePart(
    override val title: String,
    /** All that the game draws of it. */
    internal val shows: Set<Identifier>,
    /** How far its top is from the bottom of the screen in the game. */
    internal val top: Int,
    override val height: Int,
) : HudPart(title.lowercase().replace(" ", ""), Zone.GAME, top) {
    private val isLine = VanillaHudElements.OVERLAY_MESSAGE in shows

    /** Whether the chat goes by it. The line goes by the chat, as it comes and goes. */
    internal val holdsChat get() = isOfGame && !isLine
    private val first = shows.first()
    override val width get() = if (isLine) GameHud.lineWidth else GameHud.WIDE
    override val visible get() = if (isLine) width > 0 else !VanillaHud.covers(first)
    override val kind get() = PartKind.PICTURE
    override val comes get() = TEXT + (Style.SHADOW to "on")
    override val traits get() = listOf(Style.SIZE) + listOf(Style.SHADOW).filter { isLine } + Style.AWAY
    override val isOfGame get() = !isPlaced
    override val holdsItems = VanillaHudElements.HOTBAR in shows

    /** Where it stood in the last frame; the game draws it before ours are worked out. */
    internal var at: ScreenRectangle? = null

    internal val isAway get() = !layout.isHere || Behind.hides(this)

    override fun Canvas.draw() = Unit
}

/** What the game draws at the bottom of the screen, in the place and with the size that you chose. */
object GameHud {
    internal const val WIDE = 182
    internal const val TEXT_HEIGHT = 9
    private const val HOTBAR = 22
    private const val LEVEL = 12

    /** From the bottom of the screen to the top of what stands over the hearts: armor, or a second row of them. */
    private const val HEARTS = 49
    private const val TEN_HEARTS = 81

    /** The game puts more than two rows of hearts closer together, but at least [HEARTS_CLOSEST] from one to the next. */
    private const val HEARTS_HIGH = 10
    private const val HEARTS_CLOSEST = 3
    private const val TEN_HEARTS_HEALTH = 20f

    /** Those that the game has above its bars. They go up when a bar gets larger. */
    internal val ABOVE = setOf(
        VanillaHudElements.HEALTH_BAR,
        VanillaHudElements.ARMOR_BAR,
        VanillaHudElements.FOOD_BAR,
        VanillaHudElements.AIR_BAR,
        VanillaHudElements.MOUNT_HEALTH,
    )

    /** Colors and moves what shows your items; null while nobody asks for it. */
    var pulse: Pulse? = null

    /** Whether the list of effects beside the inventory is away. */
    var hidesEffects = true

    /** Whether the line that is drawn now has no shadow. */
    var isFlat = false
        private set

    internal var parts = emptyList<PlacedPart>()
        set(new) {
            field = new
            byId = new.flatMap { entry -> (entry.part as? GamePart)?.shows.orEmpty().map { it to entry } }.toMap()
        }
    private var byId = emptyMap<Identifier, PlacedPart>()
    internal val drawings = HashMap<Identifier, (GuiGraphicsExtractor, Runnable) -> Unit>()

    private var line: Component? = null

    /** How wide the line above the hotbar is. */
    internal var lineWidth = 0
        get() {
            val now = ScreenTextReader.left
            if (now !== line) {
                line = now
                field = now?.let(Minecraft.getInstance().font::width) ?: 0
            }
            return field
        }
        private set

    /** How high a bar is in its place in the game; 0 when you put it elsewhere. */
    private fun high(id: Identifier, usual: Int): Int {
        val entry = byId[id] ?: return usual
        return if (entry.part.layout.free != null) 0 else entry.height.takeIf { it > 0 } ?: usual
    }

    private val hotbar get() = high(VanillaHudElements.HOTBAR, HOTBAR)
    private val level get() = high(VanillaHudElements.INFO_BAR, LEVEL)

    /** How much higher the bars are than in the game: our strip lifts its hotbar, and the hearts stand on that. */
    private val rise get() = maxOf(hotbar - HOTBAR, 0) + maxOf(level - LEVEL, 0) +
        if (Hud.hasStrip && Hud.hasHotbar && hotbar > 0) Hud.STRIP_HEIGHT else 0

    /** How much of the bottom the hotbar takes, and the XP bar when it [hasLevel]; 0 when both are elsewhere. */
    internal fun high(hasLevel: Boolean) = when {
        hasLevel && level > 0 -> maxOf(hotbar, HOTBAR) + Space.NEAR + level
        hotbar > 0 -> hotbar + 3
        else -> 0
    }

    /** What the chat has to leave free of them. */
    internal fun block(width: Int, bottom: Int, hasLevel: Boolean): ScreenRectangle? {
        val high = if (hotbar > 0) hotbar else high(hasLevel)
        val id = if (hotbar > 0) VanillaHudElements.HOTBAR else VanillaHudElements.INFO_BAR
        val wide = maxOf(WIDE, byId[id]?.width ?: 0)
        return if (high > 0) ScreenRectangle((width - wide) / 2, bottom - high, wide, high) else null
    }

    /** The hearts of the game, which stand there also without its hotbar; null while they do not show. Right of them is food. */
    fun hearts(width: Int, height: Int): ScreenRectangle? {
        if (!hasHearts) return null
        val high = HEARTS + rise
        val isAlone = VanillaHud.covers(VanillaHudElements.FOOD_BAR) && Minecraft.getInstance().player?.vehicle == null
        return ScreenRectangle((width - WIDE) / 2, height - high, if (isAlone) TEN_HEARTS else WIDE, high)
    }

    /** From the bottom of the screen to the top of the hearts that are there now, without the armor above them. */
    internal fun heartsHigh(): Int {
        val player = Minecraft.getInstance().player
        if (!hasHearts || player == null) return 0
        val rows = ceil((maxOf(player.maxHealth, player.health) + player.absorptionAmount) / TEN_HEARTS_HEALTH).toInt()
        val apart = maxOf(HEARTS_HIGH - (rows - 2), HEARTS_CLOSEST)
        return HEARTS - HEARTS_HIGH + rise + (rows - 1).coerceAtLeast(0) * apart
    }

    /** As in the game the lines of the chat may be where the armor is, and then that is away. */
    private fun isUnderChat(vanilla: Identifier, graphics: GuiGraphicsExtractor): Boolean {
        if (vanilla != VanillaHudElements.ARMOR_BAR) return false
        val top = graphics.guiHeight() - heartsHigh() - HEARTS_HIGH
        val armor = ScreenRectangle((graphics.guiWidth() - WIDE) / 2, top, TEN_HEARTS, TEXT_HEIGHT)
        return ChatRoom.lines(graphics.guiHeight())?.overlaps(armor) == true
    }

    val hasHearts get() = Minecraft.getInstance().gameMode?.canHurtPlayer() == true &&
        !VanillaHud.covers(VanillaHudElements.HEALTH_BAR)

    /** Where a part stands as long as you did not move it. One that is ours stands beside the crosshair. */
    internal fun home(entry: PlacedPart, graphics: GuiGraphicsExtractor): ScreenRectangle {
        val width = graphics.guiWidth()
        val height = graphics.guiHeight()
        val part = entry.part as? GamePart
        val strip = if (Hud.hasStrip) Hud.STRIP_HEIGHT else 0
        val bottom = when {
            part == null -> (height + entry.height) / 2
            part.holdsItems -> height - strip
            VanillaHudElements.INFO_BAR in part.shows -> height - strip - maxOf(hotbar, HOTBAR) - Space.NEAR
            else -> shown(entry)?.let { return it } ?: (height - LINE_TOP + TEXT_HEIGHT - rise)
        }
        val left = if (part == null) width / 2 + BESIDE else width / 2 - entry.width / 2
        return entry.kept(left, bottom - entry.height)
    }

    /** No new one in each frame while nothing moves. */
    private fun PlacedPart.kept(left: Int, top: Int): ScreenRectangle {
        val was = home
        val isSame = was != null && was.left() == left && was.top() == top &&
            was.width() == width && was.height() == height
        return if (isSame) was else ScreenRectangle(left, top, width, height).also { home = it }
    }

    /** Where the line above the hotbar went around the others; null while it says nothing. */
    private fun shown(entry: PlacedPart) =
        if (entry.isShown) texts.getValue(VanillaHudElements.OVERLAY_MESSAGE).at else null

    /** In another window all of them start anew. */
    internal fun forget() {
        for (entry in parts) (entry.part as? GamePart)?.at = null
    }

    /** The game draws [vanilla] by itself; this puts it where it belongs. In Move HUD the keys stand over the name. */
    fun draw(vanilla: Identifier, graphics: GuiGraphicsExtractor, draw: Runnable) {
        val drawn = ours(vanilla, graphics, draw)
        val entry = byId[vanilla]
        val part = entry?.part as? GamePart
        if (part?.isAway == true || isUnderChat(vanilla, graphics)) return
        if (vanilla == VanillaHudElements.HELD_ITEM_TOOLTIP && EditedHud.panel != null) return
        isFlat = part?.look?.hasShadow == false
        val text = texts[vanilla]
        when {
            part?.layout?.free != null -> {
                moved(graphics, entry, part, drawn)
            }

            text != null -> {
                beside(vanilla, text, entry?.scale ?: 1f, graphics, drawn)
            }

            part != null -> {
                graphics
                    .from(part.left(graphics), part.top(graphics), home(entry, graphics), entry.scale, drawn)
            }

            vanilla == VanillaHudElements.HOTBAR && Hud.hasStrip -> {
                graphics.up(Hud.STRIP_HEIGHT, drawn)
            }

            vanilla in ABOVE && rise > 0 -> {
                graphics.up(rise, drawn)
            }

            else -> {
                drawn.run()
            }
        }
        isFlat = false
    }

    /** [draw], or what a module draws in its place; a hotbar that shakes is beside its place. */
    private fun ours(vanilla: Identifier, graphics: GuiGraphicsExtractor, draw: Runnable): Runnable {
        val own = drawings[vanilla]
        val sway = if (vanilla == VanillaHudElements.HOTBAR) pulse?.right ?: 0f else 0f
        return when {
            own != null -> Runnable { own(graphics, draw) }
            sway != 0f -> Runnable { graphics.moved(sway, 0f, draw) }
            else -> draw
        }
    }

    private fun GamePart.left(graphics: GuiGraphicsExtractor) = graphics.guiWidth() / 2 - width / 2

    private fun GamePart.top(graphics: GuiGraphicsExtractor) = graphics.guiHeight() - top

    /** A line of another length than in the last frame stays at its side of the room. */
    private fun moved(graphics: GuiGraphicsExtractor, entry: PlacedPart, part: GamePart, draw: Runnable) {
        var at = part.at ?: if (part.holdsItems) home(entry, graphics) else return
        val room = entry.room
        val side = part.layout.free?.side
        if (room != null && side != null && part.at != null) {
            val wide = ceil(part.width * entry.scale).toInt()
            val left = room.left() + side.start(room.width(), wide)
            at = ScreenRectangle(left, at.top(), wide, at.height())
        }
        EditedHud.liftedWith(part)?.let {
            at = ScreenRectangle(at.left() + it.x, at.top() + it.y, at.width(), at.height())
        }
        graphics.from(part.left(graphics), part.top(graphics), at, entry.scale, draw)
    }

    private fun GuiGraphicsExtractor.up(by: Int, draw: Runnable) = moved(0f, -by.toFloat(), draw)

    private fun GuiGraphicsExtractor.moved(x: Float, y: Float, draw: Runnable) {
        pose().pushMatrix()
        pose().translate(x, y)
        draw.run()
        pose().popMatrix()
    }

    /** What is drawn at [left] and [top] comes out at [at]. */
    private fun GuiGraphicsExtractor.from(left: Int, top: Int, at: ScreenRectangle, scale: Float, draw: Runnable) {
        if (left == at.left() && top == at.top() && scale == 1f) return draw.run()
        pose().pushMatrix()
        pose().translate(at.left().toFloat(), at.top().toFloat())
        pose().scale(scale, scale)
        pose().translate(-left.toFloat(), -top.toFloat())
        draw.run()
        pose().popMatrix()
    }

    /** A text of the game at the bottom, and where it was put for what it had to go around. */
    private class GameText(val top: Int) {
        /** The item that it names, and how wide that is. */
        private var of: ItemStack? = null
        private var width = 0
        var want: ScreenRectangle? = null
        var around = emptyList<ScreenRectangle>()
        var at: ScreenRectangle? = null

        fun widthOf(item: ItemStack): Int {
            if (item !== of) {
                of = item
                width = Minecraft.getInstance().font.width(item.hoverName)
            }
            return width
        }
    }

    private const val LINE_TOP = 72
    private const val BESIDE = 24
    private val texts = mapOf(
        VanillaHudElements.HELD_ITEM_TOOLTIP to GameText(59),
        VanillaHudElements.OVERLAY_MESSAGE to GameText(LINE_TOP),
    )

    /** Above the items that you placed elsewhere. */
    private fun overItems(width: Int, screen: Int): ScreenRectangle? {
        val items = Hud.placed.firstOrNull { it.part.holdsItems }?.let { Hud.drawn[it.part] } ?: return null
        val left = (items.left() + items.right() - width) / 2
        val most = maxOf(Hud.MARGIN, screen - width - Hud.MARGIN)
        val top = items.top() - HudPositions.GAP - TEXT_HEIGHT
        return ScreenRectangle(left.coerceIn(Hud.MARGIN, most), top, width, TEXT_HEIGHT)
    }

    /** The line goes up or down when the chat is in its place, and then it must not end on these. */
    private fun bars(width: Int, height: Int): List<ScreenRectangle> {
        val low = height - if (Hud.hasStrip) Hud.STRIP_HEIGHT else 0
        val hotbar = high(hasLevel = true)
            .takeIf { Hud.hasHotbar }
            ?.let { ScreenRectangle((width - WIDE) / 2, low - it, WIDE, it) }
        return listOfNotNull(hearts(width, height), hotbar)
    }

    /** Whether the line above the hotbar is not drawn, because all places are taken. */
    internal fun hasNoRoom(part: HudPart) = part is GamePart && VanillaHudElements.OVERLAY_MESSAGE in part.shows &&
        texts.getValue(VanillaHudElements.OVERLAY_MESSAGE).run { want != null && at == null }

    /** What else is in the way of a [text] that would be at [want]: the name of the item, and the chat left of it. */
    private fun othersOf(
        text: GameText,
        want: ScreenRectangle,
        lines: ScreenRectangle?,
        graphics: GuiGraphicsExtractor,
    ): List<ScreenRectangle> {
        val name = texts.getValue(VanillaHudElements.HELD_ITEM_TOOLTIP).takeIf { it !== text }?.at
        if (lines == null) return listOfNotNull(name)
        val chat = lines.takeIf { want.left() < it.right() }
        return listOfNotNull(name, chat) + bars(graphics.guiWidth(), graphics.guiHeight())
    }

    /**
     * The game draws the name of a new item in your hand and what is left of the action bar by itself, in the middle.
     * They go out of the way of what you placed, and the name goes along with the items.
     */
    private fun beside(id: Identifier, text: GameText, scale: Float, graphics: GuiGraphicsExtractor, draw: Runnable) {
        val game = Minecraft.getInstance()
        val player = game.player
        val lines = ChatRoom.lines(graphics.guiHeight())
        val isAlone = Hud.taken.isEmpty() && lines == null && rise == 0
        if ((isAlone && scale == 1f) || player == null) {
            text.want = null
            text.at = null
            return draw.run()
        }
        val isName = id == VanillaHudElements.HELD_ITEM_TOOLTIP
        val natural = if (isName) text.widthOf(player.mainHandItem) else lineWidth
        val width = ceil(natural * scale).toInt()
        val height = ceil(TEXT_HEIGHT * scale).toInt()
        // Without hearts the game puts the name lower.
        val top = graphics.guiHeight() - text.top + if (isName && game.gameMode?.canHurtPlayer() == false) 14 else 0
        val middle =
            ScreenRectangle(graphics.guiWidth() / 2 - width / 2, top + TEXT_HEIGHT - rise - height, width, height)
        val want = (if (isName) overItems(width, graphics.guiWidth()) else null)
            ?: ChatRoom.beside(middle, lines, graphics.guiWidth())
        val around = Hud.taken.values + othersOf(text, want, lines, graphics)
        if (want != text.want || around != text.around) {
            text.want = want
            text.around = around
            text.at = HudPositions.beside(want, around, Hud.limit(graphics.guiWidth(), graphics.guiHeight()))
        }
        // Without any room it is better not there than on something else.
        graphics.from(graphics.guiWidth() / 2 - natural / 2, top, text.at ?: return, scale, draw)
    }
}
