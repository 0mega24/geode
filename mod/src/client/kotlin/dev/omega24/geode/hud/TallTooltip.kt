package dev.omega24.geode.hud

import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.OriginalMenu
import dev.omega24.geode.loader.SwappableListener
import dev.omega24.geode.mixin.TooltipTextAccessor
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner
import net.minecraft.util.FormattedCharSequence
import net.minecraft.util.Util
import kotlin.math.roundToInt

/**
 * How large a tooltip is and where it starts. One that does not fit above the strip gets smaller, down to half; when
 * that is not enough it starts at its top, and the mouse wheel moves it. A card of our own takes the place of those of
 * items, and the wheel is the same.
 */
object TallTooltip {
    /**
     * Draws the tooltip with these texts; false leaves it to the game. The texts of other mods are among them. It
     * stands [beside] what it is about; only one of a list of another mod is at the mouse.
     */
    fun interface Card {
        fun draw(
            graphics: GuiGraphicsExtractor,
            texts: List<FormattedCharSequence>,
            beside: Beside?,
            x: Int,
            y: Int,
        ): Boolean
    }

    /**
     * All in the pixels of the tooltip. [offset] is how far it is scrolled, [most] how far it can be. A card of [ours]
     * is in the pixels of the screen.
     */
    class Seen(
        val top: Int,
        val bottom: Int,
        val room: Int,
        val offset: Int,
        val most: Int,
        private val ours: Ours? = null,
    ) {
        val sides get() = ours?.sides
        val beside get() = ours?.beside
    }

    /** From its left edge to its right one, and the thing that it is [beside]. */
    class Ours(val sides: IntRange, val beside: Beside?)

    private var percent: () -> Int = { 100 }
    private var canScroll: () -> Boolean = { false }
    private var card: Card? = null
    private var owner: Scope? = null
    private val isOn get() = owner != null && Boards.place.inSkyBlock && !OriginalMenu.isShown

    /** With the part of a pixel: a touchpad sends steps smaller than one. */
    private var offset = 0f

    /** What the offset belongs to, and how far one notch of the wheel goes. */
    private var key: Any? = null
    private var step = STEP

    /** Whether the wheel can move one in this frame, and whether there was one in the last whole frame. */
    private var isTall = false
    private var wasTall = false

    /** The same for what scrolls under the mouse. */
    private var isOverList = false
    private var wasOverList = false

    /** Tests hear here where a tooltip is. */
    var seen: ((Seen) -> Unit)? = null

    /** The time for what moves in a tooltip; tests stop it here. */
    var millis: () -> Long = Util::getMillis

    fun own(scope: Scope, percent: () -> Int, canScroll: () -> Boolean, card: Card) {
        this.percent = percent
        this.canScroll = canScroll
        this.card = card
        owner = scope
        scope.onStop {
            owner = null
            this.card = null
        }
    }

    internal fun start() =
        SwappableListener.of(ScreenEvents.AFTER_INIT).register { _, _, _, _ ->
            offset = 0f
            isTall = false
            wasTall = false
            isOverList = false
            wasOverList = false
        }

    /** Only those at the mouse and ours: any other [positioner] is of another mod, which knows why. */
    fun draw(
        graphics: GuiGraphicsExtractor,
        lines: List<ClientTooltipComponent>,
        positioner: ClientTooltipPositioner,
        x: Int,
        y: Int,
    ): Boolean {
        val card = card.takeIf { isOn } ?: return false
        if (positioner !is Beside && positioner !is DefaultTooltipPositioner) return false
        val beside = positioner as? Beside ?: Beside.slot()
        // A picture among the lines, such as a bundle, only the game can draw.
        val texts = lines.map { (it as? TooltipTextAccessor)?.`geode$text`() ?: return false }
        var isDrawn = false
        Perf.run(owner ?: return false, Cost.FRAME) { isDrawn = card.draw(graphics, texts, beside, x, y) }
        return isDrawn
    }

    /** The strip stays free. */
    fun room(screenHeight: Int) = if (isOn && Hud.hasStrip) screenHeight - Hud.STRIP_HEIGHT else screenHeight

    fun size(room: Int, height: Int): Float {
        if (!isOn) return 1f
        val scale = Minecraft.getInstance().window.guiScale
        return dots(scale, percent(), room, height) / scale.toFloat()
    }

    /** Screen pixels for each pixel of the tooltip: only whole ones keep the letters sharp. */
    fun dots(guiScale: Int, percent: Int, room: Int, height: Int): Int {
        val least = (guiScale + 1) / 2
        val wanted = dots(guiScale, percent)
        return (wanted downTo least).firstOrNull { (height + 2 * EDGE) * it <= room * guiScale } ?: least
    }

    /** The same for a text that need not fit. */
    fun dots(guiScale: Int, percent: Int) =
        (guiScale * percent / 100f).roundToInt().coerceAtLeast((guiScale + 1) / 2)

    fun place(room: Int, height: Int, y: Int): Int {
        val most = height + 2 * EDGE - room
        val top = when {
            !isOn -> y

            most <= 0 -> maxOf(y, EDGE)

            !canScroll() -> y

            // Another height is another item.
            else -> EDGE - scroll(height, most, STEP)
        }
        seen?.invoke(Seen(top, top + height, room, EDGE - top, most))
        return top
    }

    /** How far the thing with this [key] is scrolled now, of [most]; one notch goes [step] far. Another starts anew. */
    fun scroll(key: Any?, most: Int, step: Int): Int {
        if (key != this.key) offset = 0f
        this.key = key
        this.step = step
        offset = offset.coerceIn(0f, most.toFloat())
        isTall = isTall || most > 0
        return offset.roundToInt()
    }

    /** Called once a frame: nobody says that a tooltip is gone. */
    fun frame() {
        wasTall = isTall
        isTall = false
        wasOverList = isOverList
        isOverList = false
    }

    /** Whatever scrolls under the mouse says so in each frame. The wheel is for that then, and with Alt for the tooltip. */
    fun giveWay() {
        isOverList = true
    }

    /** Returns true when the wheel belongs to the tooltip, also at its end: the menu below must not move then. */
    fun wheel(by: Double): Boolean {
        if (!wasTall || (wasOverList && !Minecraft.getInstance().hasAltDown())) return false
        val sensitivity = Minecraft
            .getInstance()
            .options
            .mouseWheelSensitivity()
            .get()
        offset -= (by * sensitivity * step).toFloat()
        return true
    }

    private const val STEP = 20
    private const val EDGE = 6
}
