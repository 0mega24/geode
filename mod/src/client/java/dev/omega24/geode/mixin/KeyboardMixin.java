package dev.omega24.geode.mixin;

import dev.omega24.geode.game.Incoming;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Geode has its own Keys page, so its keys do not also show up in the vanilla controls screen. */
@Mixin(KeyboardHandler.class)
abstract class KeyboardMixin {
    @Inject(method = "keyPress", at = @At("HEAD"))
    private void geode$key(long handle, int action, KeyEvent event, CallbackInfo info) {
        if (action == 1) {
            Incoming.INSTANCE.key(event);
        }
    }
}
