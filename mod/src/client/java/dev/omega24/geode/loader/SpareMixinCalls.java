package dev.omega24.geode.loader;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.blockentity.state.SkullBlockRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Places of the game that parts to come need, so that those come without a restart. */
public interface SpareMixinCalls {
    SpareMixinCalls NONE = new SpareMixinCalls() {};

    default boolean drawsMenuBack(AbstractContainerScreen<?> screen) {
        return true;
    }

    /** Before the game takes over what the server says about a block. */
    default void blockSaid(ClientLevel level, BlockPos at, BlockState now) {}

    default boolean makesDust(BlockPos at) {
        return true;
    }

    /** The block whose picture it has. Asked by the threads that build the world. */
    default BlockState looksLike(BlockState block) {
        return block;
    }

    default void sent(Packet<?> packet) {}

    default boolean usesBlock(InteractionHand hand, BlockHitResult hit) {
        return true;
    }

    default void held(int slot) {}

    /** Once for each picture; what is changed in it is what you see. */
    default void fog(FogData fog) {}

    default boolean drawsHead(EntityRenderState wearer) {
        return true;
    }

    default boolean drawsSkull(SkullBlockRenderState skull) {
        return true;
    }

    /** In each frame while ReplayMod records; false when we show it ourselves. */
    default boolean drawsRecordingSign(boolean isPaused, long millis) {
        return true;
    }
}
