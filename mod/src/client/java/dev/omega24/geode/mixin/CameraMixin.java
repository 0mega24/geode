package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.omega24.geode.game.Look;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Camera.class)
abstract class CameraMixin {
    @ModifyReturnValue(method = "calculateFov", at = @At("RETURN"))
    private float geode$zoom(float fov) {
        return fov / Look.INSTANCE.getZoom().invoke();
    }
}
