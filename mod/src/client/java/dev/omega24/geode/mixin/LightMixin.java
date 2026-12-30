package dev.omega24.geode.mixin;

import dev.omega24.geode.engine.Boot;

import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightmapRenderStateExtractor.class)
abstract class LightMixin {
    @Inject(method = "extract", at = @At("TAIL"))
    private void geode$light(LightmapRenderState state, float partialTicks, CallbackInfo info) {
        state.brightness += Boot.ports.light();
    }
}
