package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.EffectsInInventory;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * On SkyBlock the vanilla effects are always the same few, and their list stands in the way of the
 * item list.
 */
@Mixin(EffectsInInventory.class)
abstract class EffectsMixin {
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void geode$hide(
            GuiGraphicsExtractor graphics, int mouseX, int mouseY, CallbackInfo info) {
        if (HotReloader.mixinCalls.hidesEffects()) {
            info.cancel();
        }
    }

    /** REI asks this and leaves the place free. */
    @ModifyReturnValue(method = "canSeeEffects", at = @At("RETURN"))
    private boolean geode$free(boolean canSee) {
        return canSee && !HotReloader.mixinCalls.hidesEffects();
    }
}
