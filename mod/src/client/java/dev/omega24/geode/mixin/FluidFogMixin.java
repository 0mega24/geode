package dev.omega24.geode.mixin;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.LavaFogEnvironment;
import net.minecraft.client.renderer.fog.environment.WaterFogEnvironment;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({WaterFogEnvironment.class, LavaFogEnvironment.class})
abstract class FluidFogMixin {
    @Inject(method = "setupFog", at = @At("RETURN"))
    private void geode$clear(
            FogData fog,
            Camera camera,
            ClientLevel level,
            float renderDistance,
            DeltaTracker delta,
            CallbackInfo info) {
        if (HotReloader.mixinCalls.clearFluids()) {
            fog.environmentalStart = 0;
            fog.environmentalEnd = renderDistance;
            fog.skyEnd = renderDistance;
            fog.cloudEnd = renderDistance;
        }
    }
}
