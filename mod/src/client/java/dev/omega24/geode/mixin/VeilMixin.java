package dev.omega24.geode.mixin;

import com.mojang.blaze3d.vertex.PoseStack;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** What burns or flows right before your eyes. */
@Mixin(ScreenEffectRenderer.class)
abstract class VeilMixin {
    @Inject(method = "submitFire", at = @At("HEAD"), cancellable = true)
    private static void geode$lower(
            PoseStack pose, SubmitNodeCollector out, TextureAtlasSprite sprite, CallbackInfo info) {
        float height = HotReloader.mixinCalls.fire();
        if (height <= 0) {
            info.cancel();
            return;
        }
        pose.pushPose();
        pose.translate(0, (height - 1) / 2, 0);
    }

    @Inject(method = "submitFire", at = @At("RETURN"))
    private static void geode$back(
            PoseStack pose, SubmitNodeCollector out, TextureAtlasSprite sprite, CallbackInfo info) {
        pose.popPose();
    }

    @Inject(method = "submitWater", at = @At("HEAD"), cancellable = true)
    private static void geode$clear(
            PlayerRenderState.WaterOverlay water,
            PoseStack pose,
            SubmitNodeCollector out,
            CallbackInfo info) {
        if (HotReloader.mixinCalls.clearFluids()) {
            info.cancel();
        }
    }
}
