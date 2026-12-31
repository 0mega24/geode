package dev.omega24.geode.mixin.rei;

import dev.omega24.geode.loader.HotReloader;
import dev.omega24.geode.loader.MixinCalls.ItemListElement;

import me.shedaniel.rei.api.client.gui.compat.GuiGraphics;
import me.shedaniel.rei.impl.client.gui.widget.basewidgets.PanelWidget;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The cards of a recipe page. */
@Mixin(value = PanelWidget.class, remap = false)
abstract class PanelMixin {
    @Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true)
    private void geode$draw(
            GuiGraphics graphics,
            int x,
            int y,
            int width,
            int height,
            boolean isDark,
            float alpha,
            float red,
            float green,
            float blue,
            CallbackInfo info) {
        // REI draws a light one and a dark one over it; ours is one.
        int wide = isDark ? 0 : width;
        if (HotReloader.mixinCalls.listDraws(
                graphics, ItemListElement.PANEL, x, y, wide, isDark ? 0 : height, false))
            info.cancel();
    }
}
