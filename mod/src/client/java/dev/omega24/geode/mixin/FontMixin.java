package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.gui.Font;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** All text on the screen comes through here, and nothing that reads the game does. */
@Mixin(Font.class)
abstract class FontMixin {
    @ModifyVariable(
            method = {
                "prepareText(Ljava/lang/String;FFIZI)Lnet/minecraft/client/gui/Font$PreparedText;",
                "width(Ljava/lang/String;)I"
            },
            at = @At("HEAD"),
            argsOnly = true)
    private String geode$words(String text) {
        return HotReloader.mixinCalls.words(text);
    }

    @ModifyVariable(
            method = {
                "prepareText(Lnet/minecraft/util/FormattedCharSequence;FFIZZI)Lnet/minecraft/client/gui/Font$PreparedText;",
                "prepare8xTextOutline",
                "width(Lnet/minecraft/util/FormattedCharSequence;)I"
            },
            at = @At("HEAD"),
            argsOnly = true)
    private FormattedCharSequence geode$words(FormattedCharSequence text) {
        return HotReloader.mixinCalls.words(text);
    }

    @WrapMethod(method = "width(Lnet/minecraft/network/chat/FormattedText;)I")
    private int geode$width(FormattedText text, Operation<Integer> width) {
        if (!HotReloader.mixinCalls.changesWords()) return width.call(text);
        return ((Font) (Object) this)
                .width(
                        text instanceof Component line
                                ? line.getVisualOrderText()
                                : Language.getInstance().getVisualOrder(text));
    }
}
