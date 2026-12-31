package dev.omega24.geode.mixin.rei;

import dev.omega24.geode.loader.HotReloader;
import dev.omega24.geode.loader.MixinCalls.ItemListElement;

import me.shedaniel.math.Color;
import me.shedaniel.rei.api.client.gui.compat.GuiGraphics;
import me.shedaniel.rei.impl.client.gui.widget.basewidgets.ButtonWidget;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Buttons of the item list and of its recipe pages. */
@Mixin(value = ButtonWidget.class, remap = false)
abstract class ButtonMixin {
    @Inject(
            method =
                    "renderBackground(Lme/shedaniel/rei/api/client/gui/compat/GuiGraphics;IIIIZZLme/shedaniel/math/Color;)V",
            at = @At("HEAD"),
            cancellable = true)
    private void geode$draw(
            GuiGraphics graphics,
            int x,
            int y,
            int width,
            int height,
            boolean isLit,
            boolean isDark,
            Color color,
            CallbackInfo info) {
        // REI draws a light button and a dark one over it; ours is one.
        if (isDark
                && !HotReloader.mixinCalls.listDraws(
                        graphics, ItemListElement.BUTTON, x, y, 0, 0, isLit)) return;
        if (isDark
                || HotReloader.mixinCalls.listDraws(
                        graphics, ItemListElement.BUTTON, x, y, width, height, isLit)) {
            info.cancel();
        }
    }
}
