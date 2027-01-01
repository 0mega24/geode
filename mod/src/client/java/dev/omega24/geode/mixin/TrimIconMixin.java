package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.renderer.item.properties.select.TrimMaterialProperty;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.trim.ArmorTrim;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The picture of armor in a slot; {@link TrimMixin} is for where it is worn. */
@Mixin(TrimMaterialProperty.class)
abstract class TrimIconMixin {
    @WrapOperation(
            method =
                    "get(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/world/entity/LivingEntity;ILnet/minecraft/world/item/ItemDisplayContext;)Lnet/minecraft/resources/ResourceKey;",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/world/item/ItemStack;get(Lnet/minecraft/core/component/DataComponentType;)Ljava/lang/Object;"))
    private Object geode$trim(ItemStack stack, DataComponentType<?> type, Operation<Object> get) {
        return HotReloader.mixinCalls.trim(stack, (ArmorTrim) get.call(stack, type));
    }
}
