package dev.omega24.geode.mixin.rei;

import dev.omega24.geode.loader.HotReloader;

import me.shedaniel.rei.api.client.gui.widgets.Widget;
import me.shedaniel.rei.api.client.gui.widgets.Widgets;
import me.shedaniel.rei.impl.client.gui.ScreenOverlayImpl;
import me.shedaniel.rei.impl.client.gui.widget.ConfigButtonWidget;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The settings of REI open from our settings, so its gear is not there. */
@Mixin(value = ConfigButtonWidget.class, remap = false)
abstract class GearMixin {
    @Inject(method = "create", at = @At("HEAD"), cancellable = true)
    private static void geode$none(ScreenOverlayImpl overlay, CallbackInfoReturnable<Widget> info) {
        if (HotReloader.mixinCalls.listIsOurs()) info.setReturnValue(Widgets.noOp());
    }
}
