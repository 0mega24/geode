package dev.omega24.geode.mixin;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The last moment before the tooltip of a screen. */
@Mixin(GuiGraphicsExtractor.class)
abstract class UnderTooltipMixin {
    @Inject(method = "extractDeferredElements", at = @At("HEAD"))
    private void geode$hud(int mouseX, int mouseY, float delta, CallbackInfo info) {
        HotReloader.mixinCalls.underTooltip((GuiGraphicsExtractor) (Object) this);
    }
}
