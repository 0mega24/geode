package dev.omega24.geode.mixin;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** The line above the hotbar can be without its shadow. */
@Mixin(GuiGraphicsExtractor.class)
abstract class LineShadowMixin {
    @ModifyArg(
            method = "textWithBackdrop",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)V"),
            index = 5)
    private boolean geode$shadow(boolean hasShadow) {
        return hasShadow && HotReloader.mixinCalls.hasLineShadow();
    }
}
