package dev.omega24.geode.mixin;

import dev.omega24.geode.engine.Boot;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The drop key while no menu is open. */
@Mixin(MultiPlayerGameMode.class)
abstract class DropMixin {
    @Inject(method = "dropItem", at = @At("HEAD"), cancellable = true)
    private void geode$drop(LocalPlayer player, boolean all, CallbackInfo info) {
        if (Boot.ports.keeps(player.getMainHandItem(), player.getInventory().getSelectedSlot())) {
            info.cancel();
        }
    }
}
