package dev.omega24.geode.hud

import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Settings
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Incoming
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier

/** Fixed places on the screen. Parts in one zone stack and zones do not touch, so nothing can overlap. */
enum class Zone {
    /** Top to bottom at the left edge. */
    LEFT,

    /** Bottom to top in the middle. */
    MIDDLE,

    /** Bottom to top at the right edge. */
    RIGHT,

    /** One line over the full width, at the very bottom. */
    STRIP,
}

/**
 * One thing on the HUD. It says how big it is and draws itself from 0,0; the zone decides where that is.
 * Text and widths belong in fields that change when the data does, not in [draw].
 */
abstract class HudPart(val name: String, val zone: Zone, val order: Int) {
    abstract val width: Int
    abstract val height: Int
    open val visible get() = true

    /** Whether "text only" makes sense for this part. */
    open val hasCard get() = false
    var card = true
        internal set

    abstract fun Canvas.draw()
}

/** What a part draws with. */
class Canvas(val graphics: GuiGraphicsExtractor, val font: Font, val guiScale: Int) {
    fun fill(x: Int, y: Int, width: Int, height: Int, color: Int) = graphics.fill(x, y, x + width, y + height, color)

    fun text(text: Component, x: Int, y: Int, color: Int = Theme.text) = graphics.text(font, text, x, y, color, true)

    fun text(text: String, x: Int, y: Int, color: Int = Theme.text) = graphics.text(font, text, x, y, color, true)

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

    /** About three quarters of the normal size, but always whole screen pixels, so it stays sharp. */
    fun smallTextRight(text: String, right: Int, bottom: Int, color: Int = Theme.text) {
        val scale = (guiScale * 0.75f).toInt().coerceAtLeast(1) / guiScale.toFloat()
        at(right - font.width(text) * scale, bottom - 8 * scale, scale) { text(text, 0, 0, color) }
    }

    inline fun at(x: Float, y: Float, scale: Float = 1f, draw: () -> Unit) {
        graphics.pose().pushMatrix()
        graphics.pose().translate(x, y)
        graphics.pose().scale(scale, scale)
        draw()
        graphics.pose().popMatrix()
    }

    /** The one tile: flat, with a thin edge. Its corners are cut in [cut] steps. */
    fun tile(
        width: Int,
        height: Int,
        fill: Int = Theme.card,
        edge: Int = Theme.cardEdge,
        lowEdge: Int = edge,
        cut: Int = 2,
    ) {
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

    /** A thin line that is filled up to [share]. */
    fun meter(x: Int, y: Int, width: Int, share: Float, color: Int) {
        // A bit thicker than one game pixel, so it is counted in screen pixels.
        at(x.toFloat(), y.toFloat(), 1f / guiScale) {
            fill(0, 0, width * guiScale, guiScale + 1, Theme.meter)
            fill(0, 0, (width * guiScale * share).toInt(), guiScale + 1, color)
        }
    }
}

object Hud {
    const val STRIP_HEIGHT = 15
    private const val MARGIN = 4
    private const val GAP = 4

    // The pickups stand above the left column.
    private const val LEFT_TOP = 42

    private class Entry(val part: HudPart, val scope: Scope)

    private var parts = emptyMap<Zone, List<Entry>>()
    private val hidden = HashMap<Identifier, Int>()
    private lateinit var settings: Settings

    internal fun start(settings: Settings) {
        this.settings = settings
        val vanilla =
            with(VanillaHudElements::class.java) {
                fields.filter { it.type == Identifier::class.java }.map { it.get(null) as Identifier }
            }
        for (id in vanilla) {
            HudElementRegistry.replaceElement(id) { old ->
                { graphics, delta -> if (!covers(id)) old.extractRenderState(graphics, delta) }
            }
        }
    }

    private fun covers(vanilla: Identifier) = Boards.place.inSkyBlock && vanilla in hidden

    /** Shows [part] while the module runs, in SkyBlock only. */
    fun show(scope: Scope, part: HudPart) {
        val entry = Entry(part, scope)
        if (part.hasCard) {
            val card = settings.switch("hud.${part.name}.card", true) { part.card = it }
            part.card = card.value
            scope.onStop(card::forget)
        }
        val all = parts.values.flatten()

        fun put(entries: List<Entry>) {
            parts = entries.sortedBy { it.part.order }.groupBy { it.part.zone }
        }
        put(all + entry)
        scope.onStop { put(parts.values.flatten() - entry) }
    }

    /** Takes a vanilla part off the screen while the module runs. */
    fun hide(scope: Scope, vararg vanilla: Identifier) {
        vanilla.forEach { hidden.merge(it, 1, Int::plus) }
        scope.onStop { vanilla.forEach { hidden.computeIfPresent(it) { _, n -> if (n == 1) null else n - 1 } } }
    }

    internal fun draw(graphics: GuiGraphicsExtractor) {
        Incoming.hud.send(graphics)
        if (!Boards.place.inSkyBlock || parts.isEmpty()) return
        val game = Minecraft.getInstance()
        val canvas = Canvas(graphics, game.font, game.window.guiScale)
        val bottom = graphics.guiHeight() - if (parts[Zone.STRIP] != null) STRIP_HEIGHT + 3 else MARGIN
        val right = graphics.guiWidth() - MARGIN - (parts[Zone.RIGHT]?.maxOf { it.part.width + GAP } ?: 0)
        for ((zone, entries) in parts) {
            var y = if (zone == Zone.LEFT) LEFT_TOP else bottom
            for (entry in entries) {
                val start = System.nanoTime()
                try {
                    val part = entry.part
                    if (part.visible) {
                        val height = part.height
                        val x =
                            when (zone) {
                                Zone.LEFT -> MARGIN

                                // On a narrow screen the middle gives way to the right.
                                Zone.MIDDLE -> minOf((graphics.guiWidth() - part.width) / 2, right - part.width)

                                Zone.RIGHT -> graphics.guiWidth() - part.width - MARGIN

                                Zone.STRIP -> 0
                            }
                        val top =
                            when (zone) {
                                Zone.LEFT -> y
                                Zone.STRIP -> graphics.guiHeight() - STRIP_HEIGHT
                                else -> y - height
                            }
                        canvas.at(x.toFloat(), top.toFloat()) { with(part) { canvas.draw() } }
                        y += if (zone == Zone.LEFT) height + GAP else -height - GAP
                    }
                } catch (e: Throwable) {
                    entry.scope.fail(e)
                }
                entry.scope.meter.add(Cost.FRAME, System.nanoTime() - start)
            }
        }
    }
}

fun Scope.show(part: HudPart) = Hud.show(this, part)

fun Scope.hide(vararg vanilla: Identifier) = Hud.hide(this, *vanilla)
