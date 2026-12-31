package dev.omega24.geode.test.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.device.GpuSurface;

import dev.omega24.geode.test.TestClock;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Nobody sees a recording at full speed, and a screenshot paints its own. All before the painting
 * still happens.
 */
@Mixin(Minecraft.class)
abstract class PaintMixin {
    @WrapOperation(
            method = "renderFrame",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/client/renderer/GameRenderer;render()V"))
    private void geode$paint(GameRenderer renderer, Operation<Void> paint) {
        var state = renderer.gameRenderState();
        if (TestClock.isPainted((Minecraft) (Object) this)) {
            paint.call(renderer);
        } else if (state.shouldRenderLevel) {
            // The changed chunks are told once, and only what stands in a finished chunk counts as
            // seen.
            var level = ((Minecraft) (Object) this).levelRenderer;
            ((SectionsAccessor) level).geode$compile(state.levelRenderState.cameraRenderState);
        }
    }

    /**
     * Without a graphics card it takes longer to bring a picture into the window than to paint it,
     * and nobody looks at that window. Without a place in it the game leaves that out.
     */
    @WrapOperation(
            method = "renderFrame",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lcom/mojang/renderpearl/api/device/GpuSurface;acquireNextTexture()V"))
    private void geode$show(GpuSurface window, Operation<Void> acquire) {
        if (!TestClock.isSlow) acquire.call(window);
    }
}
