package dev.omega24.geode.mixin.rei;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.omega24.geode.loader.HotReloader;
import dev.omega24.geode.loader.MixinCalls.ItemListElement;

import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.REIRuntime;
import me.shedaniel.rei.api.client.gui.compat.GuiGraphics;
import me.shedaniel.rei.api.client.gui.config.SearchFieldLocation;
import me.shedaniel.rei.impl.client.gui.ScreenOverlayImpl;
import me.shedaniel.rei.impl.client.gui.widget.entrylist.PaginatedEntryListWidget;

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

    /**
     * REI has the field at the very bottom, where our strip is, and nearer to one side of the card
     * than to the other.
     */
    @ModifyReturnValue(method = "getSearchFieldArea", at = @At("RETURN"))
    private Rectangle geode$field(Rectangle at) {
        SearchFieldLocation place = REIRuntime.getInstance().getContextualSearchFieldLocation();
        if (place == SearchFieldLocation.TOP_SIDE) return at;
        at.y -= HotReloader.mixinCalls.listBottom();
        int gap = HotReloader.mixinCalls.listGap();
        if (gap == 0 || place != SearchFieldLocation.BOTTOM_SIDE) return at;
        Rectangle card = getBounds();
        at.y -= gap - (at.x - card.x);
        at.x = card.x + gap;
        at.width = card.width - 2 * gap;
        return at;
    }

    /** The list that REI has for those who do not want pages always scrolls. */
    private static boolean geode$scrolls() {
        return !(ScreenOverlayImpl.getEntryListWidget() instanceof PaginatedEntryListWidget pages)
                || pages.getTotalPages() > 1;
    }

    @Inject(method = "renderWidgets", at = @At("HEAD"))
    private void geode$ground(
            GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo info) {
        Rectangle at = getBounds();
        if (REIRuntime.getInstance().isOverlayVisible()) {
            if (at.contains(mouseX, mouseY) && geode$scrolls())
                HotReloader.mixinCalls.listScrolls();
            HotReloader.mixinCalls.listDraws(
                    graphics, ItemListElement.CARD, at.x, at.y, at.width, at.height, false);
        }
    }
}
