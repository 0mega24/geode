package dev.omega24.geode.mixin;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** What the server says about a block, and the dust of one that breaks. */
@Mixin(ClientLevel.class)
abstract class BlocksMixin {
    @Inject(method = "setServerVerifiedBlockState", at = @At("HEAD"))
    private void geode$said(BlockPos at, BlockState now, int flags, CallbackInfo info) {
        HotReloader.mixinCalls.spare().blockSaid((ClientLevel) (Object) this, at, now);
    }

    @Inject(method = "addDestroyBlockEffect", at = @At("HEAD"), cancellable = true)
    private void geode$broken(BlockPos at, BlockState block, CallbackInfo info) {
        if (!HotReloader.mixinCalls.spare().makesDust(at)) {
            info.cancel();
        }
    }

    @Inject(method = "addBreakingParticles", at = @At("HEAD"), cancellable = true)
    private void geode$breaking(BlockPos at, Direction side, BlockState block, CallbackInfo info) {
        if (!HotReloader.mixinCalls.spare().makesDust(at)) {
            info.cancel();
        }
    }
}
