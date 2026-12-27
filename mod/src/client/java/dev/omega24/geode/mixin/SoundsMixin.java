package dev.omega24.geode.mixin;

import dev.omega24.geode.game.Look;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundEngine.class)
abstract class SoundsMixin {
    @Inject(method = "play", at = @At("HEAD"), cancellable = true)
    private void geode$mute(SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> info) {
        if (Look.INSTANCE.mutes(sound)) {
            info.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
        }
    }
}
