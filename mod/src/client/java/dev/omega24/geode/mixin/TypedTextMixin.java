package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.util.FormattedCharSequence;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EditBox.class)
abstract class TypedTextMixin {
    @ModifyReturnValue(method = "applyFormat", at = @At("RETURN"))
    private FormattedCharSequence geode$written(FormattedCharSequence text) {
        return HotReloader.mixinCalls.asWritten(text);
    }
}
