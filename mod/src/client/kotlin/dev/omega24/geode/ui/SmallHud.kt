package dev.omega24.geode.ui

import dev.omega24.geode.core.SettingGroup
import dev.omega24.geode.core.SettingPlaces
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.GamePart
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudDrawing
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.controls
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component

/** The highest that a part is on the page of its settings. */
private const val SIGHT = 90f

/** The largest place in the middle of [hole] with the shape of the window. */
internal fun CanvasScreen.small(hole: ScreenRectangle): ScreenRectangle {
    val scale = minOf(hole.width() / width.toFloat(), hole.height() / height.toFloat())
    val (wide, high) = (width * scale).toInt() to (height * scale).toInt()
    val (left, top) = hole.left() + (hole.width() - wide) / 2 to hole.top() + (hole.height() - high) / 2
    return ScreenRectangle(left, top, wide, high)
}

/** The real HUD, only smaller, without what the game draws. [click] gets the part that you click on. */
internal fun CanvasScreen.hud(
    graphics: GuiGraphicsExtractor,
    hole: ScreenRectangle,
    mouseX: Int,
    mouseY: Int,
    click: (HudPart) -> Unit,
) {
    val game = Minecraft.getInstance()
    val canvas = Canvas(graphics, game.font, game.window.guiScale, 0f)
    val at = small(hole)
    val scale = at.width() / width.toFloat()
    canvas.at(at.left().toFloat(), at.top().toFloat(), scale) { HudDrawing.picture(graphics) }
    val places = Hud.drawn
        .filter { (part, it) -> part !is GamePart && it.width() > 0 && it.height() > 0 }
        .toList()
        .sortedByDescending { (_, place) -> place.width() * place.height() }
        .mapNotNull { (part, place) ->
            val own = ScreenRectangle(
                at.left() + (place.left() * scale).toInt() - 1,
                at.top() + (place.top() * scale).toInt() - 1,
                (place.width() * scale).toInt() + 2,
                (place.height() * scale).toInt() + 2,
            )
            own.intersection(at)?.let { part to it }
        }
    for ((part, place) in places) {
        spot(place.left(), place.top(), place.width(), place.height()) { click(part) }
    }
    val (part, place) = places.lastOrNull { (_, place) -> place.containsPoint(mouseX, mouseY) } ?: return
    canvas.at(place.left().toFloat(), place.top().toFloat()) {
        canvas.tile(place.width(), place.height(), Theme.selected, Theme.accent, cut = 1)
    }
    graphics.setTooltipForNextFrame(game.font, Component.literal(part.title), mouseX, mouseY)
}

/** The group with the settings of this part. */
internal val HudPart.group: SettingGroup? get() {
    val place = SettingPlaces.of(layout.hidden.key) ?: SettingPlaces.of(Hud.owner(this).orEmpty())
    return SettingPlaces.find { it.title == place?.group }?.second
}

internal val HudPart.isSeen get() = this !is GamePart && visible && width > 0 && height > 0

/** [part] as it looks at this moment, in a frame. */
internal fun StyledComponents.sight(part: HudPart): Box {
    fun scale(wide: Int) = minOf(1f, (wide - 2f * Space.EDGE) / part.fullWidth, SIGHT / part.fullHeight)

    fun high(wide: Int) = (part.fullHeight * scale(wide)).toInt() + 2 * Space.EDGE
    return controls(::high) { _, wide ->
        val scale = scale(wide)
        tile(wide, high(wide), Theme.slot, Theme.accent, cut = 1)
        at((wide - part.fullWidth * scale) / 2, Space.EDGE.toFloat(), scale) { part(part) }
    }
}
