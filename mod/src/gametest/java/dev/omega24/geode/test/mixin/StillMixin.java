package dev.omega24.geode.test.mixin;

import dev.omega24.geode.test.TestClock;

import net.minecraft.client.renderer.texture.TextureManager;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Water and fire stand still when the processor draws: each tick paints all of them anew. */
@Mixin(TextureManager.class)
abstract class StillMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void geode$still(CallbackInfo info) {
        if (TestClock.isSlow) info.cancel();
    }
}
