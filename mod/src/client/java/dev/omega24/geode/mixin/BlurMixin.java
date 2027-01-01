package dev.omega24.geode.mixin;

import net.minecraft.client.renderer.state.gui.GuiRenderState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A menu over another one asks for the blur twice, and the game would stop at the second. */
@Mixin(GuiRenderState.class)
abstract class BlurMixin {
    @Shadow private int firstStratumAfterBlur;

    @Inject(method = "blurBeforeThisStratum", at = @At("HEAD"), cancellable = true)
    private void geode$once(CallbackInfo info) {
        if (firstStratumAfterBlur != Integer.MAX_VALUE) {
            info.cancel();
        }
    }
}
