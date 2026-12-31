package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundEngine.class)
abstract class SoundsMixin {
    @Inject(method = "play", at = @At("HEAD"), cancellable = true)
    private void geode$mute(
            SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> info) {
        if (HotReloader.mixinCalls.mutes(sound)) {
            info.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
        }
    }

    /**
     * At the start, and again while a sound goes on. It comes after the game has cut the volume at
     * 1, and the game itself leaves out a sound without volume, so that others still hear of it;
     * after SoundEngineMixin of Enhanced Sound Control (GPL-3.0).
     */
    @ModifyExpressionValue(
            method = {
                "play",
                "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F"
            },
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/sounds/SoundEngine;calculateVolume(FLnet/minecraft/sounds/SoundSource;)F"))
    private float geode$loudness(
            float volume,
            @com.llamalad7.mixinextras.sugar.Local(argsOnly = true) SoundInstance sound) {
        return volume * HotReloader.mixinCalls.loudness(sound);
    }
}
