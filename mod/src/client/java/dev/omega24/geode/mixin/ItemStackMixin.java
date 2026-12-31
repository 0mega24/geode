package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Only what you see: the hover name, which readers use, stays that of the server. */
@Mixin(ItemStack.class)
abstract class ItemStackMixin {
    @ModifyReturnValue(method = "getStyledHoverName", at = @At("RETURN"))
    private Component geode$name(Component name) {
        return HotReloader.mixinCalls.itemName((ItemStack) (Object) this, name);
    }

    @ModifyReturnValue(method = "hasFoil", at = @At("RETURN"))
    private boolean geode$glint(boolean glint) {
        return HotReloader.mixinCalls.glint((ItemStack) (Object) this, glint);
    }
}
