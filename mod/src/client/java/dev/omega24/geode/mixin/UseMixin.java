package dev.omega24.geode.mixin;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A right click with the held item. Most abilities of Hypixel look like nothing to the game, so its
 * answer says little.
 */
@Mixin(MultiPlayerGameMode.class)
abstract class UseMixin {
    /** Before the server hears of it. */
    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
    private void geode$usesOn(
            LocalPlayer player,
            InteractionHand hand,
            BlockHitResult hit,
            CallbackInfoReturnable<InteractionResult> info) {
        if (!HotReloader.mixinCalls.spare().usesBlock(hand, hit)) {
            info.setReturnValue(InteractionResult.FAIL);
        }
    }

    @Inject(method = "useItem", at = @At("RETURN"))
    private void geode$use(
            Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> info) {
        HotReloader.mixinCalls.used(player, hand);
    }

    @Inject(method = "useItemOn", at = @At("RETURN"))
    private void geode$useOn(
            LocalPlayer player,
            InteractionHand hand,
            BlockHitResult hit,
            CallbackInfoReturnable<InteractionResult> info) {
        if (hand == InteractionHand.MAIN_HAND) {
            HotReloader.mixinCalls.usedBlock(hit.getBlockPos());
        }
        HotReloader.mixinCalls.used(player, hand);
    }
}
