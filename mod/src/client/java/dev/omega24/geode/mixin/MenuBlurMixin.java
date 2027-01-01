package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.CrossFrameResourcePool;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.renderer.GameRenderer;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(GameRenderer.class)
abstract class MenuBlurMixin {
    @Shadow @Final private RenderTarget mainRenderTarget;
    @Shadow @Final private CrossFrameResourcePool resourcePool;

    @WrapMethod(method = "processBlurEffect")
    private void geode$blur(Operation<Void> draw) {
        if (!HotReloader.mixinCalls.drawMenuBlur(mainRenderTarget, resourcePool)) {
            draw.call();
        }
    }
}
