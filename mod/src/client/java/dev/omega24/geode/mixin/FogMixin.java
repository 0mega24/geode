package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** How near the fog is and which colour it has, in every kind of place. */
@Mixin(FogRenderer.class)
abstract class FogMixin {
    @ModifyReturnValue(method = "setupFog", at = @At("RETURN"))
    private FogData geode$fog(FogData fog) {
        HotReloader.mixinCalls.spare().fog(fog);
        return fog;
    }
}
