package dev.omega24.geode.mixin;

import com.mojang.blaze3d.vertex.PoseStack;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
abstract class OwnSizeMixin {
    @Inject(
            method =
                    "scale(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V",
            at = @At("TAIL"))
    private void geode$size(AvatarRenderState state, PoseStack pose, CallbackInfo info) {
        Minecraft game = Minecraft.getInstance();
        if (game.player != null && state.id == game.player.getId()) {
            float size = HotReloader.mixinCalls.ownSize();
            pose.scale(size, size, size);
        }
    }
}
