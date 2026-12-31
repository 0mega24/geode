package dev.omega24.geode.mixin;

import com.mojang.blaze3d.vertex.PoseStack;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.SkullBlockRenderer;
import net.minecraft.client.renderer.blockentity.state.SkullBlockRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A head that stands in the world as a block. */
@Mixin(SkullBlockRenderer.class)
abstract class SkullMixin {
    @Inject(
            method =
                    "submit(Lnet/minecraft/client/renderer/blockentity/state/SkullBlockRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("HEAD"),
            cancellable = true)
    private void geode$skull(
            SkullBlockRenderState skull,
            PoseStack pose,
            SubmitNodeCollector collector,
            CameraRenderState camera,
            CallbackInfo info) {
        if (!HotReloader.mixinCalls.spare().drawsSkull(skull)) {
            info.cancel();
        }
    }
}
