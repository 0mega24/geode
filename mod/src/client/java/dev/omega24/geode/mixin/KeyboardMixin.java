package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.CharacterEvent;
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
            if (action == 0) {
                HotReloader.mixinCalls.up(event);
            }
            return;
        }
        HotReloader.mixinCalls.press(true);
        try {
            if (!HotReloader.mixinCalls.down(event)) {
                vanilla.call(handle, action, event);
            }
        } finally {
            HotReloader.mixinCalls.press(false);
        }
    }

    /** A key that opened the chat must not also write its letter there. */
    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void geode$letter(long handle, CharacterEvent event, CallbackInfo info) {
        if (HotReloader.mixinCalls.hidesLetter()) {
            info.cancel();
        }
    }
}
