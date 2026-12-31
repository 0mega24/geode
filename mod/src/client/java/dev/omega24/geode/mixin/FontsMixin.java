package dev.omega24.geode.mixin;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.gui.font.FontManager;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Both throw the textures of all letters away: the first for new fonts, the second for "Force
 * Unicode Font".
 */
@Mixin(FontManager.class)
abstract class FontsMixin {
    @Inject(
            method = {"apply", "updateOptions"},
            at = @At("RETURN"))
    private void geode$newLetters(CallbackInfo info) {
        HotReloader.mixinCalls.newLetters();
    }
}
