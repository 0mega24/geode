package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** No line of the chat shows its hover behind an open menu of ours. */
@Mixin(targets = "net.minecraft.client.gui.components.ChatComponent$DrawingFocusedGraphicsAccess")
abstract class ChatHoverMixin {
    @ModifyExpressionValue(
            method = "<init>",
            at =
                    @At(
                            value = "FIELD",
                            target =
                                    "Lnet/minecraft/client/gui/GuiGraphicsExtractor$HoveredTextEffects;TOOLTIP_AND_CURSOR:Lnet/minecraft/client/gui/GuiGraphicsExtractor$HoveredTextEffects;"))
    private GuiGraphicsExtractor.HoveredTextEffects geode$hover(
            GuiGraphicsExtractor.HoveredTextEffects effects) {
        return HotReloader.mixinCalls.chatHasMenu()
                ? GuiGraphicsExtractor.HoveredTextEffects.NONE
                : effects;
    }
}
