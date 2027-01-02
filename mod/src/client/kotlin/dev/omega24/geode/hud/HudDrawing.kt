package dev.omega24.geode.hud

import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Perf
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.mixin.MenuSizeAccessor
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.util.Util

/** Draws the HUD once in each frame: when, in which order, and what is left out for what is open. */
object HudDrawing {
    private var lastFrame = 0L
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

    internal fun drawLast(graphics: GuiGraphicsExtractor) {
        if (!isDrawn && !isElsewhere()) draw(graphics)
        isDrawn = false
    }

    /** All of it as it stands on the screen, for a screen that shows it smaller. */
    fun picture(graphics: GuiGraphicsExtractor) = draw(graphics)

    private fun isElsewhere() = (Minecraft.getInstance().gui.screen() as? CoversHud)?.hasPicture == true

    /** Whether a screen is open that is no menu of the server, no chat and not ours, such as the list of mods. */
    private fun isForeign(screen: Screen?) = screen != null &&
        screen !is AbstractContainerScreen<*> &&
        screen !is ChatScreen &&
        screen !is Clickable

    private fun secondsSinceLast(): Float {
        val now = Util.getNanos()
        return ((now - lastFrame) / 1e9f).coerceIn(0f, LONGEST_FRAME).also { lastFrame = now }
    }

    private fun draw(graphics: GuiGraphicsExtractor) {
        GameEvents.hud.send(graphics)
        ChatBox.wrap()
        val game = Minecraft.getInstance()
        val seconds = secondsSinceLast()
        GameHud.pulse?.step(seconds, game.window.guiScale)
        ChatRoom.clear()
        Hud.clear()
        val screen = game.gui.screen()
        if (!Boards.place.inSkyBlock || Hud.parts.isEmpty() || isForeign(screen)) return ChatInput.clear()
        val over = Hud.parts[Zone.OVER].orEmpty()
        val isCovered = VanillaHud.isCoveredBy(screen) || over.any { it.part.visible && it.part.isAlone }
        val canvas = Canvas(graphics, game.font, game.window.guiScale, seconds)
        val frame = HudFrame(canvas, screen is AbstractContainerScreen<*>, isCovered)
        ZoneColumns.begin(frame, screen as? MenuSizeAccessor)
        ArrangedFor.look(frame)
        Behind.read(game)
        if (!frame.isInMenu && !isCovered) OwnPlaces.draw(frame)
        drawInGamePlaces(frame)
        Strip.isHidden = ChatInput.isOnStrip || over.any { it.part.hidesStrip && it.part.visible }
        drawZones(frame)
        ChatInput.look(frame)
        ChatRoom.betweenPlaced(frame)
    }

    /** What stands where the game has it. The columns go around what is ours of it, and know the rest. */
    private fun drawInGamePlaces(frame: HudFrame) {
        for (entry in Hud.parts[Zone.GAME].orEmpty()) {
            val part = entry.part
            if (part.layout.free != null) continue
            Perf.run(entry.scope, Cost.FRAME) {
                part.isPlaced = false
                entry.look(part.layout.isHere, frame.canvas.guiScale)
                if ((!entry.isShown && !entry.isSample) || GameHud.hasNoRoom(part)) return@run
                val at = GameHud.home(entry, frame.canvas.graphics)
                if (part !is GamePart) Hud.taken[part] = at
                if (part !is GamePart || GameHud.pulse != null) return@run frame.draw(entry, at)
                Hud.drawn[part] = at
                Hud.seen?.invoke(part)
            }
        }
    }

    private fun drawZones(frame: HudFrame) {
        val hasList = frame.isInMenu && RecipeViewer.hasList()
        for (zone in DRAW_ORDER) {
            if (zone == Zone.LEFT) ChatRoom.standOn(ChatRoom.overMiddle, frame)
            if ((hasList && zone in UNDER_LIST) || isUnderChat(zone)) continue
            frame.zones[zone]?.let { draw(frame, zone, it) }
            if (zone != Zone.MIDDLE) continue
            if (frame.isMoved) ChatRoom.besideMiddle(frame, frame.zones[zone].orEmpty())
            if (!ChatBox.isOurs) ChatRoom.lowBottom = maxOf(ChatRoom.lowBottom, ChatRoom.lowFloor)
        }
    }

    /** You need the left side for the chat while you write. */
    private fun isUnderChat(zone: Zone) =
        zone in UNDER_CHAT && ChatBox.isOurs && (ChatBox.isOpen || (zone == Zone.LEFT && ChatBox.isTall))

    private fun draw(frame: HudFrame, zone: Zone, entries: List<PlacedPart>) {
        for (entry in entries) entry.part.isPlaced = false
        if (zone == Zone.STRIP) return Strip.draw(frame, entries)
        if (zone == Zone.OVER) return drawOver(frame, entries)
        ZoneColumns.draw(frame, zone, entries)
    }

    private fun drawOver(frame: HudFrame, entries: List<PlacedPart>) {
        for (entry in entries) {
            Perf.run(entry.scope, Cost.FRAME) {
                entry.lookWhole(frame)
                if (entry.isShown) frame.draw(entry, ScreenRectangle(0, 0, entry.width, entry.height))
            }
        }
    }

    private const val LONGEST_FRAME = 0.1f

    /** What matters more comes first, and the others go around it. The strip is first, because others ask it for room. */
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
    internal val UNDER_CHAT = setOf(Zone.LEFT, Zone.LOW)
    private val UNDER_LIST = setOf(Zone.NOTES, Zone.RIGHT)
}
