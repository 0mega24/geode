package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow private Vec3 position;

    @Shadow
    protected abstract void setPosition(Vec3 position);

    /** Before the camera steps back for the third person. */
    @Inject(
            method = "alignWithEntity",
            at =
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/client/CameraType;isFirstPerson()Z"))
    private void geode$place(float partialTicks, CallbackInfo info) {
        this.setPosition(HotReloader.mixinCalls.camera(this.position));
    }

    @ModifyReturnValue(method = "calculateFov", at = @At("RETURN"))
    private float geode$zoom(float fov) {
        return fov / HotReloader.mixinCalls.zoom();
    }
}
