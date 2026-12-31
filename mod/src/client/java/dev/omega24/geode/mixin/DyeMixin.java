package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(DyedItemColor.class)
abstract class DyeMixin {
    @ModifyReturnValue(method = "getOrDefault", at = @At("RETURN"))
    private static int geode$dye(int color, ItemStack stack, int plain) {
        return HotReloader.mixinCalls.dye(stack, color);
    }
}
