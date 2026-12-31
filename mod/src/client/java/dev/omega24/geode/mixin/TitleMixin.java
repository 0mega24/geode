package dev.omega24.geode.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import dev.omega24.geode.loader.HotReloader;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The big texts that a server puts over the crosshair. */
@Mixin(Hud.class)
abstract class TitleMixin {
    @WrapMethod(method = "extractTitle")
    private void geode$title(
            GuiGraphicsExtractor graphics, DeltaTracker delta, Operation<Void> draw) {
        if (HotReloader.mixinCalls.titleSize() > 0) {
            draw.call(graphics, delta);
        }
    }

    @ModifyExpressionValue(
            method = "extractTitle",
            at = {
                @At(value = "CONSTANT", args = "floatValue=4.0"),
                @At(value = "CONSTANT", args = "floatValue=2.0")
            })
    private float geode$size(float size) {
        return size * HotReloader.mixinCalls.titleSize();
    }
}
