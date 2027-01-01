package dev.omega24.geode.game

import dev.omega24.geode.core.Cost
import dev.omega24.geode.core.Signal
import dev.omega24.geode.core.Veto
import dev.omega24.geode.loader.SpareMixinCalls
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.renderer.blockentity.state.SkullBlockRenderState
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.client.renderer.fog.FogData
import net.minecraft.core.BlockPos
import net.minecraft.network.protocol.Packet
import net.minecraft.world.InteractionHand
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult

/**
 * What the game tells and asks at the places in [SpareMixinCalls]. With nobody listening nothing is made and nothing is done.
 * A [Veto] that is refused leaves out only that one thing.
 */
object MixinEvents : SpareMixinCalls {
    /** [was] is what you saw until now; the same as [now] when the server only agrees. */
    data class BlockSaid(val at: BlockPos, val was: BlockState, val now: BlockState)

    /** What ReplayMod does now; [millis] is how long the recording is. */
    data class Recording(val isPaused: Boolean, val millis: Long)

    data class BlockUse(val hand: InteractionHand, val hit: BlockHitResult)

    /** The picture of a chest or of your bag, with the dark behind it. */
    val menuBack = Veto<AbstractContainerScreen<*>>(Cost.FRAME)
    val blockSaid = Signal<BlockSaid>()

    /** The bits that fly off a block. */
    val dust = Veto<BlockPos>()

    /** Each packet that the game sends, only to read. */
    val sent = Signal<Packet<*>>()

    /** A right click on a block, before the server hears of it. */
    val blockUse = Veto<BlockUse>()

    /** The slot of the hotbar that is in your hand now. */
    val held = Signal<Int>()

    /** Once a picture; what you change in it is what you see. */
    val fog = Signal<FogData>(Cost.FRAME)

    /** The head or block that somebody wears. */
    val head = Veto<EntityRenderState>(Cost.FRAME)

    /** A head that stands as a block. */
    val skull = Veto<SkullBlockRenderState>(Cost.FRAME)

    /** The sign of ReplayMod at the top left. */
    val recordingSign = Veto<Recording>(Cost.FRAME)

    override fun drawsMenuBack(screen: AbstractContainerScreen<*>) = menuBack.ask(screen)

    override fun blockSaid(level: ClientLevel, at: BlockPos, now: BlockState) {
        blockSaid.sendIfHeard { BlockSaid(at.immutable(), level.getBlockState(at), now) }
    }

    override fun makesDust(at: BlockPos) = dust.ask(at)

    override fun looksLike(block: BlockState) = BlockLooks.of(block)

    override fun sent(packet: Packet<*>) {
        if (sent.isHeard && Minecraft.getInstance().isSameThread) sent.send(packet)
    }

    override fun usesBlock(hand: InteractionHand, hit: BlockHitResult) =
        !blockUse.isHeard || blockUse.ask(BlockUse(hand, hit))

    override fun held(slot: Int) = held.send(slot)

    override fun fog(fog: FogData) = this.fog.send(fog)

    override fun drawsHead(wearer: EntityRenderState) = head.ask(wearer)

    override fun drawsSkull(skull: SkullBlockRenderState) = this.skull.ask(skull)

    override fun drawsRecordingSign(isPaused: Boolean, millis: Long) =
        !recordingSign.isHeard || recordingSign.ask(Recording(isPaused, millis))
}
