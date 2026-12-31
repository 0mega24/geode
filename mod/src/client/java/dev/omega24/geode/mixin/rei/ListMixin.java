package dev.omega24.geode.mixin.rei;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.omega24.geode.loader.HotReloader;
import dev.omega24.geode.loader.MixinCalls.ItemListElement;

import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.REIRuntime;
import me.shedaniel.rei.api.client.gui.compat.GuiGraphics;
import me.shedaniel.rei.api.client.gui.config.SearchFieldLocation;
import me.shedaniel.rei.impl.client.gui.ScreenOverlayImpl;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The ground of the whole list. */
@Mixin(value = ScreenOverlayImpl.class, remap = false)
abstract class ListMixin {
    @Shadow
    public abstract Rectangle getBounds();

    /** REI has the field at the very bottom, where our strip is. */
    @ModifyReturnValue(method = "getSearchFieldArea", at = @At("RETURN"))
    private Rectangle geode$field(Rectangle at) {
        if (REIRuntime.getInstance().getContextualSearchFieldLocation()
                != SearchFieldLocation.TOP_SIDE) at.y -= HotReloader.mixinCalls.listBottom();
        return at;
    }

    @Inject(method = "renderWidgets", at = @At("HEAD"))
    private void geode$ground(
            GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo info) {
        Rectangle at = getBounds();
        if (REIRuntime.getInstance().isOverlayVisible()) {
            HotReloader.mixinCalls.listDraws(
                    graphics, ItemListElement.CARD, at.x, at.y, at.width, at.height, false);
        }
    }
}
