package dev.omega24.geode.mixin;

import com.mojang.blaze3d.audio.Channel;

import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.SOFTGainClampEx;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * OpenAL plays nothing louder than 1 until its source may. After GainLimit of Enhanced Sound
 * Control (GPL-3.0). Each sound has a new source, so nothing is put back.
 */
@Mixin(Channel.class)
abstract class LoudMixin {
    @Shadow @Final private int source;

    @Inject(method = "setVolume", at = @At("HEAD"))
    private void geode$louder(float volume, CallbackInfo info) {
        if (volume > 1 && AL.getCapabilities().AL_SOFT_gain_clamp_ex) {
            float most = AL10.alGetFloat(SOFTGainClampEx.AL_GAIN_LIMIT_SOFT);
            AL10.alSourcef(source, AL10.AL_MAX_GAIN, Math.min(volume, most));
        }
    }
}
