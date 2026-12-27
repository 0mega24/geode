package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.omega24.geode.game.Incoming;
import dev.omega24.geode.game.Press;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Geode has its own Keys page, so its keys do not also show up in the vanilla controls screen. */
@Mixin(KeyboardHandler.class)
abstract class KeyboardMixin {
    /** A key that is held down repeats, and that is not a press. */
    @WrapMethod(method = "keyPress")
    private void geode$press(long handle, int action, KeyEvent event, Operation<Void> vanilla) {
        if (action != 1) {
            vanilla.call(handle, action, event);
            return;
        }
        Press.INSTANCE.begin();
        try {
            vanilla.call(handle, action, event);
        } finally {
            Press.INSTANCE.end();
        }
    }

    @Inject(method = "keyPress", at = @At("HEAD"))
    private void geode$key(long handle, int action, KeyEvent event, CallbackInfo info) {
        if (action == 1) {
            Incoming.INSTANCE.key(event);
        }
    }
}
