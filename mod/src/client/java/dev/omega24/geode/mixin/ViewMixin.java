package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.CameraType;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(CameraType.class)
abstract class ViewMixin {
    @ModifyReturnValue(method = "cycle", at = @At("RETURN"))
    private CameraType geode$view(CameraType next) {
        return HotReloader.mixinCalls.view((CameraType) (Object) this, next);
    }
}
