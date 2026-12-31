package dev.omega24.geode.mixin.rei;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import dev.omega24.geode.loader.HotReloader;
import dev.omega24.geode.loader.Joined;
import dev.omega24.geode.loader.MixinCalls.ItemListElement;

import me.shedaniel.rei.api.client.gui.compat.GuiGraphics;
import me.shedaniel.rei.impl.client.gui.widget.entrylist.EntryListStackEntry;
import me.shedaniel.rei.impl.common.entry.type.collapsed.CollapsedStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The ground of items that belong together: a slot for a closed group, one shape for all of an open
 * one.
 */
@Mixin(value = EntryListStackEntry.class, remap = false)
abstract class GroupMixin implements Joined {
    @Shadow private CollapsedStack collapsedStack;
    @Unique private int geode$joins;

    @Override
    public void geode$joins(int joins) {
        geode$joins = joins;
    }

    @WrapOperation(
            method = "drawBackground",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lme/shedaniel/rei/api/client/gui/compat/GuiGraphics;fillGradient(IIIIII)V"))
    private void geode$ground(
            GuiGraphics graphics,
            int x,
            int y,
            int right,
            int bottom,
            int from,
            int to,
            Operation<Void> draw) {
        if (!HotReloader.mixinCalls.listIsOurs()) {
            draw.call(graphics, x, y, right, bottom, from, to);
        } else if (collapsedStack.isExpanded()) {
            HotReloader.mixinCalls.listGroup(graphics, x, y, right - x, geode$joins);
        } else {
            HotReloader.mixinCalls.listDraws(
                    graphics, ItemListElement.SLOT, x + 1, y + 1, 16, 16, false);
        }
    }
}
