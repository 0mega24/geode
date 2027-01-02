package dev.omega24.geode.game

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.log
import net.hypixel.modapi.packet.ClientboundHypixelPacket
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonInfo
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.network.protocol.BundlePacket
import net.minecraft.network.protocol.Packet
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.player.Player

/** What the game tells Geode. All of it arrives on the main thread. */
object GameEvents {
    /** Each packet from the server, after the game has used it. Who wants only some kinds listens to [PacketListeners]. */
    val packet = Signal<Packet<*>>()

    /** What Hypixel tells mods by its own Mod API. On another server nothing comes. */
    val hypixel = Signal<ClientboundHypixelPacket>()

    /**
     * The name of a key or mouse button that went down while no screen is open, such as `key.keyboard.f9`. Never one
     * of [Keys.control].
     */
    val key = Signal<String>()

    /** You let go of a key whose press was kept with [OneActionPerPress.keep]. */
    val letGo = Signal<String>()
    private var isTaken = false
    private var hidesLetter = false
    private val mouseDown = HashSet<String>()

    /** The hotbar slot of the item that you just used with a right click. */
    val used = Signal<Int>()

    /** The block that you just clicked with the right button. */
    val usedBlock = Signal<BlockPos>()
    val tick = Signal<Minecraft>()

    /** The world changed; null when you left the server. */
    val world = Signal<ClientLevel?>()
    val hud = Signal<GuiGraphicsExtractor>(dev.omega24.geode.core.Cost.FRAME)

    /** Whether this key of ours is down, while no screen is open. */
    fun isHeld(key: String) =
        Minecraft.getInstance().gui.screen() == null && isDown(key) && Keys.control(key) == null

    /** The same, also in a menu. */
    fun isDown(key: String): Boolean {
        if (key.isEmpty()) return false
        val code = Kind.Key.find(key) ?: return false
        return if (code.type == InputConstants.Type.MOUSE) key in mouseDown else InputConstants.isKeyDown(code.value)
    }

    fun handled(packet: Packet<*>) {
        try {
            if (packet is BundlePacket<*>) packet.subPackets().forEach(::pass) else pass(packet)
        } catch (e: Exception) {
            // Never let our mistake look like a broken packet: the game would disconnect.
            log.error("A packet reader failed", e)
        }
    }

    private fun pass(packet: Packet<*>) {
        this.packet.send(packet)
        PacketListeners.send(packet)
    }

    fun used(player: Player, hand: InteractionHand) {
        if (hand == InteractionHand.MAIN_HAND && !player.mainHandItem.isEmpty) used.send(player.inventory.selectedSlot)
    }

    /** For whoever hears [key]: the game does not get this key, nor the letter that it writes. */
    fun takeKey() {
        isTaken = true
    }

    /** Returns true when the game must not see it. */
    fun down(event: KeyEvent) = down(InputConstants.getKey(event).name).also { hidesLetter = it }

    fun down(button: MouseButtonInfo): Boolean {
        val name = InputConstants.Type.MOUSE
            .getOrCreate(button.button())
            .name
        mouseDown += name
        return down(name)
    }

    private fun down(name: String): Boolean {
        isTaken = false
        // No key of ours may act on one that you walk or fight with, so nobody hears of those.
        if (Minecraft.getInstance().gui.screen() == null && Keys.control(name) == null) key.send(name)
        return isTaken
    }

    fun up(event: KeyEvent) {
        hidesLetter = false
        up(InputConstants.getKey(event).name)
    }

    fun up(button: MouseButtonInfo) {
        val name = InputConstants.Type.MOUSE
            .getOrCreate(button.button())
            .name
        mouseDown -= name
        up(name)
    }

    private fun up(name: String) {
        if (!OneActionPerPress.wasKept(name)) return
        OneActionPerPress.begin()
        try {
            letGo.send(name)
        } finally {
            OneActionPerPress.end()
        }
    }

    fun hidesLetter() = hidesLetter
}
