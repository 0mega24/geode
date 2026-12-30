package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import dev.omega24.geode.engine.Boot;

import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.Equippable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Optional;

@Mixin(HumanoidArmorLayer.class)
abstract class ArmorMixin {
    @WrapOperation(
            method = "renderArmorPiece",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/world/item/equipment/Equippable;assetId()Ljava/util/Optional;"))
    private Optional<ResourceKey<EquipmentAsset>> geode$armor(
            Equippable piece,
            Operation<Optional<ResourceKey<EquipmentAsset>>> get,
            @Local(argsOnly = true) ItemStack stack) {
        return Boot.ports.armor(stack, get.call(piece));
    }
}
