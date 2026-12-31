package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The name that shows for a moment when you take another item in your hand. */
@Mixin(Hud.class)
abstract class HeldNameMixin {
    @WrapOperation(
            method = "extractSelectedItemName",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/world/item/ItemStack;getHoverName()Lnet/minecraft/network/chat/Component;"))
    private Component geode$name(ItemStack stack, Operation<Component> get) {
        return HotReloader.mixinCalls.itemName(stack, get.call(stack));
    }
}
