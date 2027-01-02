package dev.omega24.geode.game

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import dev.omega24.geode.core.Dates
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.FilledMenu
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.SavedItems
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import net.minecraft.client.Minecraft
import net.minecraft.client.entity.ClientMannequin
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack

/** You, in other clothes. After DisplayEntityPlayer of SkyCubed (MIT). */
class Doll(level: ClientLevel, private val player: LocalPlayer, private val armor: List<ItemStack>) :
    ClientMannequin(level, Minecraft.getInstance().playerSkinRenderCache()) {
    init {
        // The game wants a number for each entity; those of a server are never negative.
        id = nextId--
    }

    override fun getItemBySlot(slot: EquipmentSlot): ItemStack = when (slot) {
        EquipmentSlot.HEAD -> armor.getOrNull(0)
        EquipmentSlot.CHEST -> armor.getOrNull(1)
        EquipmentSlot.LEGS -> armor.getOrNull(2)
        EquipmentSlot.FEET -> armor.getOrNull(3)
        else -> null
    } ?: ItemStack.EMPTY

    override fun getSkin() = player.skin

    override fun shouldShowName() = false

    override fun belowNameDisplay(): Component? = null

    /** All numbers are places on the screen. It looks at the mouse. */
    fun draw(graphics: GuiGraphicsExtractor, at: ScreenRectangle, mouseX: Int, mouseY: Int) =
        InventoryScreen.extractEntityInInventoryFollowsMouse(
            graphics,
            at.left(),
            at.top(),
            at.right(),
            at.bottom(),
            // In the inventory of the game it is 30 for a field of 49 by 70.
            minOf(at.width() * 30 / 46, at.height() * 30 / 68),
            0.0625f,
            mouseX.toFloat(),
            mouseY.toFloat(),
            this,
        )

    private companion object {
        var nextId = -1000
    }
}
