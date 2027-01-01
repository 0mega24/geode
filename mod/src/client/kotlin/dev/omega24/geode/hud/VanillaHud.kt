package dev.omega24.geode.hud

import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.StandsFor
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.resources.Identifier

/** Which parts of the HUD of the game are away in SkyBlock, and why. */
object VanillaHud {
    fun covers(vanilla: Identifier) = Boards.place.inSkyBlock &&
        (
            (vanilla in Hud.hidden && !isOnHotbar(vanilla)) || isSaid(vanilla) ||
                (vanilla == VanillaHudElements.CROSSHAIR && isCovered())
        )

    /** On a horse the XP bar of the game is that of the jump, which nothing else says. */
    private fun isSaid(vanilla: Identifier) = Hud.hasLevel && vanilla in EXPERIENCE &&
        (vanilla == VanillaHudElements.EXPERIENCE_LEVEL || Minecraft.getInstance().player?.jumpableVehicle() == null)

    /** The XP bar of the game stays with its hotbar, but for when the strip has one. */
    private fun isOnHotbar(vanilla: Identifier) = vanilla in EXPERIENCE && Hud.hasHotbar && !Hud.hasStrip

    /** Whether something of ours takes the middle of the screen. */
    private fun isCovered() =
        isCoveredBy(Minecraft.getInstance().gui.screen()) || Hud.parts[Zone.OVER]?.any { it.part.visible } == true

    internal fun isCoveredBy(screen: Screen?) = screen is CoversHud && !screen.hasPicture

    /** Whether a page of ours lies over the HUD, so that all below it would only look out. */
    val isPageOpen get() = Boards.place.inSkyBlock &&
        Minecraft
            .getInstance()
            .gui
            .screen()
            .let { it is StandsFor || it is CoversHud }

    /** Hearts, hotbar, XP, crosshair and texts of the game would look out from under a page. They keep their room. */
    fun isUnderPage(vanilla: Identifier) =
        (vanilla in UNDER_PAGE || vanilla in EXPERIENCE || vanilla in GameHud.ABOVE) && isPageOpen

    private val EXPERIENCE = setOf(
        VanillaHudElements.INFO_BAR,
        VanillaHudElements.INFO_BAR_FOREGROUND,
        VanillaHudElements.EXPERIENCE_LEVEL,
    )
    private val UNDER_PAGE = setOf(
        VanillaHudElements.HOTBAR,
        VanillaHudElements.CROSSHAIR,
        VanillaHudElements.OVERLAY_MESSAGE,
        VanillaHudElements.HELD_ITEM_TOOLTIP,
    )
}
