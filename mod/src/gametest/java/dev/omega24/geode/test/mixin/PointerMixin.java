package dev.omega24.geode.test.mixin;

import net.minecraft.client.MouseHandler;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * With each screen that opens the game asks the display where the pointer is. A hidden display
 * knows nothing of a test: without a graphics card its pointer stands in the middle, over the menu.
 */
@Mixin(MouseHandler.class)
abstract class PointerMixin {
    @Inject(method = "resyncMousePosition", at = @At("HEAD"), cancellable = true)
    private void geode$keep(CallbackInfo info) {
        info.cancel();
    }
}
