package dev.omega24.geode.mixin.rei;

import dev.omega24.geode.loader.HotReloader;
import dev.omega24.geode.loader.MixinCalls.ListPart;

import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.gui.compat.GuiGraphics;
import me.shedaniel.rei.impl.client.gui.widget.EntryWidget;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Slots of a recipe, and the light under the mouse. */
@Mixin(value = EntryWidget.class, remap = false)
abstract class SlotMixin {
    @Shadow protected boolean background;

    @Shadow
    public abstract Rectangle getInnerBounds();

    @Inject(method = "drawBackground", at = @At("HEAD"), cancellable = true)
    private void geode$ground(
            GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo info) {
        if (background && geode$draw(graphics, ListPart.SLOT)) info.cancel();
    }

    @Inject(method = "drawHighlighted", at = @At("HEAD"), cancellable = true)
    private void geode$light(
            GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo info) {
        if (geode$draw(graphics, ListPart.LIGHT)) info.cancel();
    }

    private boolean geode$draw(GuiGraphics graphics, ListPart part) {
        Rectangle at = getInnerBounds();
        return HotReloader.mixinCalls.listDraws(
                graphics, part, at.x, at.y, at.width, at.height, false);
    }
}
