package dev.omega24.geode.mixin.rei;

import dev.omega24.geode.loader.HotReloader;
import dev.omega24.geode.loader.MixinCalls.ItemListElement;

import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.gui.compat.GuiGraphics;
import me.shedaniel.rei.impl.client.gui.widget.basewidgets.TextFieldWidget;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The search field. */
@Mixin(value = TextFieldWidget.class, remap = false)
abstract class FieldMixin {
    @Shadow private boolean focused;

    @Shadow
    public abstract Rectangle getBounds();

    @Shadow
    public abstract boolean hasBorder();

    @Inject(method = "renderBorder", at = @At("HEAD"), cancellable = true)
    private void geode$draw(GuiGraphics graphics, CallbackInfo info) {
        Rectangle at = getBounds();
        if (hasBorder()
                && HotReloader.mixinCalls.listDraws(
                        graphics,
                        ItemListElement.FIELD,
                        at.x,
                        at.y,
                        at.width,
                        at.height,
                        focused)) {
            info.cancel();
        }
    }
}
