package dev.omega24.geode.mixin.rei;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.omega24.geode.loader.HotReloader;

import me.shedaniel.rei.impl.client.config.ConfigObjectImpl;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * No room beside the search field for buttons that are not there. The file of REI stays as it is.
 */
@Mixin(value = ConfigObjectImpl.class, remap = false)
abstract class ConfigMixin {
    @ModifyReturnValue(
            method = {"isCraftableFilterEnabled", "isLowerConfigButton"},
            at = @At("RETURN"))
    private boolean geode$hasButton(boolean has) {
        return has && !HotReloader.mixinCalls.listIsOurs();
    }
}
