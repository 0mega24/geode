package dev.omega24.geode.test.mixin;

import dev.omega24.geode.test.PreparedTexts;

import net.minecraft.client.gui.Font;
import net.minecraft.util.FormattedCharSequence;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Each text as its letters are made: the last step, after all that changes it. */
@Mixin(Font.class)
abstract class PreparedTextMixin {
    @Inject(
            method =
                    "prepareText(Lnet/minecraft/util/FormattedCharSequence;FFIZZI)Lnet/minecraft/client/gui/Font$PreparedText;",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/util/FormattedCharSequence;accept(Lnet/minecraft/util/FormattedCharSink;)Z"))
    private void geode$keep(
            FormattedCharSequence text,
            float x,
            float y,
            int color,
            boolean hasShadow,
            boolean withEmpty,
            int ground,
            CallbackInfoReturnable<Font.PreparedText> info) {
        PreparedTexts.keep(text);
    }
}
