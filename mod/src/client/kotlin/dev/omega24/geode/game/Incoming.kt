package dev.omega24.geode.game

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.log
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.network.protocol.BundlePacket
import net.minecraft.network.protocol.Packet
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.player.Player

/** What the game tells Geode. All of it arrives on the main thread. */
object Incoming {
    /** Each packet from the server, after the game has used it. */
    val packet = Signal<Packet<*>>()

    /** The name of a key that went down while no screen is open, such as `key.keyboard.f9`. */
    val key = Signal<String>()

    /** The hotbar slot of the item that you just used with a right click. */
    val used = Signal<Int>()

    /** The block that you just clicked with the right button. */
    val usedBlock = Signal<BlockPos>()
    val tick = Signal<Minecraft>()

    /** The world changed; null when you left the server. */
    val world = Signal<ClientLevel?>()
    val hud = Signal<GuiGraphicsExtractor>(dev.omega24.geode.core.Cost.FRAME)

    /** Whether the key with this name is down, while no screen is open. */
    fun isHeld(key: String): Boolean {
        if (key.isEmpty() || Minecraft.getInstance().gui.screen() != null) return false
        val code = InputConstants.getKey(key)
        return code.type == InputConstants.Type.KEYBOARD && InputConstants.isKeyDown(code.value)
    }

    fun handled(packet: Packet<*>) {
        try {
            if (packet is BundlePacket<*>) packet.subPackets().forEach(this.packet::send) else this.packet.send(packet)
        } catch (e: Exception) {
            // Never let our mistake look like a broken packet: the game would disconnect.
            log.error("A packet reader failed", e)
        }
    }

    fun used(player: Player, hand: InteractionHand) {
        if (hand == InteractionHand.MAIN_HAND && !player.mainHandItem.isEmpty) used.send(player.inventory.selectedSlot)
    }

    fun key(event: KeyEvent) {
        if (Minecraft.getInstance().gui.screen() == null) key.send(InputConstants.getKey(event).name)
    }
}
