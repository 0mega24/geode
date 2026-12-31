package dev.omega24.geode.mixin;

import com.mojang.blaze3d.vertex.PoseStack;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The head or block that a player or a mob wears. */
@Mixin(CustomHeadLayer.class)
abstract class HeadMixin {
    @Inject(
            method =
                    "submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;FF)V",
            at = @At("HEAD"),
            cancellable = true)
    private void geode$head(
            PoseStack pose,
            SubmitNodeCollector collector,
            int light,
            LivingEntityRenderState wearer,
            float yaw,
            float pitch,
            CallbackInfo info) {
        if (!HotReloader.mixinCalls.spare().drawsHead(wearer)) {
            info.cancel();
        }
    }
}
