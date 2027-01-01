package dev.omega24.geode.mixin.rei;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import dev.omega24.geode.loader.HotReloader;

import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.REIRuntime;
import me.shedaniel.rei.api.client.gui.config.SearchFieldLocation;
import me.shedaniel.rei.impl.client.REIRuntimeImpl;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The items end above the search field, wherever that is. */
@Mixin(value = REIRuntimeImpl.class, remap = false)
abstract class AreaMixin {
    @ModifyReturnValue(method = "calculateEntryListArea", at = @At("RETURN"))
    private Rectangle geode$area(Rectangle area) {
        area.height -= HotReloader.mixinCalls.listBottom();
        if (REIRuntime.getInstance().getContextualSearchFieldLocation()
                == SearchFieldLocation.BOTTOM_SIDE) area.height -= HotReloader.mixinCalls.listGap();
        return area;
    }
}
