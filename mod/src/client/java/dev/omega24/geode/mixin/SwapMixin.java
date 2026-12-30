package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.omega24.geode.engine.Boot;

import net.minecraft.client.player.FirstPersonHandsAndItems;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(FirstPersonHandsAndItems.class)
abstract class SwapMixin {
    @ModifyReturnValue(method = "shouldInstantlyReplaceVisibleItem", at = @At("RETURN"))
    private boolean geode$stay(boolean atOnce, ItemStack old, ItemStack now, LocalPlayer player) {
        return atOnce || Boot.ports.isSameItem(old, now);
    }
}
