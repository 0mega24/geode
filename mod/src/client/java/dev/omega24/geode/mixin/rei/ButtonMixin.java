package dev.omega24.geode.mixin.rei;

import dev.omega24.geode.engine.Boot;
import dev.omega24.geode.engine.Ports.ListPart;
import me.shedaniel.math.Color;
import me.shedaniel.rei.api.client.gui.compat.GuiGraphics;
import me.shedaniel.rei.impl.client.gui.widget.basewidgets.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Buttons of the item list and of its recipe pages. */
@Mixin(value = ButtonWidget.class, remap = false)
abstract class ButtonMixin {
    @Shadow private Integer tint;

    @Inject(
            method = "renderBackground(Lme/shedaniel/rei/api/client/gui/compat/GuiGraphics;IIIIZZLme/shedaniel/math/Color;)V",
            at = @At("HEAD"),
            cancellable = true)
    private void geode$draw(
            GuiGraphics graphics, int x, int y, int width, int height, boolean isLit, boolean isDark, Color color, CallbackInfo info) {
        // REI draws a light button and a dark one over it; ours is one.
        if (isDark && !Boot.ports.listDraws(graphics, ListPart.BUTTON, x, y, 0, 0, isLit, 0)) return;
        if (isDark || Boot.ports.listDraws(graphics, ListPart.BUTTON, x, y, width, height, isLit, tint == null ? 0 : tint)) {
            info.cancel();
        }
    }

    @ModifyArg(method = "render", at = @At(value = "INVOKE", target = "Lme/shedaniel/rei/api/client/gui/compat/GuiGraphics;fillGradient(IIIIII)V"), index = 4)
    private int geode$color4(int color) { return Boot.ports.listColor(color); }

    @ModifyArg(method = "render", at = @At(value = "INVOKE", target = "Lme/shedaniel/rei/api/client/gui/compat/GuiGraphics;fillGradient(IIIIII)V"), index = 5)
    private int geode$color5(int color) { return Boot.ports.listColor(color); }
}
